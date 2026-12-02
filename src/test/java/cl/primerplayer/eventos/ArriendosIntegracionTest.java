package cl.primerplayer.eventos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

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
import cl.primerplayer.checkout.PasarelaWebpayFalsa;
import cl.primerplayer.checkout.api.CheckoutUseCase;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.Rol;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, PasarelaWebpayFalsa.Config.class})
@ActiveProfiles("test")
class ArriendosIntegracionTest {

    static final String ADMIN = "/api/v1/admin/arriendos";
    static final String CONSOLAS = ADMIN + "/consolas";
    static final String ME = "/api/v1/me/arriendos";
    static final AtomicInteger DIA = new AtomicInteger(2);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;
    @Autowired PasarelaWebpayFalsa webpay;
    @Autowired CheckoutUseCase checkout;

    UsuarioConToken admin, vendedor, cliente, otroCliente;

    @BeforeEach
    void usuarios() {
        admin = TokensDePrueba.crear(jdbc, encoder, Rol.ADMIN);
        vendedor = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR);
        cliente = TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE);
        otroCliente = TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE);
    }

    /** Un día abierto (no lunes) cercano, distinto en cada llamada: dentro de los 60 días que se puede reservar. */
    static LocalDate diaAbierto() {
        LocalDate d;
        do {
            d = LocalDate.now(FechasTienda.ZONA).plusDays(DIA.getAndIncrement());
        } while (DayOfWeek.MONDAY.equals(d.getDayOfWeek()));
        return d;
    }

    static LocalDate lunes() {
        LocalDate d = LocalDate.now(FechasTienda.ZONA).plusDays(1);
        while (!DayOfWeek.MONDAY.equals(d.getDayOfWeek())) {
            d = d.plusDays(1);
        }
        return d;
    }

    private ResultActions como(UsuarioConToken u, MockHttpServletRequestBuilder r) throws Exception {
        return mvc.perform(r.header(HttpHeaders.AUTHORIZATION, u.bearer()));
    }

    private ResultActions json(UsuarioConToken u, MockHttpServletRequestBuilder r, String body) throws Exception {
        return como(u, r.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    static String consola(String nombre) {
        return """
            {"nombre":"%s","descripcion":"Con dos controles","precioMediaHora":2000,"precioHora":3500,
             "horaDesde":"14:00","horaHasta":"20:00"}""".formatted(nombre);
    }

    static long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private long consolaAprobada() throws Exception {
        return id(json(admin, post(CONSOLAS), consola("PS5 " + UUID.randomUUID().toString().substring(0, 6)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.aprobacion").value("APROBADO")));
    }

    @Test
    void consolaDelVendedor_quedaPendiente_hastaQueElAdminLaAprueba() throws Exception {
        String nombre = "Switch " + UUID.randomUUID().toString().substring(0, 6);
        long id = id(json(vendedor, post(CONSOLAS), consola(nombre))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.aprobacion").value("PENDIENTE")));

        mvc.perform(get("/api/v1/arriendos/consolas")).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(not(hasItem((int) id))));
        json(vendedor, post(CONSOLAS + "/" + id + "/aprobacion"), "{}").andExpect(status().isForbidden());
        json(vendedor, post(CONSOLAS), consola(nombre.toUpperCase())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("console-name-taken"));

        json(admin, post(CONSOLAS + "/" + id + "/rechazo"), "{\"motivo\":\"Precio muy bajo\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.aprobacion").value("RECHAZADO"))
                .andExpect(jsonPath("$.motivoRechazo").value("Precio muy bajo"));
        como(admin, post(CONSOLAS + "/" + id + "/aprobacion")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("console-not-pending"));

        // El vendedor corrige: vuelve a revisión; el admin aprueba y aparece en la web
        json(vendedor, put(CONSOLAS + "/" + id), consola(nombre).replace("3500", "4000"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.aprobacion").value("PENDIENTE"))
                .andExpect(jsonPath("$.precioHora").value(4000));
        como(admin, post(CONSOLAS + "/" + id + "/aprobacion")).andExpect(status().isOk())
                .andExpect(jsonPath("$.aprobacion").value("APROBADO"));
        mvc.perform(get("/api/v1/arriendos/consolas"))
                .andExpect(jsonPath("$[*].id").value(hasItem((int) id)));
        como(vendedor, get(CONSOLAS)).andExpect(jsonPath("$[*].id").value(hasItem((int) id)));

        // El admin edita directo (queda aprobada); solo el admin elimina
        json(admin, put(CONSOLAS + "/" + id), consola(nombre)).andExpect(jsonPath("$.aprobacion").value("APROBADO"));
        como(vendedor, delete(CONSOLAS + "/" + id)).andExpect(status().isForbidden());
        como(admin, delete(CONSOLAS + "/" + id)).andExpect(status().isNoContent());
        como(admin, delete(CONSOLAS + "/" + id)).andExpect(status().isNotFound());
        json(admin, put(CONSOLAS + "/" + id), consola(nombre)).andExpect(status().isNotFound());
    }

    @Test
    void consola_validaHorarioYPrecios() throws Exception {
        json(admin, post(CONSOLAS), consola("X").replace("20:00", "13:00")).andExpect(status().isBadRequest());
        json(admin, post(CONSOLAS), consola("X").replace("20:00", "19:45")).andExpect(status().isBadRequest());
        json(admin, post(CONSOLAS), consola("X").replace("2000", "0")).andExpect(status().isBadRequest());
        json(admin, post(CONSOLAS), consola(" ")).andExpect(status().isBadRequest());
        json(admin, post(CONSOLAS + "/999999/rechazo"), "{\"motivo\":\"x\"}").andExpect(status().isNotFound());
        como(cliente, get(CONSOLAS)).andExpect(status().isForbidden());
    }


    // ---------- cobro: carrito web, venta de mostrador y reembolso ----------

    static final String VALIDACION = "/api/v1/carrito/validacion";
    static final String CHECKOUT = "/api/v1/checkout";
    static final String RETORNO = "/api/v1/pagos/webpay/retorno";
    static final String POS = "/api/v1/admin/pos/ventas";
    static final String REEMBOLSOS = "/api/v1/admin/pos/reembolsos";

    /** Línea de arriendo; {@code nombre} solo en el mostrador. */
    static String arriendo(long consolaId, LocalDate dia, String hora, int minutos, String nombre) {
        String quien = nombre == null ? "" : ",\"nombre\":\"%s\",\"telefono\":\"+56911112222\"".formatted(nombre);
        return """
            {"type":"rental","itemId":%d,"quantity":1,"inicio":"%sT%s","minutos":%d%s}"""
                .formatted(consolaId, dia, hora, minutos, quien);
    }

    static String carrito(String... lineas) {
        return "{\"lineas\":[" + String.join(",", lineas) + "]}";
    }

    ResultActions validar(String... lineas) throws Exception {
        return mvc.perform(post(VALIDACION).contentType(MediaType.APPLICATION_JSON).content(carrito(lineas)));
    }

    ResultActions comprar(UsuarioConToken u, String... lineas) throws Exception {
        return json(u, post(CHECKOUT).header("Idempotency-Key", UUID.randomUUID().toString()), carrito(lineas));
    }

    /** Venta de mostrador pagada en efectivo exacto. */
    ResultActions vender(long total, String... lineas) throws Exception {
        String pago = "{\"method\":\"efectivo\",\"amount\":%d,\"details\":{\"cashReceived\":%d}}".formatted(total, total);
        return json(vendedor, post(POS).header("Idempotency-Key", UUID.randomUUID().toString()),
                "{\"lineas\":[" + String.join(",", lineas) + "],\"pagos\":[" + pago + "]}");
    }

    /** Hora cobrada en el mostrador a nombre de Diego (30 min = 2000, 60 min = 3500). */
    ResultActions mostrador(long consola, LocalDate dia, String hora, int minutos) throws Exception {
        return vender(minutos == 30 ? 2000 : 3500, arriendo(consola, dia, hora, minutos, "Diego"));
    }

    static String texto(ResultActions r, String path) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
    }

    String estadoReserva(String codigoPedido) {
        return jdbc.queryForObject("""
                SELECT r.estado FROM reserva_consola r JOIN pedido p ON p.id = r.pedido_id WHERE p.codigo = ?
                """, String.class, codigoPedido);
    }

    long reservaDe(String codigoPedido) {
        return jdbc.queryForObject("""
                SELECT r.id FROM reserva_consola r JOIN pedido p ON p.id = r.pedido_id WHERE p.codigo = ?
                """, Long.class, codigoPedido);
    }

    ResultActions retorno(String token) throws Exception {
        return mvc.perform(post(RETORNO).contentType(MediaType.APPLICATION_FORM_URLENCODED).param("token_ws", token));
    }

    @Test
    void web_laHoraVaAlCarrito_quedaApartadaMientrasSePaga_yElPagoLaConfirma() throws Exception {
        long consola = consolaAprobada();
        LocalDate dia = diaAbierto();
        String linea = arriendo(consola, dia, "15:00", 60, null);

        validar(linea).andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.lines[0].type").value("rental"))
                .andExpect(jsonPath("$.lines[0].unitPrice").value(3500))
                .andExpect(jsonPath("$.lines[0].name").value(startsWith("Arriendo PS5")))
                .andExpect(jsonPath("$.total").value(3500));

        var compra = comprar(cliente, linea).andExpect(status().isCreated())
                .andExpect(jsonPath("$.order.status").value("PENDIENTE_PAGO"))
                .andExpect(jsonPath("$.order.total").value(3500));
        String codigo = texto(compra, "$.order.code");
        assertThat(estadoReserva(codigo)).isEqualTo("PENDIENTE_PAGO");

        // Apartada: nadie más la puede tomar mientras se paga
        String base = "$.consolas[?(@.consola.id == " + consola + ")].tramos";
        mvc.perform(get("/api/v1/arriendos/disponibilidad?fecha=" + dia))
                .andExpect(jsonPath(base + "[2].libre").value(hasItem(false)))         // 15:00
                .andExpect(jsonPath(base + "[3].libre").value(hasItem(false)));        // 15:30
        validar(arriendo(consola, dia, "15:30", 30, null)).andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.errors[0].code").value("rental-slot-taken"))
                .andExpect(jsonPath("$.errors[0].itemType").value("rental"));
        comprar(otroCliente, arriendo(consola, dia, "14:30", 60, null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("rental-slot-taken"));

        retorno("tok-" + codigo).andExpect(status().isSeeOther());
        assertThat(estadoReserva(codigo)).isEqualTo("RESERVADA");
        como(cliente, get(ME)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].estado").value("RESERVADA"))
                .andExpect(jsonPath("$[0].pagada").value(true))
                .andExpect(jsonPath("$[0].precio").value(3500));
        // Pagada: la tienda no la cancela directo (se devuelve con un reembolso)
        como(vendedor, post(ADMIN + "/" + reservaDe(codigo) + "/cancelacion")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("rental-paid"));
    }

    @Test
    void web_pagoRechazadoOVencido_liberaLaHora() throws Exception {
        long consola = consolaAprobada();
        LocalDate dia = diaAbierto();
        String rechazado = texto(comprar(cliente, arriendo(consola, dia, "16:00", 30, null))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.order.total").value(2000)), "$.order.code");
        webpay.programar("tok-" + rechazado, PasarelaWebpayFalsa.Resultado.RECHAZADO);
        retorno("tok-" + rechazado).andExpect(status().isSeeOther());
        assertThat(estadoReserva(rechazado)).isEqualTo("CANCELADA");
        validar(arriendo(consola, dia, "16:00", 30, null)).andExpect(jsonPath("$.valid").value(true));

        String vencido = texto(comprar(otroCliente, arriendo(consola, dia, "16:00", 30, null))
                .andExpect(status().isCreated()), "$.order.code");
        jdbc.update("UPDATE pedido SET expira_en = now() - interval '1 minute' WHERE codigo = ?", vencido);
        webpay.programar("tok-" + vencido, PasarelaWebpayFalsa.Resultado.SIN_RESULTADO);
        checkout.expirarVencidos();
        assertThat(estadoReserva(vencido)).isEqualTo("CANCELADA");
        validar(arriendo(consola, dia, "16:00", 30, null)).andExpect(jsonPath("$.valid").value(true));
    }

    @Test
    void carrito_validaLaHora_yJuntaArriendosConProductos() throws Exception {
        long consola = consolaAprobada();
        LocalDate dia = diaAbierto();
        validar(arriendo(consola, lunes(), "15:00", 30, null),
                arriendo(consola, dia, "15:00", 45, null),
                arriendo(consola, dia, "19:31", 30, null),
                arriendo(consola, dia, "13:30", 30, null),
                arriendo(consola, LocalDate.now(FechasTienda.ZONA).minusDays(1), "15:00", 30, null),
                arriendo(consola, LocalDate.now(FechasTienda.ZONA).plusDays(90), "15:00", 30, null),
                arriendo(999999, dia, "15:00", 30, null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.errors[0].code").value("rental-invalid"))
                .andExpect(jsonPath("$.errors[1].code").value("rental-invalid"))
                .andExpect(jsonPath("$.errors[2].code").value("rental-invalid"))
                .andExpect(jsonPath("$.errors[3].code").value("rental-invalid"))
                .andExpect(jsonPath("$.errors[4].code").value("rental-invalid"))
                .andExpect(jsonPath("$.errors[5].code").value("rental-invalid"))
                .andExpect(jsonPath("$.errors[6].code").value("item-unavailable"));
        // Una hora es una sola unidad; la misma hora dos veces se agrupa; sin inicio no es un arriendo
        validar("{\"type\":\"rental\",\"itemId\":%d,\"quantity\":2,\"inicio\":\"%sT15:00\",\"minutos\":30}"
                .formatted(consola, dia)).andExpect(jsonPath("$.errors[0].code").value("invalid-quantity"));
        validar(arriendo(consola, dia, "15:00", 30, null), arriendo(consola, dia, "15:00", 30, null))
                .andExpect(status().isBadRequest());
        validar("{\"type\":\"rental\",\"itemId\":%d,\"quantity\":1}".formatted(consola)).andExpect(status().isBadRequest());
        validar("{\"type\":\"otra\",\"itemId\":1,\"quantity\":1}").andExpect(status().isBadRequest());
        // Consola pendiente de aprobación: no se arrienda
        long pendiente = id(json(vendedor, post(CONSOLAS), consola("Xbox " + UUID.randomUUID().toString().substring(0, 6))));
        validar(arriendo(pendiente, dia, "15:00", 30, null))
                .andExpect(jsonPath("$.errors[0].code").value("item-unavailable"));

        // Un carrito con producto y dos horas seguidas de la misma consola: todo se cobra junto
        long producto = jdbc.queryForObject("""
                INSERT INTO producto (nombre, precio, categoria_id, stock, publicado)
                VALUES (?, 1000, (SELECT id FROM categoria WHERE slug = 'tcg'), 5, true) RETURNING id""",
                Long.class, "Sobre " + UUID.randomUUID().toString().substring(0, 6));
        String codigo = texto(comprar(cliente, "{\"type\":\"product\",\"itemId\":%d,\"quantity\":2}".formatted(producto),
                arriendo(consola, dia, "17:00", 30, null), arriendo(consola, dia, "17:30", 60, null))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.order.total").value(2000 + 2000 + 3500)),
                "$.order.code");
        retorno("tok-" + codigo).andExpect(status().isSeeOther());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM reserva_consola r JOIN pedido p ON p.id = r.pedido_id
                WHERE p.codigo = ? AND r.estado = 'RESERVADA'""", Integer.class, codigo)).isEqualTo(2);
        como(cliente, get("/api/v1/me/pedidos/" + codigo)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.type == 'rental')].name").value(hasItem(startsWith("Arriendo PS5"))));
    }

    @Test
    void mostrador_laHoraEsUnaLineaDeLaVenta_aNombreDeQuienJuega() throws Exception {
        long consola = consolaAprobada();
        LocalDate dia = diaAbierto();
        // Sin nombre no se vende
        vender(2000, arriendo(consola, dia, "17:00", 30, " ")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("rental-name-required"));

        String venta = texto(mostrador(consola, dia, "17:00", 30).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PAGADO")), "$.code");
        assertThat(estadoReserva(venta)).isEqualTo("RESERVADA");
        mostrador(consola, dia, "17:15", 30).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("rental-slot-taken"));
        como(vendedor, get(ADMIN + "?fecha=" + dia)).andExpect(status().isOk())
                .andExpect(jsonPath("$.reservas[0].nombre").value("Diego"))
                .andExpect(jsonPath("$.reservas[0].telefono").value("+56911112222"))
                .andExpect(jsonPath("$.reservas[0].pagada").value(true));

        // Reembolso de la hora: queda libre (y no se devuelve dos veces)
        String itemId = String.valueOf(jdbc.queryForObject("""
                SELECT i.id FROM pedido_item i JOIN pedido p ON p.id = i.pedido_id WHERE p.codigo = ?""",
                Long.class, venta));
        String devolucion = """
            {"codigoVenta":"%s","items":[{"type":"rental","itemId":%s,"quantity":1,"damaged":false}],
             "motivo":"No vino","devolucion":{"medio":"efectivo"}}""".formatted(venta, itemId);
        json(vendedor, post(REEMBOLSOS).header("Idempotency-Key", UUID.randomUUID().toString()), devolucion)
                .andExpect(status().isCreated());
        assertThat(estadoReserva(venta)).isEqualTo("CANCELADA");
        json(vendedor, post(REEMBOLSOS).header("Idempotency-Key", UUID.randomUUID().toString()), devolucion)
                .andExpect(status().isUnprocessableEntity());
        mostrador(consola, dia, "17:15", 30).andExpect(status().isCreated());
    }

    @Test
    void mostrador_anularLaVentaLiberaLaHora_yUnaHoraYaEmpezadaNoSeDevuelve() throws Exception {
        long consola = consolaAprobada();
        LocalDate dia = diaAbierto();
        String venta = texto(mostrador(consola, dia, "18:00", 60).andExpect(status().isCreated()), "$.code");
        como(admin, post(POS + "/" + venta + "/anulacion")).andExpect(status().isOk());
        assertThat(estadoReserva(venta)).isEqualTo("CANCELADA");

        // Una hora cuyo inicio ya pasó no se puede devolver
        String otra = texto(mostrador(consola, dia, "18:00", 60).andExpect(status().isCreated()), "$.code");
        jdbc.update("""
                UPDATE pedido_item SET reserva_inicio = now() - interval '1 hour'
                WHERE pedido_id = (SELECT id FROM pedido WHERE codigo = ?)""", otra);
        jdbc.update("""
                UPDATE reserva_consola SET inicio = now() - interval '1 hour', fin = now()
                WHERE pedido_id = (SELECT id FROM pedido WHERE codigo = ?)""", otra);
        String itemId = String.valueOf(jdbc.queryForObject("""
                SELECT i.id FROM pedido_item i JOIN pedido p ON p.id = i.pedido_id WHERE p.codigo = ?""", Long.class, otra));
        json(vendedor, post(REEMBOLSOS).header("Idempotency-Key", UUID.randomUUID().toString()), """
            {"codigoVenta":"%s","items":[{"type":"rental","itemId":%s,"quantity":1,"damaged":false}],
             "motivo":"Tarde","devolucion":{"medio":"efectivo"}}""".formatted(otra, itemId))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("rental-not-cancellable"));
        assertThat(estadoReserva(otra)).isEqualTo("RESERVADA");
    }

    @Test
    void reservaAnteriorAlCobro_laTiendaLaCancelaDirecto() throws Exception {
        long consola = consolaAprobada();
        LocalDate dia = diaAbierto();
        long r = jdbc.queryForObject("""
                INSERT INTO reserva_consola (consola_id, nombre, inicio, fin, precio, creado_por)
                VALUES (?, 'Antigua', ?::timestamptz, ?::timestamptz, 2000, ?) RETURNING id""", Long.class, consola,
                dia.atTime(15, 0).atZone(FechasTienda.ZONA).toOffsetDateTime().toString(),
                dia.atTime(15, 30).atZone(FechasTienda.ZONA).toOffsetDateTime().toString(), vendedor.id());
        como(vendedor, post(ADMIN + "/" + r + "/cancelacion")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADA")).andExpect(jsonPath("$.pagada").value(false));
        como(vendedor, post(ADMIN + "/" + r + "/cancelacion")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("rental-not-cancellable"));
        como(vendedor, post(ADMIN + "/999999/cancelacion")).andExpect(status().isNotFound());
    }

    @Test
    void horario_cualquierMinuto_bloqueos_yHuecos() throws Exception {
        long consola = consolaAprobada();
        LocalDate dia = diaAbierto();

        mostrador(consola, dia, "15:17", 60).andExpect(status().isCreated());
        // Choca cualquier minuto que pise 15:17–16:17; justo al terminar, sí
        validar(arriendo(consola, dia, "16:16", 30, null)).andExpect(jsonPath("$.errors[0].code").value("rental-slot-taken"));
        validar(arriendo(consola, dia, "14:48", 30, null)).andExpect(jsonPath("$.errors[0].code").value("rental-slot-taken"));
        mostrador(consola, dia, "14:47", 30).andExpect(status().isCreated());
        mostrador(consola, dia, "16:17", 30).andExpect(status().isCreated());
        // Termina justo al cierre de la consola (20:00)
        mostrador(consola, dia, "19:30", 30).andExpect(status().isCreated());
        // Un bloqueo de todas las consolas cuenta; el de otra consola, no
        long otra = consolaAprobada();
        long b = id(json(vendedor, post(ADMIN + "/bloqueos"), """
            {"inicio":"%sT18:00","fin":"%sT18:20","motivo":"Torneo"}""".formatted(dia, dia))
                .andExpect(status().isCreated()));
        json(vendedor, post(ADMIN + "/bloqueos"), """
            {"consolaId":%d,"inicio":"%sT17:00","fin":"%sT17:30","motivo":"Mantención"}""".formatted(otra, dia, dia))
                .andExpect(status().isCreated());
        validar(arriendo(otra, dia, "17:10", 30, null)).andExpect(jsonPath("$.errors[0].code").value("rental-slot-taken"));
        validar(arriendo(otra, dia, "18:10", 30, null)).andExpect(jsonPath("$.errors[0].code").value("rental-slot-taken"));

        String huecos = "$.consolas[?(@.consola.id == " + consola + ")].huecos";
        mvc.perform(get("/api/v1/arriendos/disponibilidad?fecha=" + dia)).andExpect(status().isOk())
                .andExpect(jsonPath(huecos + "[*].inicio").value(hasItem(startsWith(dia + "T14:00"))))
                .andExpect(jsonPath(huecos + "[*].fin").value(hasItem(startsWith(dia + "T14:47"))))
                .andExpect(jsonPath(huecos + "[*].inicio").value(hasItem(startsWith(dia + "T16:47"))))
                .andExpect(jsonPath(huecos + "[*].fin").value(hasItem(startsWith(dia + "T18:00"))))
                .andExpect(jsonPath(huecos + "[*].inicio").value(hasItem(startsWith(dia + "T18:20"))))
                .andExpect(jsonPath(huecos + "[*].fin").value(hasItem(startsWith(dia + "T19:30"))))
                .andExpect(jsonPath(huecos + "[*].fin").value(not(hasItem(startsWith(dia + "T17:00")))));

        // Bloqueos: validaciones y quitar
        json(vendedor, post(ADMIN + "/bloqueos"), """
            {"inicio":"%sT18:00","fin":"%sT17:00","motivo":"x"}""".formatted(dia, dia)).andExpect(status().isBadRequest());
        json(vendedor, post(ADMIN + "/bloqueos"), """
            {"inicio":"%sT18:00","fin":"%sT19:00","motivo":" "}""".formatted(dia, dia)).andExpect(status().isBadRequest());
        json(vendedor, post(ADMIN + "/bloqueos"),
                "{\"consolaId\":999999,\"inicio\":\"%sT10:00\",\"fin\":\"%sT11:00\",\"motivo\":\"x\"}".formatted(dia, dia))
                .andExpect(status().isNotFound());
        como(vendedor, get(ADMIN + "?fecha=" + dia)).andExpect(status().isOk())
                .andExpect(jsonPath("$.bloqueos[*].id").value(hasItem((int) b)));
        como(vendedor, delete(ADMIN + "/bloqueos/" + b)).andExpect(status().isNoContent());
        como(vendedor, delete(ADMIN + "/bloqueos/" + b)).andExpect(status().isNotFound());
        validar(arriendo(otra, dia, "18:10", 30, null)).andExpect(jsonPath("$.valid").value(true));
        como(cliente, get(ADMIN + "?fecha=" + dia)).andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/arriendos/disponibilidad?fecha=" + lunes())).andExpect(status().isOk())
                .andExpect(jsonPath("$.abierto").value(false)).andExpect(jsonPath("$.consolas").isEmpty());
        mvc.perform(get("/api/v1/arriendos/disponibilidad?fecha=mañana")).andExpect(status().isBadRequest());
    }

    @Test
    void disponibilidadDeHoy_losHuecosPartenDesdeElProximoMinuto() throws Exception {
        LocalDate hoy = LocalDate.now(FechasTienda.ZONA);
        long consola = id(json(admin, post(CONSOLAS), consola("Todo el día " + UUID.randomUUID().toString().substring(0, 6))
                .replace("14:00", "00:00").replace("20:00", "23:30")).andExpect(status().isCreated()));
        var r = mvc.perform(get("/api/v1/arriendos/disponibilidad?fecha=" + hoy)).andExpect(status().isOk());
        if (!DayOfWeek.MONDAY.equals(hoy.getDayOfWeek())) {
            // Ya abrió (00:00): el primer hueco no parte a las 00:00 sino después de ahora
            r.andExpect(jsonPath("$.consolas[?(@.consola.id == " + consola + ")].huecos[0].inicio")
                    .value(not(hasItem(startsWith(hoy + "T00:00")))));
        }
    }

    @Test
    void calendario_juntaReservasBloqueosYEventos_soloParaLaTienda() throws Exception {
        long consola = consolaAprobada();
        LocalDate dia = diaAbierto();
        long r = reservaDe(texto(mostrador(consola, dia, "14:05", 30).andExpect(status().isCreated()), "$.code"));
        long b = id(json(vendedor, post(ADMIN + "/bloqueos"),
                "{\"consolaId\":%d,\"inicio\":\"%sT18:00\",\"fin\":\"%sT18:45\",\"motivo\":\"Mantención\"}"
                        .formatted(consola, dia, dia)).andExpect(status().isCreated()));
        String inicio = dia.atTime(16, 0).atZone(FechasTienda.ZONA).toOffsetDateTime().toString();
        Long cumple = jdbc.queryForObject("""
                INSERT INTO evento (titulo, tipo, fecha_hora, fecha_hora_fin, lugar, precio, publicado, descripcion)
                VALUES ('Cumpleaños de Sofía', 'cumpleanos', ?::timestamptz, ?::timestamptz, 'Tienda', 0, false, 'x')
                RETURNING id
                """, Long.class, inicio, dia.atTime(17, 0).atZone(FechasTienda.ZONA).toOffsetDateTime().toString());
        Long torneo = jdbc.queryForObject("""
                INSERT INTO evento (titulo, tipo, fecha_hora, lugar, precio, cupos_totales, publicado, descripcion)
                VALUES ('League Challenge', 'league-challenge', ?::timestamptz, 'Tienda', 5000, 16, true, 'x')
                RETURNING id
                """, Long.class, dia.atTime(19, 0).atZone(FechasTienda.ZONA).toOffsetDateTime().toString());

        LocalDate desde = dia.minusDays(3);
        String url = ADMIN + "/calendario?desde=" + desde + "&hasta=" + dia.plusDays(3);
        como(vendedor, get(url)).andExpect(status().isOk())
                .andExpect(jsonPath("$.desde").value(desde.toString()))
                .andExpect(jsonPath("$.cerrados.length()").value(1))
                .andExpect(jsonPath("$.consolas[*].id").value(hasItem((int) consola)))
                .andExpect(jsonPath("$.consolas[0].aprobacion").exists())
                .andExpect(jsonPath("$.reservas[*].id").value(hasItem((int) r)))
                .andExpect(jsonPath("$.reservas[?(@.id == " + r + ")].nombre").value(hasItem("Diego")))
                .andExpect(jsonPath("$.bloqueos[*].id").value(hasItem((int) b)))
                .andExpect(jsonPath("$.eventos[?(@.id == " + cumple + ")].tipo").value(hasItem("cumpleanos")))
                .andExpect(jsonPath("$.eventos[?(@.id == " + cumple + ")].publicado").value(hasItem(false)))
                // Sin hora de término: ocupa la duración estimada (3 h)
                .andExpect(jsonPath("$.eventos[?(@.id == " + torneo + ")].fin")
                        .value(hasItem(startsWith(dia + "T22:00"))));
        como(admin, get(ADMIN + "/calendario?desde=" + dia + "&hasta=" + dia)).andExpect(status().isOk())
                .andExpect(jsonPath("$.eventos[*].id").value(hasItem(torneo.intValue())));

        como(vendedor, get(ADMIN + "/calendario?desde=" + dia + "&hasta=" + dia.minusDays(1)))
                .andExpect(status().isBadRequest());
        como(vendedor, get(ADMIN + "/calendario?desde=" + dia + "&hasta=" + dia.plusDays(31)))
                .andExpect(status().isBadRequest());
        como(vendedor, get(ADMIN + "/calendario?desde=" + dia + "&hasta=" + dia.plusDays(30))).andExpect(status().isOk());
        como(vendedor, get(ADMIN + "/calendario?desde=ayer&hasta=" + dia)).andExpect(status().isBadRequest());
        como(cliente, get(url)).andExpect(status().isForbidden());
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
    }

    @Test
    void cumpleanos_cierraLaTienda_sinArriendos() throws Exception {
        long consola = consolaAprobada();
        LocalDate dia = diaAbierto();
        jdbc.update("""
                INSERT INTO evento (titulo, tipo, fecha_hora, fecha_hora_fin, lugar, precio, publicado, descripcion)
                VALUES ('Cumpleaños privado', 'cumpleanos', ?::timestamptz, ?::timestamptz, 'Tienda', 0, true, ?)
                """, dia.atTime(16, 0).atZone(FechasTienda.ZONA).toOffsetDateTime().toString(),
                dia.atTime(18, 0).atZone(FechasTienda.ZONA).toOffsetDateTime().toString(),
                "Tienda cerrada");
        validar(arriendo(consola, dia, "16:30", 30, null)).andExpect(jsonPath("$.errors[0].code").value("rental-slot-taken"));
        mostrador(consola, dia, "18:00", 30).andExpect(status().isCreated());
    }
}
