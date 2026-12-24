package cl.primerplayer.concursos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import cl.primerplayer.TestcontainersConfiguration;
import cl.primerplayer.TokensDePrueba;
import cl.primerplayer.TokensDePrueba.UsuarioConToken;
import cl.primerplayer.concursos.api.ProcesarConcursosUseCase;
import cl.primerplayer.concursos.application.port.out.FuenteAzar;
import cl.primerplayer.concursos.domain.Huellas;
import cl.primerplayer.concursos.domain.RedDrand;
import cl.primerplayer.concursos.domain.Sorteo;
import cl.primerplayer.concursos.domain.Sorteo.Boleto;
import cl.primerplayer.shared.api.Rol;

@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, ConcursosIntegracionTest.Dobles.class })
@ActiveProfiles("test")
class ConcursosIntegracionTest {

    static final String ADMIN = "/api/v1/admin/concursos";
    static final String PUBLICO = "/api/v1/concursos";
    static final String BASES = "Bases del concurso de prueba. ".repeat(10);

    /** Reloj que la prueba adelanta. */
    static class RelojMovible extends Clock {
        volatile Duration desfase = Duration.ZERO;

        void mover(Duration d) { desfase = desfase.plus(d); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId z) { return Clock.offset(Clock.system(z), desfase); }
        @Override public Instant instant() { return Instant.now().plus(desfase); }
    }

    /** Red pública simulada; la firma real se prueba en DrandTest. */
    static class AzarFalso implements FuenteAzar {
        volatile boolean caido;
        volatile long corrimiento;

        @Override public Pulso obtener(long ronda) {
            if (caido) {
                throw new AzarNoDisponibleException("caída simulada");
            }
            return new Pulso(ronda + corrimiento, Huellas.sha256("ronda " + ronda), "ab".repeat(48));
        }
    }

    @TestConfiguration
    static class Dobles {
        @Bean @Primary RelojMovible reloj() { return new RelojMovible(); }
        @Bean @Primary AzarFalso azar() { return new AzarFalso(); }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;
    @Autowired RelojMovible reloj;
    @Autowired AzarFalso azar;
    @Autowired ProcesarConcursosUseCase concursos;

    UsuarioConToken admin, vendedor, ana, beto;
    long sticker;

    @BeforeEach
    void preparar() {
        admin = TokensDePrueba.crear(jdbc, encoder, Rol.ADMIN);
        vendedor = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR);
        ana = TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE);
        beto = TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE);
        sticker = producto(null);
    }

    @AfterEach
    void normalizar() {
        reloj.desfase = Duration.ZERO;
        azar.caido = false;
        azar.corrimiento = 0;
    }

    // ---------- helpers ----------

    long producto(Integer limite) {
        return jdbc.queryForObject("""
                INSERT INTO producto (nombre, precio, categoria_id, stock, publicado, codigo_barras, limite_por_cliente)
                VALUES (?, 1500, (SELECT id FROM categoria WHERE slug = 'tcg'), 5000, true, ?, ?) RETURNING id
                """, Long.class, "Sticker " + UUID.randomUUID(), TokensDePrueba.ean13(), limite);
    }

    ResultActions como(UsuarioConToken u, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(u == null ? req : req.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenLargo(u)));
    }

    /** Dura varios días: la prueba adelanta el reloj y el token normal (15 min) vencería. */
    String tokenLargo(UsuarioConToken u) {
        String rol = jdbc.queryForObject("SELECT rol FROM usuario WHERE id = ?", String.class, u.id());
        var claims = JwtClaimsSet.builder().issuer("primer-player-api").subject(String.valueOf(u.id())).claim("rol", rol)
                .claim("email", u.email()).issuedAt(Instant.now()).expiresAt(Instant.now().plus(9, ChronoUnit.DAYS)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    static MockHttpServletRequestBuilder cuerpo(MockHttpServletRequestBuilder req, String json) {
        return req.contentType(MediaType.APPLICATION_JSON).content(json);
    }

    static String texto(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    /** Empieza en 1 minuto, cierra en 1 día y se sortea 2 horas después. */
    String json(long producto, String bases, int ganadores) {
        Instant t = reloj.instant().truncatedTo(ChronoUnit.SECONDS);
        return json(producto, bases, ganadores, t.plusSeconds(60), t.plus(1, ChronoUnit.DAYS), t.plus(26, ChronoUnit.HOURS));
    }

    static String json(long producto, String bases, int ganadores, Instant inicia, Instant cierra, Instant sorteo) {
        return """
                {"titulo":"Gran carrera","descripcion":"Corre por una consola","premio":"Consola","premioValor":350000,
                 "premioImagenUrl":"","productoId":%d,"bases":"%s","ganadores":%d,"iniciaEn":"%s","cierraEn":"%s",
                 "sorteoEn":"%s","tematica":"MAZMORRA"}""".formatted(producto, bases, ganadores, inicia, cierra, sorteo);
    }

    long crear(String json) throws Exception {
        return ((Number) JsonPath.read(texto(como(admin, cuerpo(post(ADMIN), json)).andExpect(status().isCreated())), "$.id")).longValue();
    }

    /** Publicado y ya abierto. @return id */
    long abierto(int ganadores) throws Exception {
        long id = crear(json(sticker, BASES, ganadores));
        como(admin, post(ADMIN + "/" + id + "/publicacion")).andExpect(status().isOk());
        reloj.mover(Duration.ofMinutes(2));
        return id;
    }

    String codigo(long id) {
        return jdbc.queryForObject("SELECT codigo FROM concurso WHERE id = ?", String.class, id);
    }

    String estado(long id) {
        return jdbc.queryForObject("SELECT estado FROM concurso WHERE id = ?", String.class, id);
    }

    /** Pedido web pagado en este momento. @return id del ítem */
    long compraWeb(UsuarioConToken u, int cantidad) {
        return compraWeb(u, cantidad, reloj.instant());
    }

    long compraWeb(UsuarioConToken u, int cantidad, Instant pagado) {
        Long pedido = jdbc.queryForObject("""
                INSERT INTO pedido (codigo, cliente_id, canal, estado, total, pagado_en)
                VALUES ('T-' || nextval('pedido_codigo_seq'), ?, 'web', 'PAGADO', ?, ?) RETURNING id
                """, Long.class, u.id(), 1500L * cantidad, pagado.atOffset(ZoneOffset.UTC));
        return jdbc.queryForObject("""
                INSERT INTO pedido_item (pedido_id, tipo, producto_id, nombre, cantidad, precio_unitario)
                VALUES (?, 'product', ?, 'Sticker', ?, 1500) RETURNING id
                """, Long.class, pedido, sticker, cantidad);
    }

    String ventaMostrador(int cantidad) throws Exception {
        long total = 1500L * cantidad;
        return JsonPath.read(texto(como(vendedor, cuerpo(post("/api/v1/admin/pos/ventas"), """
                {"lineas":[{"type":"product","itemId":%d,"quantity":%d}],
                 "pagos":[{"method":"efectivo","amount":%d,"details":{"cashReceived":%d}}]}"""
                .formatted(sticker, cantidad, total, total)).header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().isCreated())), "$.code");
    }

    List<Boleto> lista(String codigo) throws Exception {
        String t = texto(mvc.perform(get(PUBLICO + "/" + codigo + "/boletos")).andExpect(status().isOk()));
        return t.isEmpty() ? List.of() : Arrays.stream(t.split("\n")).map(l -> l.split(";"))
                .map(p -> new Boleto(Integer.parseInt(p[0]), p[1])).toList();
    }

    void sorteado() {
        reloj.mover(Duration.ofHours(24).plusMinutes(10));   // pasada la espera tras el cierre
        concursos.procesar();   // cierra
        reloj.mover(Duration.ofHours(3));
        concursos.procesar();   // sortea
    }

    static final String CONTACTO = """
            {"nombre":"Carla Soto","correo":"carla@correo.test","telefono":"+56 9 1111 2222","rut":"%s"}""";

    // ---------- recorrido completo ----------

    @Test
    void deLaCompraAlGanadorVerificable() throws Exception {
        long id = abierto(1);
        String codigo = codigo(id);
        compraWeb(ana, 3);
        long itemBeto = compraWeb(beto, 2);
        String venta = ventaMostrador(2);
        concursos.procesar();
        concursos.procesar();   // repetir no duplica

        como(ana, get("/api/v1/me/concursos")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].concurso.codigo").value(codigo))
                .andExpect(jsonPath("$[0].boletos.length()").value(3));
        mvc.perform(get(PUBLICO + "/" + codigo)).andExpect(status().isOk())
                .andExpect(jsonPath("$.conteo.boletos").value(7)).andExpect(jsonPath("$.conteo.web").value(5))
                .andExpect(jsonPath("$.conteo.mostrador").value(2)).andExpect(jsonPath("$.conteo.participantes").value(3))
                .andExpect(jsonPath("$.conteo.mayor").value(3)).andExpect(jsonPath("$.prueba.numeroPublico").isEmpty());

        // Devolución antes del cierre: pierde ese boleto y no se vuelve a emitir.
        jdbc.update("UPDATE pedido_item SET cantidad_reembolsada = 1 WHERE id = ?", itemBeto);
        concursos.procesar();
        concursos.procesar();
        assertThat(lista(codigo)).hasSize(6);

        // Identificar al comprador de mostrador
        como(vendedor, get(ADMIN + "/ventas/" + venta)).andExpect(jsonPath("$[0].identificado").value(false))
                .andExpect(jsonPath("$[0].boletos.length()").value(2));
        como(vendedor, cuerpo(post(ADMIN + "/ventas/" + venta + "/contacto"), CONTACTO.formatted("12.345.678-5")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].identificado").value(true));
        como(admin, cuerpo(post(ADMIN + "/ventas/" + venta + "/contacto"), CONTACTO.formatted("11.111.111-1")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("contest-contact-exists"));

        sorteado();
        assertThat(estado(id)).isEqualTo("SORTEADO");

        // Se verifica solo con lo público, como lo haría cualquier persona.
        String json = texto(mvc.perform(get(PUBLICO + "/" + codigo)));
        List<Boleto> lista = lista(codigo);
        String reglas = JsonPath.read(json, "$.prueba.reglas");
        assertThat(Huellas.sha256(reglas)).isEqualTo(JsonPath.<String>read(json, "$.prueba.huellaReglas"));
        assertThat(reglas).contains("bases=" + Huellas.sha256(BASES.strip()));
        assertThat(Sorteo.huella(lista)).isEqualTo(JsonPath.<String>read(json, "$.prueba.huellaLista"));
        assertThat(JsonPath.<Integer>read(json, "$.prueba.ronda")).isEqualTo(JsonPath.<Integer>read(json, "$.prueba.rondaFinal"));
        var lugares = Sorteo.lugares(codigo, lista, JsonPath.read(json, "$.prueba.numeroPublico"), 1);
        assertThat(lugares.getFirst().boleto().numero()).isEqualTo(JsonPath.<Integer>read(json, "$.resultado[0].boleto"));
        assertThat(lugares.getFirst().puntaje()).isEqualTo(JsonPath.<String>read(json, "$.resultado[0].puntaje"));

        String anterior = JsonPath.read(json, "$.prueba.huellaReglas");
        for (String linea : texto(mvc.perform(get(PUBLICO + "/" + codigo + "/registro"))).split("\n")) {
            String[] p = linea.split(";");
            anterior = Huellas.sha256(String.join("|", anterior, codigo, p[0], p[1], p[2], p[3], p[4]));
            assertThat(p[5]).isEqualTo(anterior);
        }
        assertThat(JsonPath.<String>read(json, "$.conteo.cabeza")).isEqualTo(anterior);

        como(admin, get(ADMIN + "/" + id + "/resultado")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3)).andExpect(jsonPath("$[0].ganador").value(true))
                .andExpect(jsonPath("$[?(@.codigoVenta == '" + venta + "')].contacto.rut").value("12345678-5"))
                .andExpect(jsonPath("$[?(@.contacto.correo == '" + ana.email() + "')]").isNotEmpty());

        // Llegaron los comprobantes y el aviso al ganador
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM correo_enviado WHERE referencia LIKE ?", Integer.class, codigo + "-%")).isEqualTo(4));
    }

    @Test
    void soloCuentanLasComprasPagadasDentroDelPlazoYNoLasDelPersonal() throws Exception {
        long id = abierto(1);
        Instant inicia = jdbc.queryForObject("SELECT inicia_en FROM concurso WHERE id = ?", java.time.OffsetDateTime.class, id).toInstant();
        Instant cierra = jdbc.queryForObject("SELECT cierra_en FROM concurso WHERE id = ?", java.time.OffsetDateTime.class, id).toInstant();
        compraWeb(ana, 1, inicia.minusMillis(1));
        compraWeb(ana, 1, inicia);
        compraWeb(ana, 1, cierra.minusMillis(1));
        compraWeb(ana, 1, cierra);
        compraWeb(vendedor, 9);
        long anulada = compraWeb(beto, 4);
        jdbc.update("UPDATE pedido SET estado = 'ANULADO' WHERE id = (SELECT pedido_id FROM pedido_item WHERE id = ?)", anulada);
        concursos.procesar();
        assertThat(lista(codigo(id))).hasSize(2);
        como(beto, get("/api/v1/me/concursos")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void despuesDelCierreUnaDevolucionNoCambiaNada() throws Exception {
        long id = abierto(1);
        long item = compraWeb(ana, 2);
        compraWeb(beto, 1);
        reloj.mover(Duration.ofHours(24).minusMinutes(1));   // dentro de la espera de 5 minutos: todavía no cierra
        concursos.procesar();
        assertThat(estado(id)).isEqualTo("PUBLICADO");
        reloj.mover(Duration.ofMinutes(10));
        concursos.procesar();
        assertThat(estado(id)).isEqualTo("CERRADO");
        List<Boleto> lista = lista(codigo(id));

        jdbc.update("UPDATE pedido_item SET cantidad_reembolsada = 2 WHERE id = ?", item);
        compraWeb(beto, 50, reloj.instant().minus(2, ChronoUnit.HOURS));
        concursos.procesar();
        assertThat(lista(codigo(id))).isEqualTo(lista).hasSize(3);
    }

    @Test
    void siDrandNoRespondeEsperaYUsaLaMismaRonda() throws Exception {
        long id = abierto(1);
        compraWeb(ana, 1);
        azar.caido = true;
        sorteado();
        assertThat(estado(id)).isEqualTo("CERRADO");
        azar.caido = false;
        azar.corrimiento = 1;   // otra ronda: se rechaza
        concursos.procesar();
        assertThat(estado(id)).isEqualTo("CERRADO");
        azar.corrimiento = 0;
        concursos.procesar();
        assertThat(jdbc.queryForObject("SELECT numero_publico = ? AND ronda = ronda_final FROM concurso WHERE id = ?",
                Boolean.class, Huellas.sha256("ronda " + jdbc.queryForObject("SELECT ronda FROM concurso WHERE id = ?",
                        Long.class, id)), id)).isTrue();
        concursos.procesar();   // no se sortea dos veces
        assertThat(jdbc.queryForObject("SELECT count(*) FROM concurso_resultado WHERE concurso_id = ?", Integer.class, id)).isEqualTo(1);
    }

    /** Servidor apagado a la hora del sorteo: la ronda anunciada ya es conocida, así que se usa una futura. */
    @Test
    void siElCierreLlegaTardeUsaUnaRondaTodaviaDesconocida() throws Exception {
        long id = abierto(1);
        compraWeb(ana, 1);
        reloj.mover(Duration.ofHours(30));
        concursos.procesar();
        assertThat(estado(id)).isEqualTo("CERRADO");
        long ronda = jdbc.queryForObject("SELECT ronda_final FROM concurso WHERE id = ?", Long.class, id);
        assertThat(RedDrand.momento(ronda)).isAfter(reloj.instant().plus(29, ChronoUnit.MINUTES));
        reloj.mover(Duration.ofMinutes(31));
        concursos.procesar();
        assertThat(estado(id)).isEqualTo("SORTEADO");
    }

    @Test
    void unConcursoSinBoletosQuedaDesierto() throws Exception {
        long id = abierto(1);
        sorteado();
        assertThat(estado(id)).isEqualTo("SORTEADO");
        assertThat(lista(codigo(id))).isEmpty();
        como(admin, get(ADMIN + "/" + id + "/resultado")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void ganadorDeMostradorSinIdentificarSeReclamaConLaVenta() throws Exception {
        long id = abierto(1);
        String venta = ventaMostrador(1);
        sorteado();
        como(admin, get(ADMIN + "/" + id + "/resultado")).andExpect(jsonPath("$[0].codigoVenta").value(venta))
                .andExpect(jsonPath("$[0].contacto").isEmpty());
        como(vendedor, cuerpo(post(ADMIN + "/ventas/" + venta + "/contacto"), CONTACTO.formatted("11.111.111-1")))
                .andExpect(status().isNotFound());   // cerrado: ya nadie se identifica
    }

    // ---------- manipulación ----------

    void rechazado(String sql, Object... args) {
        assertThatThrownBy(() -> jdbc.update(sql, args)).as(sql).hasMessageContaining("concurso");
    }

    @Test
    void laBaseRechazaCualquierManipulacion() throws Exception {
        long id = abierto(1);
        compraWeb(ana, 2);
        compraWeb(beto, 1);
        concursos.procesar();

        // reglas
        for (String cambio : List.of("premio = 'Otro'", "ganadores = 5", "bases = 'x'", "ronda = ronda + 1",
                "sorteo_en = sorteo_en + interval '1 day'", "cierra_en = cierra_en - interval '1 hour'",
                "producto_id = producto_id + 1", "tematica = 'KARTS'", "huella_reglas = repeat('0', 64)", "estado = 'BORRADOR'",
                "estado = 'CANCELADO'")) {
            rechazado("UPDATE concurso SET " + cambio + " WHERE id = ?", id);
        }
        rechazado("DELETE FROM concurso WHERE id = ?", id);

        // boletos
        rechazado("UPDATE concurso_movimiento SET participante_id = (SELECT max(participante_id) FROM concurso_movimiento) WHERE concurso_id = ?", id);
        rechazado("DELETE FROM concurso_movimiento WHERE concurso_id = ?", id);
        rechazado("TRUNCATE concurso_movimiento");
        rechazado("UPDATE concurso_participante SET cliente_id = ? WHERE concurso_id = ?", admin.id(), id);
        rechazado("""
                INSERT INTO concurso_movimiento (concurso_id, secuencia, tipo, boleto, participante_id, pedido_item_id, unidad,
                  momento_ms, huella_anterior, huella)
                SELECT concurso_id, 4, 'EMISION', 4, participante_id, pedido_item_id, 9, 0, huella, repeat('a', 64)
                FROM concurso_movimiento WHERE concurso_id = ? AND secuencia = 3""", id);
        // resultado antes de tiempo
        rechazado("INSERT INTO concurso_resultado SELECT concurso_id, 1, 'GANADOR', boleto, participante_id, repeat('0', 64) "
                + "FROM concurso_movimiento WHERE concurso_id = ? AND secuencia = 1", id);
        // cierre con una lista inventada, o antes de la hora
        String cierre = "UPDATE concurso SET estado = 'CERRADO', cerrado_en = %s, ronda_final = %s, total_boletos = 3, "
                + "huella_lista = %s WHERE id = ?";
        rechazado(cierre.formatted("sorteo_en - interval '1 hour'", "ronda", "repeat('0', 64)"), id);
        String real = "'" + Sorteo.huella(lista(codigo(id))) + "'";
        rechazado(cierre.formatted("cierra_en - interval '1 hour'", "ronda", real), id);
        rechazado(cierre.formatted("sorteo_en - interval '1 hour'", "ronda + 7", real), id);

        sorteado();
        rechazado("UPDATE concurso_resultado SET boleto = 99 WHERE concurso_id = ?", id);
        rechazado("DELETE FROM concurso_resultado WHERE concurso_id = ?", id);
        rechazado("UPDATE concurso SET numero_publico = repeat('0', 64) WHERE id = ?", id);
        rechazado("UPDATE concurso SET estado = 'CERRADO', sorteado_en = NULL WHERE id = ?", id);
    }

    @Test
    void publicarConUnaHuellaFalsaSeRechaza() throws Exception {
        long id = crear(json(sticker, BASES, 1));
        rechazado("UPDATE concurso SET estado = 'PUBLICADO', publicado_en = now(), publicado_por = ?, ronda = 1, reglas = 'x', "
                + "huella_reglas = repeat('0', 64) WHERE id = ?", admin.id(), id);
        rechazado("UPDATE concurso SET estado = 'CANCELADO' WHERE id = ?", id);
    }

    /** No hay forma de sortear, cerrar ni agregar boletos por la API, ni siquiera siendo ADMIN. */
    @Test
    void niElAdminPuedeSortearNiTocarUnConcursoPublicado() throws Exception {
        long id = abierto(1);
        compraWeb(ana, 1);
        concursos.procesar();
        for (String accion : List.of("sorteo", "cierre", "boletos", "ganador", "repeticion")) {
            como(admin, cuerpo(post(ADMIN + "/" + id + "/" + accion), "{}")).andExpect(status().isNotFound());
        }
        como(admin, cuerpo(put(ADMIN + "/" + id), json(sticker, BASES, 2))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("contest-not-editable"));
        como(admin, delete(ADMIN + "/" + id)).andExpect(status().isConflict());
        como(admin, post(ADMIN + "/" + id + "/publicacion")).andExpect(status().isConflict());
        como(admin, post(ADMIN + "/" + id + "/cancelacion")).andExpect(status().isConflict());
    }

    @Test
    void dosProcesosALaVezNoDuplicanBoletos() throws Exception {
        long id = abierto(1);
        for (int i = 0; i < 10; i++) {
            compraWeb(i % 2 == 0 ? ana : beto, 20);
        }
        var salida = new CountDownLatch(1);
        try (var hilos = Executors.newFixedThreadPool(6)) {
            var tareas = Stream.generate(() -> hilos.submit(() -> { salida.await(); concursos.procesar(); return null; })).limit(6).toList();
            salida.countDown();
            for (var t : tareas) {
                t.get();
            }
        }
        assertThat(lista(codigo(id))).hasSize(200).extracting(Boleto::numero).doesNotHaveDuplicates();
    }

    @Test
    void soportaDiezMilBoletos() throws Exception {
        long id = abierto(3);
        for (int i = 0; i < 20; i++) {
            compraWeb(TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE), 500);
        }
        long t0 = System.nanoTime();
        concursos.procesar();
        long t1 = System.nanoTime();
        concursos.procesar();
        long t2 = System.nanoTime();
        sorteado();
        long t3 = System.nanoTime();
        System.out.printf("10.000 boletos: emitir %d ms, pasada sin cambios %d ms, cerrar y sortear %d ms%n",
                (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000, (t3 - t2) / 1_000_000);
        assertThat(estado(id)).isEqualTo("SORTEADO");
        assertThat(jdbc.queryForObject("SELECT total_boletos FROM concurso WHERE id = ?", Integer.class, id)).isEqualTo(10_000);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM concurso_resultado WHERE concurso_id = ?", Integer.class, id)).isEqualTo(13);
    }

    // ---------- administración ----------

    @Test
    void borradorSeEditaSeEliminaYNoEsPublico() throws Exception {
        long id = crear(json(sticker, "pendiente", 1));
        como(admin, cuerpo(put(ADMIN + "/" + id), json(sticker, BASES, 4))).andExpect(status().isOk())
                .andExpect(jsonPath("$.ganadores").value(4)).andExpect(jsonPath("$.tematica").value("MAZMORRA")).andExpect(jsonPath("$.prueba").isEmpty());
        mvc.perform(get(PUBLICO + "/" + codigo(id))).andExpect(status().isNotFound());
        assertThat(texto(mvc.perform(get(PUBLICO)))).doesNotContain(codigo(id));
        como(admin, get(ADMIN)).andExpect(status().isOk());
        como(admin, delete(ADMIN + "/" + id)).andExpect(status().isNoContent());
        como(admin, get(ADMIN + "/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void sinBoletosSePuedeCancelar() throws Exception {
        long id = abierto(1);
        como(admin, post(ADMIN + "/" + id + "/cancelacion")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADO"));
        mvc.perform(get(PUBLICO + "/" + codigo(id))).andExpect(status().isNotFound());
        como(admin, post(ADMIN + "/" + id + "/cancelacion")).andExpect(status().isConflict());
    }

    void invalido(ResultActions r, String campo) throws Exception {
        r.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value(campo));
    }

    @Test
    void validaLoQueSePublica() throws Exception {
        Instant t = reloj.instant();
        invalido(como(admin, cuerpo(post(ADMIN), json(sticker, BASES, 1, t.plusSeconds(9), t, t.plusSeconds(9999)))), "cierraEn");
        invalido(como(admin, cuerpo(post(ADMIN), json(sticker, BASES, 1, t, t.plusSeconds(60), t.plusSeconds(120)))), "sorteoEn");
        invalido(como(admin, cuerpo(post(ADMIN), json(-1, BASES, 1))), "productoId");

        como(admin, cuerpo(post(ADMIN), json(sticker, BASES, 1).replace("MAZMORRA", "RULETA"))).andExpect(status().isBadRequest());

        long corto = crear(json(sticker, "muy cortas", 1));
        invalido(como(admin, post(ADMIN + "/" + corto + "/publicacion")), "bases");
        long blancos = crear(json(sticker, BASES + " RUT ______", 1));
        invalido(como(admin, post(ADMIN + "/" + blancos + "/publicacion")), "bases");
        long limitado = crear(json(producto(2), BASES, 1));
        invalido(como(admin, post(ADMIN + "/" + limitado + "/publicacion")), "productoId");
        long tarde = crear(json(sticker, BASES, 1));
        long primero = crear(json(sticker, BASES, 1));
        long segundo = crear(json(sticker, BASES, 1));
        como(admin, post(ADMIN + "/" + primero + "/publicacion")).andExpect(status().isOk());
        como(admin, post(ADMIN + "/" + segundo + "/publicacion")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("contest-product-busy"));
        reloj.mover(Duration.ofHours(1));
        invalido(como(admin, post(ADMIN + "/" + tarde + "/publicacion")), "iniciaEn");
    }

    @Test
    void validaElContactoDelMostrador() throws Exception {
        abierto(1);
        String venta = ventaMostrador(1);
        String url = ADMIN + "/ventas/" + venta + "/contacto";
        invalido(como(vendedor, cuerpo(post(url), CONTACTO.formatted("12.345.678-9"))), "rut");
        invalido(como(vendedor, cuerpo(post(url), CONTACTO.formatted("abc"))), "rut");
        como(vendedor, get(ADMIN + "/ventas/NO-EXISTE")).andExpect(status().isNotFound());
        como(vendedor, cuerpo(post(url), CONTACTO.formatted("10.000.013-K"))).andExpect(status().isOk());
    }

    // ---------- roles ----------

    @Test
    void matrizDeRoles() throws Exception {
        long id = abierto(1);
        UsuarioConToken disenador = TokensDePrueba.crear(jdbc, encoder, Rol.DISENADOR);
        for (var u : Arrays.asList(null, ana, vendedor, disenador)) {
            int esperado = u == null ? 401 : 403;
            como(u, get(ADMIN)).andExpect(status().is(esperado));
            como(u, get(ADMIN + "/" + id)).andExpect(status().is(esperado));
            como(u, get(ADMIN + "/" + id + "/resultado")).andExpect(status().is(esperado));
            como(u, cuerpo(post(ADMIN), json(sticker, BASES, 1))).andExpect(status().is(esperado));
            como(u, cuerpo(put(ADMIN + "/" + id), json(sticker, BASES, 1))).andExpect(status().is(esperado));
            como(u, delete(ADMIN + "/" + id)).andExpect(status().is(esperado));
            como(u, post(ADMIN + "/" + id + "/publicacion")).andExpect(status().is(esperado));
            como(u, post(ADMIN + "/" + id + "/cancelacion")).andExpect(status().is(esperado));
        }
        for (var u : Arrays.asList(null, ana, disenador)) {
            int esperado = u == null ? 401 : 403;
            como(u, get(ADMIN + "/ventas/X")).andExpect(status().is(esperado));
            como(u, cuerpo(post(ADMIN + "/ventas/X/contacto"), CONTACTO.formatted("11.111.111-1"))).andExpect(status().is(esperado));
        }
        mvc.perform(get("/api/v1/me/concursos")).andExpect(status().isUnauthorized());
        mvc.perform(get(PUBLICO)).andExpect(status().isOk());
    }
}
