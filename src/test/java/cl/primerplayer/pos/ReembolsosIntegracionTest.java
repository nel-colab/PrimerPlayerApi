package cl.primerplayer.pos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
class ReembolsosIntegracionTest {

    static final String REEMBOLSOS = "/api/v1/admin/pos/reembolsos";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

    UsuarioConToken vendedor, admin, cliente;

    @BeforeEach
    void usuarios() {
        vendedor = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR);
        admin = TokensDePrueba.crear(jdbc, encoder, Rol.ADMIN);
        cliente = TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE);
    }

    // ---------- helpers ----------

    long producto(long precio, int stock) {
        return jdbc.queryForObject("""
                INSERT INTO producto (nombre, precio, categoria_id, stock, publicado, codigo_barras)
                VALUES (?, ?, (SELECT id FROM categoria WHERE slug = 'tcg'), ?, true, ?) RETURNING id
                """, Long.class, "Mazo " + UUID.randomUUID(), precio, stock, TokensDePrueba.ean13());
    }

    long evento(long precio, int cupos) {
        return jdbc.queryForObject("""
                INSERT INTO evento (titulo, tipo, fecha_hora, lugar, precio, cupos_totales, descripcion, publicado)
                VALUES ('Torneo reembolso', 'torneo-tcg', now() + interval '7 days', 'Tienda', ?, ?, 'x', true) RETURNING id
                """, Long.class, precio, cupos);
    }

    int stock(long id) {
        return jdbc.queryForObject("SELECT stock FROM producto WHERE id = ?", Integer.class, id);
    }

    int cuposOcupados(long evento) {
        return jdbc.queryForObject("SELECT cupos_ocupados FROM evento WHERE id = ?", Integer.class, evento);
    }

    static String linea(String tipo, long id, int cantidad) {
        return "{\"type\":\"%s\",\"itemId\":%d,\"quantity\":%d}".formatted(tipo, id, cantidad);
    }

    static String efectivo(long monto, long recibido) {
        return "{\"method\":\"efectivo\",\"amount\":%d,\"details\":{\"cashReceived\":%d}}".formatted(monto, recibido);
    }

    ResultActions como(UsuarioConToken u, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(u == null ? req : req.header(HttpHeaders.AUTHORIZATION, u.bearer()));
    }

    /** Venta de mostrador pagada en efectivo exacto. @return código */
    String vender(String lineas, long total) throws Exception {
        var r = como(vendedor, post("/api/v1/admin/pos/ventas").contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content("{\"lineas\":[" + lineas + "],\"pagos\":[" + efectivo(total, total) + "]}"))
                .andExpect(status().isCreated());
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.code");
    }

    static String item(String tipo, long id, int cantidad, boolean danado) {
        return "{\"type\":\"%s\",\"itemId\":%d,\"quantity\":%d,\"damaged\":%s}".formatted(tipo, id, cantidad, danado);
    }

    static String devolucion(String venta, String items, String motivo, String medio, String cambio) {
        return "{\"codigoVenta\":\"%s\",\"items\":[%s],\"motivo\":%s%s%s}".formatted(venta, items,
                motivo == null ? "null" : "\"" + motivo + "\"",
                medio == null ? "" : ",\"devolucion\":{\"medio\":\"" + medio + "\",\"referencia\":\"Op. 77\"}",
                cambio == null ? "" : ",\"cambio\":" + cambio);
    }

    ResultActions reembolsar(UsuarioConToken u, String body, String clave) throws Exception {
        return como(u, post(REEMBOLSOS).contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", clave)
                .content(body));
    }

    ResultActions reembolsar(String body) throws Exception {
        return reembolsar(vendedor, body, UUID.randomUUID().toString());
    }

    static String campo(ResultActions r, String path) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
    }

    // ---------- devolución de dinero ----------

    @Test
    void devolucionParcial_reponeStockSoloLoBueno_yNoPermiteDevolverDeMas() throws Exception {
        long p = producto(5000, 10);
        String venta = vender(linea("product", p, 3), 15000);
        assertThat(stock(p)).isEqualTo(7);

        como(vendedor, get("/api/v1/admin/pos/ventas/" + venta + "/reembolso"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.sale.code").value(venta))
                .andExpect(jsonPath("$.items[0].available").value(3))
                .andExpect(jsonPath("$.deadline").exists());

        var r = reembolsar(devolucion(venta, item("product", p, 1, false) , "Falla de fábrica", "efectivo", null))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.code").value(matchesPattern("RB-\\d{4}-\\d{6}")))
                .andExpect(jsonPath("$.type").value("DEVOLUCION"))
                .andExpect(jsonPath("$.saleCode").value(venta))
                .andExpect(jsonPath("$.reason").value("Falla de fábrica"))
                .andExpect(jsonPath("$.itemsAmount").value(5000))
                .andExpect(jsonPath("$.refundedAmount").value(5000))
                .andExpect(jsonPath("$.exchangeAmount").value(0))
                .andExpect(jsonPath("$.method").value("efectivo"))
                .andExpect(jsonPath("$.reference").value("Op. 77"))
                .andExpect(jsonPath("$.seller").value("Prueba VENDEDOR"))
                .andExpect(jsonPath("$.items[0].condition").value("BUENO"));
        String codigo = campo(r, "$.code");
        assertThat(stock(p)).isEqualTo(8);
        assertThat(jdbc.queryForObject("SELECT tipo FROM movimiento_stock WHERE referencia = ?", String.class, codigo))
                .isEqualTo("DEVOLUCION");

        // Dañado: se registra pero no vuelve al stock
        reembolsar(devolucion(venta, item("product", p, 1, true), "Llegó roto", "transferencia", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].condition").value("DANADO"));
        assertThat(stock(p)).isEqualTo(8);

        // Queda 1: pedir 2 falla con maxAllowed
        reembolsar(devolucion(venta, item("product", p, 2, false), "Otra vez", "efectivo", null))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("refund-quantity-exceeded"))
                .andExpect(jsonPath("$.errors[0].line").value(0))
                .andExpect(jsonPath("$.errors[0].maxAllowed").value(1));
        // Un ítem que no es de la venta
        reembolsar(devolucion(venta, item("product", producto(100, 1), 1, false), "x x", "efectivo", null))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("refund-quantity-exceeded"));

        como(vendedor, get("/api/v1/admin/pos/ventas/" + venta + "/reembolso"))
                .andExpect(jsonPath("$.items[0].refunded").value(2))
                .andExpect(jsonPath("$.items[0].available").value(1))
                .andExpect(jsonPath("$.refunds", hasSize(2)))
                .andExpect(jsonPath("$.sale.status").value("ENTREGADO"));   // la venta original no cambia
        como(vendedor, get(REEMBOLSOS + "/" + codigo)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].unitPrice").value(5000));
        como(vendedor, get(REEMBOLSOS).param("fecha", LocalDate.now(FechasTienda.ZONA).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == '" + codigo + "')].saleCode").value(venta));

        // Auditoría (después del commit)
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM auditoria WHERE entidad = 'reembolso' AND entidad_id = ? AND accion = 'REEMBOLSO_REGISTRADO'",
                Integer.class, codigo) == 1);

        // Una venta con reembolsos ya no se anula (repondría dos veces)
        como(admin, post("/api/v1/admin/pos/ventas/" + venta + "/anulacion"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("order-invalid-state"));
    }

    @Test
    void notaDeCredito_emiteCodigo() throws Exception {
        long p = producto(3000, 5);
        String venta = vender(linea("product", p, 1), 3000);
        reembolsar(devolucion(venta, item("product", p, 1, false), "No le gustó", "nota-credito", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.method").value("nota-credito"))
                .andExpect(jsonPath("$.creditNoteCode").value(matchesPattern("NC-\\d{4}-\\d{6}")));
    }

    @Test
    void validaciones() throws Exception {
        long p = producto(3000, 5);
        String venta = vender(linea("product", p, 2), 6000);
        String it = item("product", p, 1, false);

        reembolsar(devolucion(venta, it, null, "efectivo", null))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation"));
        reembolsar(devolucion(venta, it, "Falla", null, null))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("refund-method-required"));
        reembolsar(devolucion(venta, it, "Falla", " ", null))   // medio en blanco = sin medio
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("refund-method-required"));
        reembolsar(devolucion(venta, it, "Falla", "webpay", null))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation"));
        reembolsar(devolucion(venta, "", "Falla", "efectivo", null))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation"));
        reembolsar(devolucion(venta, it + "," + it, "Falla", "efectivo", null))
                .andExpect(status().isBadRequest());
        reembolsar(devolucion(venta, item("product", p, 0, false), "Falla", "efectivo", null))
                .andExpect(status().isBadRequest());
        reembolsar(devolucion(venta, item("otro", p, 1, false), "Falla", "efectivo", null))
                .andExpect(status().isBadRequest());
        reembolsar(devolucion("PP-0000-000000", it, "Falla", "efectivo", null))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("item-unavailable"));
        como(vendedor, get("/api/v1/admin/pos/ventas/PP-0000-000000/reembolso")).andExpect(status().isNotFound());
        como(vendedor, get(REEMBOLSOS + "/RB-0000-000000")).andExpect(status().isNotFound());
        como(vendedor, get(REEMBOLSOS).param("fecha", "ayer")).andExpect(status().isBadRequest());
        // Sin Idempotency-Key
        como(vendedor, post(REEMBOLSOS).contentType(MediaType.APPLICATION_JSON)
                .content(devolucion(venta, it, "Falla", "efectivo", null)))
                .andExpect(status().isBadRequest());
        // Pagos sin cambio
        reembolsar(devolucion(venta, it, "Falla", "efectivo", "{\"lineas\":[],\"pagos\":[" + efectivo(1000, 1000) + "]}"))
                .andExpect(status().isBadRequest());
        assertThat(stock(p)).isEqualTo(3);   // nada quedó a medias
    }

    // ---------- elegibilidad y plazo ----------

    @Test
    void plazoVencido_yVentasNoElegibles() throws Exception {
        long p = producto(3000, 10);
        String vieja = vender(linea("product", p, 1), 3000);
        jdbc.update("UPDATE pedido SET pagado_en = now() - interval '31 days', creado_en = now() - interval '31 days' WHERE codigo = ?", vieja);
        como(vendedor, get("/api/v1/admin/pos/ventas/" + vieja + "/reembolso"))
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.reason").value("refund-window-expired"));
        reembolsar(devolucion(vieja, item("product", p, 1, false), "Falla", "efectivo", null))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("refund-window-expired"));

        String anulada = vender(linea("product", p, 1), 3000);
        como(admin, post("/api/v1/admin/pos/ventas/" + anulada + "/anulacion")).andExpect(status().isOk());
        como(vendedor, get("/api/v1/admin/pos/ventas/" + anulada + "/reembolso"))
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.reason").value("refund-not-eligible"));
        reembolsar(devolucion(anulada, item("product", p, 1, false), "Falla", "efectivo", null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("refund-not-eligible"));

        // Pedido web: no entregado → no; entregado → sí
        String web = vender(linea("product", p, 1), 3000);
        jdbc.update("UPDATE pedido SET canal = 'web', vendedor_id = NULL, cliente_id = ?, estado = 'LISTO_RETIRO' WHERE codigo = ?",
                cliente.id(), web);
        reembolsar(devolucion(web, item("product", p, 1, false), "Falla", "efectivo", null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("refund-not-eligible"));
        jdbc.update("UPDATE pedido SET estado = 'ENTREGADO' WHERE codigo = ?", web);
        reembolsar(devolucion(web, item("product", p, 1, false), "Falla", "debito", null))
                .andExpect(status().isCreated());
    }

    // ---------- cambios ----------

    @Test
    void cambio_conCobroExtra() throws Exception {
        long p = producto(5000, 5);
        long otro = producto(8000, 5);
        String venta = vender(linea("product", p, 1), 5000);

        String cambio = "{\"lineas\":[" + linea("product", otro, 1) + "],\"pagos\":[" + efectivo(3000, 5000) + "]}";
        var r = reembolsar(devolucion(venta, item("product", p, 1, false), "Quiere otro mazo", null, cambio))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("CAMBIO"))
                .andExpect(jsonPath("$.itemsAmount").value(5000))
                .andExpect(jsonPath("$.exchangeAmount").value(5000))
                .andExpect(jsonPath("$.refundedAmount").value(0))
                .andExpect(jsonPath("$.method").doesNotExist())
                .andExpect(jsonPath("$.exchangeTotal").value(8000))
                .andExpect(jsonPath("$.extraCharged").value(3000));
        String ventaCambio = campo(r, "$.exchangeSaleCode");
        assertThat(stock(p)).isEqualTo(5);
        assertThat(stock(otro)).isEqualTo(4);

        como(vendedor, get("/api/v1/admin/pedidos").param("codigo", ventaCambio))
                .andExpect(jsonPath("$.content[0].total").value(8000))
                .andExpect(jsonPath("$.content[0].payments", hasSize(2)))
                .andExpect(jsonPath("$.content[0].payments[?(@.method == 'cambio')].amount").value(5000))
                .andExpect(jsonPath("$.content[0].payments[?(@.method == 'efectivo')].details.changeGiven").value(2000));
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM auditoria WHERE entidad = 'reembolso' AND accion = 'CAMBIO_REGISTRADO' AND entidad_id = ?",
                Integer.class, campo(r, "$.code")) == 1);
        // La venta de cambio tampoco se anula
        como(admin, post("/api/v1/admin/pos/ventas/" + ventaCambio + "/anulacion"))
                .andExpect(status().isConflict());
    }

    @Test
    void cambio_conExcedenteDevuelto_yPorElMismoProductoSinStock() throws Exception {
        long p = producto(10000, 1);
        long barato = producto(4000, 5);
        String venta = vender(linea("product", p, 1), 10000);
        assertThat(stock(p)).isZero();

        // Mismo producto (otra unidad): primero vuelve al stock lo devuelto
        reembolsar(devolucion(venta, item("product", p, 1, false), "Cambio por falla", null,
                "{\"lineas\":[" + linea("product", p, 1) + "]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.exchangeAmount").value(10000))
                .andExpect(jsonPath("$.extraCharged").value(0));
        assertThat(stock(p)).isZero();

        String venta2 = vender(linea("product", barato, 1), 4000);
        long caro = producto(9000, 3);
        String venta3 = vender(linea("product", caro, 1), 9000);
        reembolsar(devolucion(venta3, item("product", caro, 1, false), "Prefiere algo más barato", "efectivo",
                "{\"lineas\":[" + linea("product", barato, 1) + "]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.exchangeAmount").value(4000))
                .andExpect(jsonPath("$.refundedAmount").value(5000))
                .andExpect(jsonPath("$.method").value("efectivo"));
        // Excedente sin medio → refund-method-required, y nada queda a medias
        int stockBarato = stock(barato);
        reembolsar(devolucion(venta2, item("product", barato, 1, false), "x x x", null,
                "{\"lineas\":[" + linea("product", producto(1000, 2), 1) + "]}"))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("refund-method-required"));
        assertThat(stock(barato)).isEqualTo(stockBarato);
        // Cobro extra que no cuadra
        reembolsar(devolucion(venta2, item("product", barato, 1, false), "x x x", null,
                "{\"lineas\":[" + linea("product", caro, 1) + "],\"pagos\":[" + efectivo(1000, 1000) + "]}"))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("payments-mismatch"));
        // Producto del cambio sin stock
        reembolsar(devolucion(venta2, item("product", barato, 1, false), "x x x", "efectivo",
                "{\"lineas\":[" + linea("product", producto(1000, 0), 1) + "]}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("out-of-stock"));
        assertThat(stock(barato)).isEqualTo(stockBarato);
    }

    // ---------- eventos ----------

    @Test
    void evento_liberaCupos_parcialYTotal() throws Exception {
        long e = evento(2000, 10);
        String venta = vender(linea("event", e, 3), 6000);
        assertThat(cuposOcupados(e)).isEqualTo(3);

        reembolsar(devolucion(venta, item("event", e, 1, false), "No puede asistir", "efectivo", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].condition").doesNotExist());
        assertThat(cuposOcupados(e)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT i.cantidad FROM inscripcion i JOIN pedido p ON p.id = i.pedido_id WHERE p.codigo = ?",
                Integer.class, venta)).isEqualTo(2);

        reembolsar(devolucion(venta, item("event", e, 2, false), "No pueden asistir", "efectivo", null))
                .andExpect(status().isCreated());
        assertThat(cuposOcupados(e)).isZero();
        assertThat(jdbc.queryForObject("SELECT i.estado FROM inscripcion i JOIN pedido p ON p.id = i.pedido_id WHERE p.codigo = ?",
                String.class, venta)).isEqualTo("CANCELADA");
    }

    @Test
    void evento_yaOcurrido_noSeReembolsa() throws Exception {
        long e = evento(2000, 10);
        long p = producto(1000, 5);
        String venta = vender(linea("product", p, 1) + "," + linea("event", e, 1), 3000);
        jdbc.update("UPDATE evento SET fecha_hora = now() - interval '1 hour' WHERE id = ?", e);
        reembolsar(devolucion(venta, item("product", p, 1, false) + "," + item("event", e, 1, false), "Falla",
                "efectivo", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("event-past"))
                .andExpect(jsonPath("$.errors[0].line").value(1));
        assertThat(stock(p)).isEqualTo(4);   // se deshizo todo
    }

    // ---------- idempotencia y concurrencia ----------

    @Test
    void idempotencia() throws Exception {
        long p = producto(2000, 5);
        String venta = vender(linea("product", p, 2), 4000);
        String clave = UUID.randomUUID().toString();
        String body = devolucion(venta, item("product", p, 1, false), "Falla", "efectivo", null);

        String a = campo(reembolsar(vendedor, body, clave).andExpect(status().isCreated()), "$.code");
        String b = campo(reembolsar(vendedor, body, clave).andExpect(status().isCreated()), "$.code");
        assertThat(b).isEqualTo(a);
        assertThat(stock(p)).isEqualTo(4);   // repuso una sola vez
        reembolsar(vendedor, devolucion(venta, item("product", p, 1, false), "Otro motivo", "efectivo", null), clave)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("idempotency-conflict"));
    }

    @Test
    void concurrencia_noSeDevuelveMasDeLoVendido() throws Exception {
        long p = producto(1000, 10);
        String venta = vender(linea("product", p, 3), 3000);
        int hilos = 6;
        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        List<Future<Integer>> resultados = new ArrayList<>();
        try {
            for (int i = 0; i < hilos; i++) {
                resultados.add(pool.submit(() -> {
                    largada.await();
                    return reembolsar(devolucion(venta, item("product", p, 1, false), "Concurrente", "efectivo", null))
                            .andReturn().getResponse().getStatus();
                }));
            }
            largada.countDown();
            int ok = 0;
            for (Future<Integer> f : resultados) {
                if (f.get() == 201) {
                    ok++;
                }
            }
            assertThat(ok).isEqualTo(3);
        } finally {
            pool.shutdownNow();
        }
        assertThat(stock(p)).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT cantidad_reembolsada FROM pedido_item i JOIN pedido v ON v.id = i.pedido_id WHERE v.codigo = ?",
                Integer.class, venta)).isEqualTo(3);
    }

    @Test
    void openApiIncluyeLosEndpoints() throws Exception {
        mvc.perform(get("/api/v1/openapi.json")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/admin/pos/reembolsos'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/pos/reembolsos'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/pos/reembolsos/{codigo}'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/pos/ventas/{codigo}/reembolso'].get").exists());
    }

    // ---------- seguridad: matriz rol × endpoint ----------

    @Test
    void seguridad() throws Exception {
        long p = producto(1000, 5);
        String venta = vender(linea("product", p, 2), 2000);
        String hoy = LocalDate.now(FechasTienda.ZONA).toString();
        String body = devolucion(venta, item("product", p, 1, false), "Falla", "efectivo", null);

        for (UsuarioConToken u : new UsuarioConToken[] {null, cliente}) {
            int esperado = u == null ? 401 : 403;
            como(u, get("/api/v1/admin/pos/ventas/" + venta + "/reembolso")).andExpect(status().is(esperado));
            reembolsar(u, body, UUID.randomUUID().toString()).andExpect(status().is(esperado));
            como(u, get(REEMBOLSOS).param("fecha", hoy)).andExpect(status().is(esperado));
            como(u, get(REEMBOLSOS + "/RB-0000-000000")).andExpect(status().is(esperado));
        }
        for (UsuarioConToken u : new UsuarioConToken[] {vendedor, admin}) {
            como(u, get("/api/v1/admin/pos/ventas/" + venta + "/reembolso")).andExpect(status().isOk());
            String codigo = campo(reembolsar(u, body, UUID.randomUUID().toString()).andExpect(status().isCreated()), "$.code");
            como(u, get(REEMBOLSOS).param("fecha", hoy)).andExpect(status().isOk());
            como(u, get(REEMBOLSOS + "/" + codigo)).andExpect(status().isOk());
        }
        assertThat(stock(p)).isEqualTo(5);
    }
}
