package cl.primerplayer.eventos;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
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
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.Rol;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class ArriendosIntegracionTest {

    static final String ADMIN = "/api/v1/admin/arriendos";
    static final String CONSOLAS = ADMIN + "/consolas";
    static final String ME = "/api/v1/me/arriendos";
    static final AtomicInteger DIA = new AtomicInteger(2);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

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

    static String reserva(long consolaId, LocalDate dia, String hora, int minutos) {
        return """
            {"consolaId":%d,"inicio":"%sT%s","minutos":%d}""".formatted(consolaId, dia, hora, minutos);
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

    @Test
    void reservaDeUnaHora_tomaDosMediasHoras_yCancelarLasLibera() throws Exception {
        long consola = consolaAprobada();
        LocalDate dia = diaAbierto();

        long r = id(json(cliente, post(ME), reserva(consola, dia, "15:00", 60)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.precio").value(3500)).andExpect(jsonPath("$.minutos").value(60))
                .andExpect(jsonPath("$.estado").value("RESERVADA")));

        String disp = "/api/v1/arriendos/disponibilidad?fecha=" + dia;
        String base = "$.consolas[?(@.consola.id == " + consola + ")].tramos";
        mvc.perform(get(disp)).andExpect(status().isOk())
                .andExpect(jsonPath("$.abierto").value(true))
                .andExpect(jsonPath(base + "[0].libre").value(hasItem(true)))          // 14:00
                .andExpect(jsonPath(base + "[2].libre").value(hasItem(false)))         // 15:00
                .andExpect(jsonPath(base + "[3].libre").value(hasItem(false)))         // 15:30
                .andExpect(jsonPath(base + "[4].libre").value(hasItem(true)))          // 16:00
                .andExpect(jsonPath("$.consolas[0].tramos[0].nombre").doesNotExist());

        // Choques: la media hora del medio y una hora que la pisa
        json(otroCliente, post(ME), reserva(consola, dia, "15:30", 30)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("rental-slot-taken"));
        json(otroCliente, post(ME), reserva(consola, dia, "14:30", 60)).andExpect(status().isConflict());
        json(otroCliente, post(ME), reserva(consola, dia, "16:00", 30)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.precio").value(2000));

        como(cliente, get(ME)).andExpect(jsonPath("$[*].id").value(hasItem((int) r)));
        como(otroCliente, post(ME + "/" + r + "/cancelacion")).andExpect(status().isNotFound());
        como(cliente, post(ME + "/" + r + "/cancelacion")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADA"));
        como(cliente, post(ME + "/" + r + "/cancelacion")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("rental-not-cancellable"));
        json(otroCliente, post(ME), reserva(consola, dia, "15:30", 30)).andExpect(status().isCreated());
    }

    @Test
    void reserva_validaDiaHorarioYDuracion() throws Exception {
        long consola = consolaAprobada();
        LocalDate dia = diaAbierto();
        json(cliente, post(ME), reserva(consola, lunes(), "15:00", 30)).andExpect(status().isBadRequest());
        json(cliente, post(ME), reserva(consola, dia, "15:00", 45)).andExpect(status().isBadRequest());
        json(cliente, post(ME), reserva(consola, dia, "15:15", 30)).andExpect(status().isBadRequest());
        json(cliente, post(ME), reserva(consola, dia, "13:30", 30)).andExpect(status().isBadRequest());
        json(cliente, post(ME), reserva(consola, dia, "19:30", 60)).andExpect(status().isBadRequest());
        json(cliente, post(ME), reserva(consola, LocalDate.now(FechasTienda.ZONA).minusDays(1), "15:00", 30))
                .andExpect(status().isBadRequest());
        json(cliente, post(ME), reserva(consola, LocalDate.now(FechasTienda.ZONA).plusDays(90), "15:00", 30))
                .andExpect(status().isBadRequest());
        json(cliente, post(ME), reserva(999999, dia, "15:00", 30)).andExpect(status().isNotFound());
        mvc.perform(post(ME).contentType(MediaType.APPLICATION_JSON).content(reserva(consola, dia, "15:00", 30)))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/v1/arriendos/disponibilidad?fecha=" + lunes())).andExpect(status().isOk())
                .andExpect(jsonPath("$.abierto").value(false)).andExpect(jsonPath("$.consolas").isEmpty());
        mvc.perform(get("/api/v1/arriendos/disponibilidad?fecha=mañana")).andExpect(status().isBadRequest());

        // Pendiente: no se puede reservar desde la web
        long pendiente = id(json(vendedor, post(CONSOLAS), consola("Xbox " + UUID.randomUUID().toString().substring(0, 6))));
        json(cliente, post(ME), reserva(pendiente, dia, "15:00", 30)).andExpect(status().isNotFound());
    }

    @Test
    void personal_reservaEnMostrador_bloqueaHoras_yVeElDia() throws Exception {
        long consola = consolaAprobada();
        long otra = consolaAprobada();
        LocalDate dia = diaAbierto();

        String mostrador = """
            {"consolaId":%d,"inicio":"%sT17:00","minutos":30,"nombre":" Diego ","telefono":"+56911112222"}"""
                .formatted(consola, dia);
        long r = id(json(vendedor, post(ADMIN), mostrador).andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombre").value("Diego")));
        json(vendedor, post(ADMIN), mostrador).andExpect(status().isConflict());
        json(vendedor, post(ADMIN), mostrador.replace(" Diego ", " ")).andExpect(status().isBadRequest());

        // Bloqueo de todas las consolas de 18 a 19 (torneo)
        String bloqueo = """
            {"inicio":"%sT18:00","fin":"%sT19:00","motivo":"Torneo Pokémon"}""".formatted(dia, dia);
        long b = id(json(vendedor, post(ADMIN + "/bloqueos"), bloqueo).andExpect(status().isCreated()));
        json(cliente, post(ME), reserva(otra, dia, "18:30", 30)).andExpect(status().isConflict());
        json(vendedor, post(ADMIN + "/bloqueos"), bloqueo.replace("19:00", "17:00")).andExpect(status().isBadRequest());
        json(vendedor, post(ADMIN + "/bloqueos"), bloqueo.replace("Torneo Pokémon", " ")).andExpect(status().isBadRequest());
        json(vendedor, post(ADMIN + "/bloqueos"),
                "{\"consolaId\":999999,\"inicio\":\"%sT10:00\",\"fin\":\"%sT11:00\",\"motivo\":\"x\"}".formatted(dia, dia))
                .andExpect(status().isNotFound());
        // Bloqueo de una sola consola
        json(vendedor, post(ADMIN + "/bloqueos"),
                "{\"consolaId\":%d,\"inicio\":\"%sT14:00\",\"fin\":\"%sT15:00\",\"motivo\":\"Mantención\"}"
                        .formatted(otra, dia, dia)).andExpect(status().isCreated());
        json(cliente, post(ME), reserva(otra, dia, "14:00", 30)).andExpect(status().isConflict());
        json(cliente, post(ME), reserva(consola, dia, "14:00", 30)).andExpect(status().isCreated());

        como(vendedor, get(ADMIN + "?fecha=" + dia)).andExpect(status().isOk())
                .andExpect(jsonPath("$.reservas[*].id").value(hasItem((int) r)))
                .andExpect(jsonPath("$.bloqueos[*].id").value(hasItem((int) b)));

        como(vendedor, delete(ADMIN + "/bloqueos/" + b)).andExpect(status().isNoContent());
        como(vendedor, delete(ADMIN + "/bloqueos/" + b)).andExpect(status().isNotFound());
        json(cliente, post(ME), reserva(otra, dia, "18:30", 30)).andExpect(status().isCreated());

        como(vendedor, post(ADMIN + "/" + r + "/cancelacion")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADA"));
        como(vendedor, post(ADMIN + "/" + r + "/cancelacion")).andExpect(status().isConflict());
        como(vendedor, post(ADMIN + "/999999/cancelacion")).andExpect(status().isNotFound());
        como(cliente, get(ADMIN + "?fecha=" + dia)).andExpect(status().isForbidden());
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
        json(cliente, post(ME), reserva(consola, dia, "16:30", 30)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("rental-slot-taken"));
        json(cliente, post(ME), reserva(consola, dia, "18:00", 30)).andExpect(status().isCreated());
    }
}
