package cl.primerplayer.catalogo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import cl.primerplayer.TestcontainersConfiguration;
import cl.primerplayer.TokensDePrueba;
import cl.primerplayer.TokensDePrueba.UsuarioConToken;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.Rol;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class DescuentosIntegracionTest {

    static final String ADMIN_DESCUENTOS = "/api/v1/admin/descuentos";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

    UsuarioConToken admin, vendedor, cliente;

    @BeforeEach
    void usuarios() {
        admin = TokensDePrueba.crear(jdbc, encoder, Rol.ADMIN);
        vendedor = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR);
        cliente = TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE);
    }

    long producto(long precio, int stock) {
        return jdbc.queryForObject("""
                INSERT INTO producto (nombre, precio, categoria_id, stock, publicado, codigo_barras)
                VALUES (?, ?, (SELECT id FROM categoria WHERE slug = 'tcg'), ?, true, ?) RETURNING id
                """, Long.class, "Oferta " + UUID.randomUUID(), precio, stock, TokensDePrueba.ean13());
    }

    static String local(LocalDateTime t) {
        return t.withNano(0).toString();
    }

    static LocalDateTime ahora() {
        return LocalDateTime.now(FechasTienda.ZONA);
    }

    static String descuento(long productoId, Integer porcentaje, String inicio, String termino) {
        return "{\"productoId\":%d,\"porcentaje\":%s,\"inicio\":%s,\"termino\":%s}".formatted(productoId, porcentaje,
                inicio == null ? "null" : "\"" + inicio + "\"", termino == null ? "null" : "\"" + termino + "\"");
    }

    ResultActions como(UsuarioConToken u, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(u == null ? req : req.header(HttpHeaders.AUTHORIZATION, u.bearer()));
    }

    ResultActions crear(UsuarioConToken u, String body) throws Exception {
        return como(u, post(ADMIN_DESCUENTOS).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    static int id(ResultActions r) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id");
    }

    @Test
    void descuentoVigente_seMuestraYSeCobraEnWebYMostrador() throws Exception {
        long p = producto(6990, 5);
        String termino = local(ahora().plusHours(2));
        var r = crear(admin, descuento(p, 15, null, termino))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("VIGENTE"))
                .andExpect(jsonPath("$.precioNormal").value(6990))
                .andExpect(jsonPath("$.precioOferta").value(5940))   // 5941,5 → decena hacia abajo
                .andExpect(jsonPath("$.porcentaje").value(15));
        int id = id(r);

        // Cliente: precio rebajado + normal tachado
        mvc.perform(get("/api/v1/productos/" + p))
                .andExpect(jsonPath("$.precio").value(5940))
                .andExpect(jsonPath("$.precioNormal").value(6990))
                .andExpect(jsonPath("$.descuento").value(15))
                .andExpect(jsonPath("$.descuentoHasta").exists());
        mvc.perform(get("/api/v1/productos").param("q", "Oferta").param("size", "100"))
                .andExpect(jsonPath("$.content[?(@.id == " + p + ")].precio").value(5940));

        // Carrito web
        mvc.perform(post("/api/v1/carrito/validacion").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lineas\":[{\"type\":\"product\",\"itemId\":%d,\"quantity\":2}]}".formatted(p)))
                .andExpect(jsonPath("$.total").value(11880))
                .andExpect(jsonPath("$.lines[0].unitPrice").value(5940));

        // Mostrador: la pistola ve la oferta y la venta se cobra con ella
        String ean = jdbc.queryForObject("SELECT codigo_barras FROM producto WHERE id = ?", String.class, p);
        como(vendedor, get("/api/v1/admin/pos/productos/codigo/" + ean))
                .andExpect(jsonPath("$.precio").value(6990))
                .andExpect(jsonPath("$.oferta.precio").value(5940))
                .andExpect(jsonPath("$.oferta.porcentaje").value(15));
        como(vendedor, get("/api/v1/admin/productos").param("q", String.valueOf(p)))
                .andExpect(jsonPath("$.content[0].oferta.precio").value(5940));
        como(vendedor, post("/api/v1/admin/pos/ventas").contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content("{\"lineas\":[{\"type\":\"product\",\"itemId\":%d,\"quantity\":1}],\"pagos\":[{\"method\":\"efectivo\",\"amount\":5940,\"details\":{\"cashReceived\":6000}}]}"
                        .formatted(p)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.total").value(5940))
                .andExpect(jsonPath("$.items[0].unitPrice").value(5940));

        // Franja de la home
        mvc.perform(get("/api/v1/ofertas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.terminaPrimero").exists())
                .andExpect(jsonPath("$.productos[?(@.id == " + p + ")].precioNormal").value(6990));

        // Auditoría
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM auditoria WHERE entidad = 'descuento' AND entidad_id = ? AND accion = 'DESCUENTO_CREADO'",
                Integer.class, String.valueOf(id)) == 1);

        // Quitar un vigente lo termina ahora: el precio vuelve al normal
        como(admin, delete(ADMIN_DESCUENTOS + "/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("TERMINADO"));
        mvc.perform(get("/api/v1/productos/" + p))
                .andExpect(jsonPath("$.precio").value(6990))
                .andExpect(jsonPath("$.precioNormal").doesNotExist());
        como(admin, delete(ADMIN_DESCUENTOS + "/" + id)).andExpect(status().isNotFound());
        como(admin, get(ADMIN_DESCUENTOS).param("terminados", "true"))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].estado").value("TERMINADO"));
    }

    @Test
    void programado_noSeAplicaHastaQueEmpiece_yQuitarloLoElimina() throws Exception {
        long p = producto(10000, 3);
        int id = id(crear(admin, descuento(p, 50, local(ahora().plusDays(1)), local(ahora().plusDays(2))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("PROGRAMADO"))
                .andExpect(jsonPath("$.precioOferta").value(5000)));
        mvc.perform(get("/api/v1/productos/" + p)).andExpect(jsonPath("$.precio").value(10000));
        como(admin, get(ADMIN_DESCUENTOS))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].estado").value("PROGRAMADO"));

        // Se cruza con el programado
        crear(admin, descuento(p, 10, local(ahora().plusDays(1).plusHours(5)), local(ahora().plusDays(3))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("discount-overlap"));
        // Uno que termina antes de que empiece el programado sí cabe
        crear(admin, descuento(p, 10, null, local(ahora().plusHours(3)))).andExpect(status().isCreated());

        como(admin, delete(ADMIN_DESCUENTOS + "/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("TERMINADO"));
        assertThat(jdbc.queryForObject("SELECT eliminado_en IS NOT NULL FROM descuento_producto WHERE id = ?",
                Boolean.class, id)).isTrue();
    }

    ResultActions cambiar(UsuarioConToken u, long id, Integer porcentaje) throws Exception {
        return como(u, patch(ADMIN_DESCUENTOS + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"porcentaje\":" + porcentaje + "}"));
    }

    @Test
    void cambiarPorcentaje_vigenteRigeAlTiro_programadoTambien_terminadoNo() throws Exception {
        long p = producto(6990, 5);
        int vigente = id(crear(admin, descuento(p, 15, null, local(ahora().plusHours(2)))).andExpect(status().isCreated()));
        mvc.perform(get("/api/v1/productos/" + p)).andExpect(jsonPath("$.precio").value(5940));

        cambiar(admin, vigente, 30).andExpect(status().isOk())
                .andExpect(jsonPath("$.porcentaje").value(30))
                .andExpect(jsonPath("$.precioOferta").value(4890))   // 4.893 → decena hacia abajo
                .andExpect(jsonPath("$.estado").value("VIGENTE"));
        mvc.perform(get("/api/v1/productos/" + p))
                .andExpect(jsonPath("$.precio").value(4890))
                .andExpect(jsonPath("$.descuento").value(30));
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM auditoria WHERE entidad = 'descuento' AND entidad_id = ? AND accion = 'DESCUENTO_MODIFICADO'",
                Integer.class, String.valueOf(vigente)) == 1);

        long otro = producto(10000, 1);
        int programado = id(crear(admin, descuento(otro, 10, local(ahora().plusDays(1)), local(ahora().plusDays(2)))));
        cambiar(admin, programado, 25).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PROGRAMADO"))
                .andExpect(jsonPath("$.precioOferta").value(7500));

        cambiar(admin, vigente, 0).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation"));
        cambiar(admin, vigente, 91).andExpect(status().isBadRequest());
        cambiar(admin, vigente, null).andExpect(status().isBadRequest());
        cambiar(admin, 999_999_999L, 20).andExpect(status().isNotFound());

        como(admin, delete(ADMIN_DESCUENTOS + "/" + vigente)).andExpect(status().isOk());   // termina ahora
        cambiar(admin, vigente, 20).andExpect(status().isNotFound());
        como(admin, delete(ADMIN_DESCUENTOS + "/" + programado)).andExpect(status().isOk());   // se elimina
        cambiar(admin, programado, 20).andExpect(status().isNotFound());

        for (UsuarioConToken u : new UsuarioConToken[] {null, cliente}) {
            cambiar(u, vigente, 20).andExpect(status().is(u == null ? 401 : 403));
        }
    }

    @Test
    void validaciones() throws Exception {
        long p = producto(5000, 1);
        String termino = local(ahora().plusDays(1));
        crear(admin, descuento(p, 0, null, termino)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation"));
        crear(admin, descuento(p, 91, null, termino)).andExpect(status().isBadRequest());
        crear(admin, descuento(p, 10, null, null)).andExpect(status().isBadRequest());
        crear(admin, descuento(p, 10, null, local(ahora().minusHours(1)))).andExpect(status().isBadRequest());
        crear(admin, descuento(p, 10, local(ahora().plusDays(2)), termino)).andExpect(status().isBadRequest());
        crear(admin, descuento(p, 10, null, "mañana")).andExpect(status().isBadRequest());
        crear(admin, descuento(999_999_999L, 10, null, termino)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("item-unavailable"));
        como(admin, delete(ADMIN_DESCUENTOS + "/999999999")).andExpect(status().isNotFound());
    }

    @Test
    void seguridad_yOfertasPublicas() throws Exception {
        long p = producto(3000, 1);
        String body = descuento(p, 20, null, local(ahora().plusHours(1)));
        for (UsuarioConToken u : new UsuarioConToken[] {null, cliente}) {
            int esperado = u == null ? 401 : 403;
            crear(u, body).andExpect(status().is(esperado));
            como(u, get(ADMIN_DESCUENTOS)).andExpect(status().is(esperado));
            como(u, delete(ADMIN_DESCUENTOS + "/1")).andExpect(status().is(esperado));
        }
        // El vendedor lista y propone (202), pero no quita
        como(vendedor, get(ADMIN_DESCUENTOS)).andExpect(status().isOk());
        como(vendedor, delete(ADMIN_DESCUENTOS + "/1")).andExpect(status().isForbidden());
        int id = id(crear(admin, body).andExpect(status().isCreated()));
        como(admin, get(ADMIN_DESCUENTOS)).andExpect(status().isOk());
        como(admin, delete(ADMIN_DESCUENTOS + "/" + id)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/ofertas")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/openapi.json"))
                .andExpect(jsonPath("$.paths['/api/v1/admin/descuentos'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/descuentos/{id}'].delete").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/descuentos/{id}'].patch").exists())
                .andExpect(jsonPath("$.paths['/api/v1/ofertas'].get").exists());
    }
}
