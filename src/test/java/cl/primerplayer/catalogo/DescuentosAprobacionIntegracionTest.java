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
import cl.primerplayer.notificaciones.CorreosCapturados;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.Rol;

/** Descuentos propuestos por un VENDEDOR: no rigen hasta que un ADMIN los aprueba; los ADMIN reciben un correo. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, CorreosCapturados.Config.class})
@ActiveProfiles("test")
class DescuentosAprobacionIntegracionTest {

    static final String BASE = "/api/v1/admin/descuentos";
    static final Duration ESPERA = Duration.ofSeconds(10);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;
    @Autowired CorreosCapturados correos;

    UsuarioConToken admin, vendedor;

    @BeforeEach
    void usuarios() {
        admin = TokensDePrueba.crear(jdbc, encoder, Rol.ADMIN);
        vendedor = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR);
    }

    long producto(String nombre, long precio) {
        return jdbc.queryForObject("""
                INSERT INTO producto (nombre, precio, categoria_id, stock, publicado)
                VALUES (?, ?, (SELECT id FROM categoria WHERE slug = 'tcg'), 5, true) RETURNING id
                """, Long.class, nombre, precio);
    }

    static String local(LocalDateTime t) {
        return t.withNano(0).toString();
    }

    static LocalDateTime ahora() {
        return LocalDateTime.now(FechasTienda.ZONA);
    }

    ResultActions como(UsuarioConToken u, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.header(HttpHeaders.AUTHORIZATION, u.bearer()));
    }

    ResultActions crear(UsuarioConToken u, long productoId, int pct, String inicio, String termino) throws Exception {
        return como(u, post(BASE).contentType(MediaType.APPLICATION_JSON).content(
                "{\"productoId\":%d,\"porcentaje\":%d,\"inicio\":%s,\"termino\":\"%s\"}".formatted(productoId, pct,
                        inicio == null ? "null" : "\"" + inicio + "\"", termino)));
    }

    ResultActions cambiar(UsuarioConToken u, long id, int pct) throws Exception {
        return como(u, patch(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"porcentaje\":" + pct + "}"));
    }

    ResultActions rechazar(UsuarioConToken u, long id, String motivo) throws Exception {
        return como(u, post(BASE + "/" + id + "/rechazo").contentType(MediaType.APPLICATION_JSON)
                .content(motivo == null ? "{}" : "{\"motivo\":\"" + motivo + "\"}"));
    }

    static int id(ResultActions r) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id");
    }

    long precioPublico(long productoId) throws Exception {
        return ((Number) JsonPath.read(mvc.perform(get("/api/v1/productos/" + productoId)).andReturn().getResponse()
                .getContentAsString(), "$.precio")).longValue();
    }

    long avisos(String nombre) {
        return correos.para(admin.email()).stream().filter(c -> c.asunto().contains(nombre)).count();
    }

    @Test
    void vendedorPropone_noRigeHastaAprobar_yAvisaAlAdmin() throws Exception {
        String nombre = "Sobre propuesto " + UUID.randomUUID();
        long p = producto(nombre, 6990);
        String termino = local(ahora().plusHours(3));

        int id = id(crear(vendedor, p, 15, null, termino)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.aprobacion").value("PENDIENTE"))
                .andExpect(jsonPath("$.precioOferta").value(5940)));
        assertThat(precioPublico(p)).isEqualTo(6990);   // no rige
        mvc.perform(get("/api/v1/ofertas")).andExpect(jsonPath("$.productos[?(@.id == " + p + ")]").isEmpty());

        await().atMost(ESPERA).until(() -> avisos(nombre) == 1);
        var correo = correos.para(admin.email()).stream().filter(c -> c.asunto().contains(nombre)).findFirst().orElseThrow();
        assertThat(correo.asunto()).startsWith("Descuento por aprobar");
        assertThat(correo.texto()).contains("15 %").contains("$5.940").contains("Prueba VENDEDOR");

        // El vendedor ajusta su propuesta: sigue pendiente y llega otro aviso
        cambiar(vendedor, id, 20).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.aprobacion").value("PENDIENTE"))
                .andExpect(jsonPath("$.porcentaje").value(20));
        await().atMost(ESPERA).until(() -> avisos(nombre) == 2);

        // Vendedor no aprueba ni quita
        como(vendedor, post(BASE + "/" + id + "/aprobacion")).andExpect(status().isForbidden());
        rechazar(vendedor, id, "no").andExpect(status().isForbidden());

        como(admin, post(BASE + "/" + id + "/aprobacion")).andExpect(status().isOk())
                .andExpect(jsonPath("$.aprobacion").value("APROBADO"))
                .andExpect(jsonPath("$.estado").value("VIGENTE"));
        assertThat(precioPublico(p)).isEqualTo(5590);
        como(admin, post(BASE + "/" + id + "/aprobacion")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("review-not-pending"));
        await().atMost(ESPERA).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM auditoria WHERE entidad = 'descuento' AND entidad_id = ? AND accion IN "
                        + "('DESCUENTO_PROPUESTO', 'DESCUENTO_CAMBIO_PROPUESTO', 'DESCUENTO_APROBADO')",
                Integer.class, String.valueOf(id)) == 3);
    }

    @Test
    void vendedorProponeCambio_rigeElAprobado_hastaAprobarORechazar() throws Exception {
        String nombre = "Sobre con cambio " + UUID.randomUUID();
        long p = producto(nombre, 10000);
        int id = id(crear(admin, p, 10, null, local(ahora().plusHours(3))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.aprobacion").value("APROBADO")));
        assertThat(precioPublico(p)).isEqualTo(9000);
        assertThat(avisos(nombre)).isZero();   // lo del admin no avisa

        cambiar(vendedor, id, 30).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.porcentaje").value(10))
                .andExpect(jsonPath("$.porcentajePropuesto").value(30))
                .andExpect(jsonPath("$.precioPropuesto").value(7000));
        assertThat(precioPublico(p)).isEqualTo(9000);   // sigue el 10 %
        await().atMost(ESPERA).until(() -> avisos(nombre) == 1);
        assertThat(correos.para(admin.email()).stream().filter(c -> c.asunto().contains(nombre)).findFirst()
                .orElseThrow().asunto()).startsWith("Cambio de descuento por aprobar");

        // Rechazo: se descarta el cambio y sigue el 10 %
        rechazar(admin, id, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation"));
        rechazar(admin, id, "Muy alto para este producto").andExpect(status().isOk())
                .andExpect(jsonPath("$.aprobacion").value("APROBADO"))
                .andExpect(jsonPath("$.porcentaje").value(10))
                .andExpect(jsonPath("$.porcentajePropuesto").doesNotExist())
                .andExpect(jsonPath("$.motivoRechazo").value("Muy alto para este producto"));
        rechazar(admin, id, "otra vez").andExpect(status().isConflict());

        // Nueva propuesta y aprobación: rige el nuevo %
        cambiar(vendedor, id, 25).andExpect(status().isAccepted());
        como(admin, post(BASE + "/" + id + "/aprobacion")).andExpect(status().isOk())
                .andExpect(jsonPath("$.porcentaje").value(25))
                .andExpect(jsonPath("$.porcentajePropuesto").doesNotExist());
        assertThat(precioPublico(p)).isEqualTo(7500);

        // Un cambio directo del admin descarta la propuesta pendiente
        cambiar(vendedor, id, 40).andExpect(status().isAccepted());
        cambiar(admin, id, 5).andExpect(status().isOk())
                .andExpect(jsonPath("$.porcentaje").value(5))
                .andExpect(jsonPath("$.porcentajePropuesto").doesNotExist());
    }

    @Test
    void rechazarNuevo_quedaRechazado_yNoBloqueaOtro() throws Exception {
        long p = producto("Sobre rechazado " + UUID.randomUUID(), 5000);
        String termino = local(ahora().plusDays(1));
        int id = id(crear(vendedor, p, 50, null, termino).andExpect(status().isAccepted()));
        // Mientras está pendiente, otro descuento en esas fechas se cruza
        crear(admin, p, 10, null, termino).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("discount-overlap"));

        rechazar(admin, id, "Demasiado descuento").andExpect(status().isOk())
                .andExpect(jsonPath("$.aprobacion").value("RECHAZADO"));
        como(vendedor, get(BASE)).andExpect(jsonPath("$[?(@.id == " + id + ")].motivoRechazo").value("Demasiado descuento"));
        cambiar(vendedor, id, 40).andExpect(status().isNotFound());   // un rechazado no se edita
        como(admin, post(BASE + "/" + id + "/aprobacion")).andExpect(status().isConflict());

        // El rechazado ya no bloquea las fechas
        crear(admin, p, 10, null, termino).andExpect(status().isCreated());
        assertThat(precioPublico(p)).isEqualTo(4500);
    }

    @Test
    void aprobar_conflictosYQuitarPendiente() throws Exception {
        long p = producto("Sobre conflicto " + UUID.randomUUID(), 8000);
        // Dos propuestas en fechas distintas; luego el admin aprueba uno que se cruza con lo que ya rige
        int programado = id(crear(vendedor, p, 10, local(ahora().plusDays(2)), local(ahora().plusDays(3)))
                .andExpect(status().isAccepted()));
        int otro = id(crear(vendedor, p, 20, null, local(ahora().plusHours(5))).andExpect(status().isAccepted()));
        // Se cuela un aprobado en las fechas del programado (simula una carrera entre propuestas)
        jdbc.update("""
                INSERT INTO descuento_producto (producto_id, porcentaje, inicio, termino, creado_por)
                SELECT producto_id, 5, inicio, termino, ? FROM descuento_producto WHERE id = ?
                """, admin.id(), programado);
        como(admin, post(BASE + "/" + programado + "/aprobacion")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("discount-overlap"));

        // Quitar un pendiente lo elimina sin haber regido
        como(admin, delete(BASE + "/" + otro)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT eliminado_en IS NOT NULL FROM descuento_producto WHERE id = ?",
                Boolean.class, otro)).isTrue();
        como(admin, post(BASE + "/999999999/aprobacion")).andExpect(status().isNotFound());
    }
}
