package cl.primerplayer.catalogo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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
import cl.primerplayer.shared.api.Rol;

/**
 * Variantes de producto: un producto (sleeves, Battle Deck…) con varios colores o modelos, cada uno con su stock.
 * El total del producto es la suma; las ventas, ajustes y devoluciones van a la variante.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class VariantesIntegracionTest {

    static final String PRODUCTOS = "/api/v1/admin/productos";
    static final String INVENTARIO = "/api/v1/admin/inventario";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

    UsuarioConToken admin, vendedor;

    @BeforeEach
    void usuarios() {
        admin = TokensDePrueba.crear(jdbc, encoder, Rol.ADMIN);
        vendedor = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR);
    }

    ResultActions como(UsuarioConToken u, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.header(HttpHeaders.AUTHORIZATION, u.bearer()).contentType(MediaType.APPLICATION_JSON));
    }

    static String producto(String nombre, String etiqueta, String variantes) {
        return """
            {"nombre":"%s","precio":3000,"categoria":"tcg","publicado":true,"imagenes":[],
             "etiquetaVariante":%s,"variantes":%s}
            """.formatted(nombre, etiqueta == null ? "null" : "\"" + etiqueta + "\"", variantes);
    }

    static <T> T leer(ResultActions r, String path) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
    }

    long variante(long productoId, String nombre) {
        return jdbc.queryForObject("SELECT id FROM producto_variante WHERE producto_id = ? AND nombre = ? AND eliminado_en IS NULL",
                Long.class, productoId, nombre);
    }

    int stockVariante(long id) {
        return jdbc.queryForObject("SELECT stock FROM producto_variante WHERE id = ?", Integer.class, id);
    }

    int stockProducto(long id) {
        return jdbc.queryForObject("SELECT stock FROM producto WHERE id = ?", Integer.class, id);
    }

    ResultActions ajustar(long productoId, Long varianteId, int delta) throws Exception {
        return como(admin, post(INVENTARIO + "/" + productoId + "/ajustes").content(
                "{\"delta\":%d,\"motivo\":\"Ingreso\"%s}".formatted(delta, varianteId == null ? "" : ",\"varianteId\":" + varianteId)));
    }

    static String lineaPos(long producto, Long variante, int cantidad) {
        return "{\"type\":\"product\",\"itemId\":%d,\"quantity\":%d%s}".formatted(producto, cantidad,
                variante == null ? "" : ",\"varianteId\":" + variante);
    }

    ResultActions vender(String lineas, long total) throws Exception {
        return como(vendedor, post("/api/v1/admin/pos/ventas").header("Idempotency-Key", UUID.randomUUID().toString())
                .content("{\"lineas\":[" + lineas + "],\"pagos\":[{\"method\":\"efectivo\",\"amount\":%d,\"details\":{\"cashReceived\":%d,\"changeGiven\":0}}]}"
                        .formatted(total, total)));
    }

    @Test
    void productoConVariantes_stockPorVariante_ventaYDevolucion() throws Exception {
        String ean = TokensDePrueba.ean13();
        var creado = como(admin, post(PRODUCTOS).content(producto("Sleeves Dragon Shield", "Color",
                "[{\"nombre\":\"Negro\"},{\"nombre\":\"Rojo\",\"codigoBarras\":\"" + ean + "\"}]")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.etiquetaVariante").value("Color"))
                .andExpect(jsonPath("$.variantes", hasSize(2)))
                .andExpect(jsonPath("$.variantes[0].nombre").value("Negro"))
                .andExpect(jsonPath("$.variantes[1].codigoBarras").value(ean))
                .andExpect(jsonPath("$.stock").value(0));
        long id = ((Number) leer(creado, "$.id")).longValue();
        long negro = variante(id, "Negro");
        long rojo = variante(id, "Rojo");

        // Sin decir la variante no se ajusta; con ella, el total es la suma
        ajustar(id, null, 5).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("variant-required"));
        ajustar(id, negro, 4).andExpect(status().isOk()).andExpect(jsonPath("$.stock").value(4))
                .andExpect(jsonPath("$.stockVariante").value(4));
        ajustar(id, rojo, 6).andExpect(jsonPath("$.stock").value(10)).andExpect(jsonPath("$.varianteId").value(rojo));
        assertThat(stockProducto(id)).isEqualTo(10);
        como(admin, get(INVENTARIO + "/" + id + "/movimientos"))
                .andExpect(jsonPath("$.content[0].varianteNombre").value("Rojo"));

        // La tienda ve las variantes para elegir (sin códigos de barras)
        mvc.perform(get("/api/v1/productos/" + id))
                .andExpect(jsonPath("$.etiquetaVariante").value("Color"))
                .andExpect(jsonPath("$.variantes[1].nombre").value("Rojo"))
                .andExpect(jsonPath("$.variantes[1].stock").value(6))
                .andExpect(jsonPath("$.variantes[1].codigoBarras").value(nullValue()));
        mvc.perform(post("/api/v1/carrito/validacion").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lineas\":[" + lineaPos(id, null, 1) + "]}"))
                .andExpect(jsonPath("$.errors[0].code").value("variant-required"));
        mvc.perform(post("/api/v1/carrito/validacion").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lineas\":[" + lineaPos(id, rojo, 7) + "]}"))
                .andExpect(jsonPath("$.errors[0].code").value("stock-limit"));

        // El escáner encuentra el producto también por el código propio de la variante
        como(vendedor, get("/api/v1/admin/pos/productos/codigo/" + ean)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));

        // Mostrador: dos variantes del mismo producto en una venta
        vender(lineaPos(id, null, 1), 3000).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("variant-required"));
        var venta = vender(lineaPos(id, rojo, 2) + "," + lineaPos(id, negro, 1), 9000).andExpect(status().isCreated());
        String codigo = leer(venta, "$.code");
        assertThat(stockVariante(rojo)).isEqualTo(4);
        assertThat(stockVariante(negro)).isEqualTo(3);
        assertThat(stockProducto(id)).isEqualTo(7);
        assertThat(jdbc.queryForList("SELECT nombre FROM pedido_item i JOIN pedido p ON p.id = i.pedido_id WHERE p.codigo = ? ORDER BY i.id",
                String.class, codigo)).containsExactly("Sleeves Dragon Shield — Rojo", "Sleeves Dragon Shield — Negro");

        // Devolución: vuelve a la variante vendida; sin decir cuál (vendido en dos) no se puede
        como(vendedor, get("/api/v1/admin/pos/ventas/" + codigo + "/reembolso"))
                .andExpect(jsonPath("$.items[0].varianteId").value(rojo));
        como(vendedor, post("/api/v1/admin/pos/reembolsos").header("Idempotency-Key", UUID.randomUUID().toString())
                .content(devolucion(codigo, "{\"type\":\"product\",\"itemId\":" + id + ",\"quantity\":1}")))
                .andExpect(status().is4xxClientError());
        como(vendedor, post("/api/v1/admin/pos/reembolsos").header("Idempotency-Key", UUID.randomUUID().toString())
                .content(devolucion(codigo, "{\"type\":\"product\",\"itemId\":" + id + ",\"quantity\":1,\"varianteId\":" + rojo + "}")))
                .andExpect(status().isCreated());
        assertThat(stockVariante(rojo)).isEqualTo(5);
        assertThat(stockVariante(negro)).isEqualTo(3);

        // Anular otra venta repone la variante correcta
        var otra = vender(lineaPos(id, negro, 1), 3000).andExpect(status().isCreated());
        como(admin, post("/api/v1/admin/pos/ventas/" + leer(otra, "$.code") + "/anulacion"))
                .andExpect(status().isOk());
        assertThat(stockVariante(negro)).isEqualTo(3);
    }

    static String devolucion(String venta, String item) {
        return "{\"codigoVenta\":\"" + venta + "\",\"items\":[" + item + "],\"motivo\":\"Falla de fábrica\","
                + "\"devolucion\":{\"medio\":\"efectivo\"}}";
    }

    @Test
    void editarVariantes_renombrarAgregarQuitarYVolverASimple() throws Exception {
        var creado = como(admin, post(PRODUCTOS).content(producto("Battle Deck ex", "Pokémon",
                "[{\"nombre\":\"Sylveon\"},{\"nombre\":\"Umbreon\"}]"))).andExpect(status().isCreated());
        long id = ((Number) leer(creado, "$.id")).longValue();
        long sylveon = variante(id, "Sylveon");
        long umbreon = variante(id, "Umbreon");
        ajustar(id, umbreon, 2).andExpect(status().isOk());

        // Nombres repetidos (sin distinguir mayúsculas ni tildes) y sin nombre: 400
        como(admin, put(PRODUCTOS + "/" + id).header(HttpHeaders.IF_MATCH, "\"0\"").content(producto("Battle Deck ex", "Pokémon",
                "[{\"id\":" + sylveon + ",\"nombre\":\"Sylveon\"},{\"nombre\":\"SYLVEÓN\"}]")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation"));
        como(admin, put(PRODUCTOS + "/" + id).header(HttpHeaders.IF_MATCH, "\"0\"").content(producto("Battle Deck ex", "Pokémon",
                "[{\"id\":" + sylveon + ",\"nombre\":\"\"}]")))
                .andExpect(status().isBadRequest());
        // Quitar una variante con stock: 400
        como(admin, put(PRODUCTOS + "/" + id).header(HttpHeaders.IF_MATCH, "\"0\"").content(producto("Battle Deck ex", "Pokémon",
                "[{\"id\":" + sylveon + ",\"nombre\":\"Sylveon\"}]")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].message", containsString("todavía tiene 2")));

        // Renombrar, intercambiar orden y agregar una nueva
        var editado = como(admin, put(PRODUCTOS + "/" + id).header(HttpHeaders.IF_MATCH, "\"0\"").content(producto("Battle Deck ex", "Pokémon",
                "[{\"id\":" + umbreon + ",\"nombre\":\"Umbreon ex\"},{\"id\":" + sylveon + ",\"nombre\":\"Sylveon ex\"},{\"nombre\":\"Pikachu\"}]")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantes[0].nombre").value("Umbreon ex"))
                .andExpect(jsonPath("$.variantes[0].stock").value(2))
                .andExpect(jsonPath("$.variantes[2].nombre").value("Pikachu"));
        int version = leer(editado, "$.version");

        // Sin "variantes" en el PUT no cambian (clientes antiguos)
        como(admin, put(PRODUCTOS + "/" + id).header(HttpHeaders.IF_MATCH, "\"" + version + "\"")
                .content("{\"nombre\":\"Battle Deck ex\",\"precio\":3500,\"categoria\":\"tcg\",\"publicado\":true,\"imagenes\":[]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.variantes", hasSize(3)))
                .andExpect(jsonPath("$.etiquetaVariante").value("Pokémon"));

        // Volver a producto simple: queda la variante con stock, sin nombre
        long pikachu = variante(id, "Pikachu");
        String body = producto("Battle Deck ex", null, "[{\"id\":" + umbreon + ",\"nombre\":null}]");
        como(admin, put(PRODUCTOS + "/" + id).header(HttpHeaders.IF_MATCH, "\"" + (version + 1) + "\"").content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etiquetaVariante").value(nullValue()))
                .andExpect(jsonPath("$.variantes", hasSize(1)))
                .andExpect(jsonPath("$.stock").value(2));
        assertThat(jdbc.queryForObject("SELECT eliminado_en IS NOT NULL FROM producto_variante WHERE id = ?", Boolean.class,
                pikachu)).isTrue();
        // Ya sin variedad, el ajuste vuelve a no pedir variante
        ajustar(id, null, 1).andExpect(status().isOk()).andExpect(jsonPath("$.stock").value(3));
        mvc.perform(get("/api/v1/productos/" + id)).andExpect(jsonPath("$.variantes", hasSize(0)));
    }

    @Test
    void productoInsertadoPorScript_naceConSuVarianteUnica() {
        Long id = jdbc.queryForObject("""
                INSERT INTO producto (nombre, precio, categoria_id, stock, publicado)
                VALUES ('Figura script', 1000, (SELECT id FROM categoria WHERE slug = 'tcg'), 7, true) RETURNING id
                """, Long.class);
        assertThat(stockProducto(id)).isEqualTo(7);
        List<Integer> stocks = jdbc.queryForList(
                "SELECT stock FROM producto_variante WHERE producto_id = ? AND nombre IS NULL", Integer.class, id);
        assertThat(stocks).containsExactly(7);
    }
}
