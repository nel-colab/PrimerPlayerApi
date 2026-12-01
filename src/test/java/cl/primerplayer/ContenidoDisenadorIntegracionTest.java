package cl.primerplayer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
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

import cl.primerplayer.TokensDePrueba.UsuarioConToken;
import cl.primerplayer.shared.api.Rol;

/**
 * Rol DISENADOR: crea y cambia banners, paneles del inicio y eventos, pero nada se publica hasta que un ADMIN lo
 * aprueba. Un usuario puede tener varios roles.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class ContenidoDisenadorIntegracionTest {

    static final Duration ESPERA = Duration.ofSeconds(10);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

    UsuarioConToken admin, disenador, vendedor, vendedorDisenador;
    UUID imagen;

    @BeforeEach
    void preparar() {
        jdbc.update("DELETE FROM banner");
        admin = TokensDePrueba.crear(jdbc, encoder, Rol.ADMIN);
        disenador = TokensDePrueba.crear(jdbc, encoder, Rol.DISENADOR);
        vendedor = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR);
        vendedorDisenador = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR, Rol.DISENADOR);
        imagen = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO archivo (id, bucket, clave, mime, bytes, sha256)
                VALUES (?, 'public-media', ?, 'image/webp', 100, repeat('a', 64))""", imagen, "inicio/" + imagen + ".webp");
    }

    ResultActions como(UsuarioConToken u, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.header(HttpHeaders.AUTHORIZATION, u.bearer()).contentType(MediaType.APPLICATION_JSON));
    }

    static long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    String banner(String titulo) {
        Instant ahora = Instant.now();
        return """
                {"titulo":"%s","imagenId":"%s","url":"/eventos","inicio":"%s","termino":"%s"}"""
                .formatted(titulo, imagen, ahora.minus(1, ChronoUnit.DAYS), ahora.plus(1, ChronoUnit.DAYS));
    }

    static String panel(String titulo, String url) {
        return """
                {"titulo":"%s","url":"%s","lado":"izquierda"}""".formatted(titulo, url);
    }

    static String evento(String titulo, LocalDate dia, int precio, boolean publicado) {
        return """
            {"titulo":"%s","tipo":"torneo-tcg","fecha":"%s","lugar":"Tienda","cuposTotales":16,"precio":%d,
             "descripcion":"Torneo de prueba","consideraciones":[],"publicado":%s}
            """.formatted(titulo, DiasDePrueba.a(dia, 15), precio, publicado);
    }

    void avisado(String plantilla, String referenciaPrefijo) {
        await().atMost(ESPERA).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM correo_enviado WHERE plantilla = ? AND referencia LIKE ?", Integer.class,
                plantilla, referenciaPrefijo + "%") > 0);
    }

    // ---------- banners ----------

    @Test
    void banner_delDisenador_esperaAprobacion_yLosCambiosTambien() throws Exception {
        long b = id(como(disenador, post("/api/v1/admin/banners").content(banner("Preventa")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.revision.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.revision.porRevisar").value(true)));
        mvc.perform(get("/api/v1/banners")).andExpect(jsonPath("$[*].id", not(hasItem((int) b))));
        avisado("banner-en-revision", "banner-" + b + "-");

        // Solo el ADMIN aprueba; luego aparece en la web
        como(disenador, post("/api/v1/admin/banners/" + b + "/aprobacion")).andExpect(status().isForbidden());
        como(admin, post("/api/v1/admin/banners/" + b + "/aprobacion")).andExpect(status().isOk())
                .andExpect(jsonPath("$.revision.estado").value("APROBADO"));
        mvc.perform(get("/api/v1/banners")).andExpect(jsonPath("$[*].id", hasItem((int) b)))
                .andExpect(jsonPath("$[0].revision").value(nullValue()));
        como(admin, post("/api/v1/admin/banners/" + b + "/aprobacion")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("nothing-to-review"));

        // Un cambio del diseñador queda como propuesta: la web sigue con lo aprobado
        como(disenador, put("/api/v1/admin/banners/" + b).content(banner("Preventa Navidad")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titulo").value("Preventa"))
                .andExpect(jsonPath("$.propuesta.titulo").value("Preventa Navidad"))
                .andExpect(jsonPath("$.revision.cambiosPropuestos").value(true));
        como(disenador, delete("/api/v1/admin/banners/" + b)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("approval-required"));

        // Rechazo con motivo: se descarta la propuesta
        como(admin, post("/api/v1/admin/banners/" + b + "/rechazo").content("{\"motivo\":\" \"}"))
                .andExpect(status().isBadRequest());
        como(admin, post("/api/v1/admin/banners/" + b + "/rechazo").content("{\"motivo\":\"Texto borroso\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.propuesta").value(nullValue()))
                .andExpect(jsonPath("$.revision.estado").value("APROBADO"))
                .andExpect(jsonPath("$.revision.motivoRechazo").value("Texto borroso"));

        // Nueva propuesta aprobada: se aplica
        como(disenador, put("/api/v1/admin/banners/" + b).content(banner("Preventa 2"))).andExpect(status().isOk());
        como(admin, post("/api/v1/admin/banners/" + b + "/aprobacion")).andExpect(status().isOk())
                .andExpect(jsonPath("$.titulo").value("Preventa 2"))
                .andExpect(jsonPath("$.propuesta").value(nullValue()));

        // El ADMIN edita y elimina directo
        como(admin, put("/api/v1/admin/banners/" + b).content(banner("Preventa 3")))
                .andExpect(jsonPath("$.titulo").value("Preventa 3"));
        como(admin, delete("/api/v1/admin/banners/" + b)).andExpect(status().isNoContent());
    }

    @Test
    void banner_rechazado_alEditarloVuelveAPendiente_yElDisenadorLoPuedeQuitar() throws Exception {
        long b = id(como(disenador, post("/api/v1/admin/banners").content(banner("Feria"))));
        como(admin, post("/api/v1/admin/banners/" + b + "/rechazo").content("{\"motivo\":\"Sin enlace\"}"))
                .andExpect(jsonPath("$.revision.estado").value("RECHAZADO"));
        como(disenador, put("/api/v1/admin/banners/" + b).content(banner("Feria corregida")))
                .andExpect(jsonPath("$.titulo").value("Feria corregida"))
                .andExpect(jsonPath("$.revision.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.revision.motivoRechazo").value(nullValue()));
        como(disenador, delete("/api/v1/admin/banners/" + b)).andExpect(status().isNoContent());
        como(disenador, delete("/api/v1/admin/banners/" + b)).andExpect(status().isNotFound());
        como(admin, post("/api/v1/admin/banners/999999/aprobacion")).andExpect(status().isNotFound());
    }

    // ---------- paneles ----------

    @Test
    void panel_delDisenador_noSeMuestraHastaAprobarlo() throws Exception {
        long p = id(como(disenador, post("/api/v1/admin/inicio/paneles").content(panel("Dragon Ball", "/catalogo/figuras")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.revision.estado").value("PENDIENTE")));
        mvc.perform(get("/api/v1/inicio/paneles")).andExpect(jsonPath("$[*].id", not(hasItem((int) p))));
        como(disenador, get("/api/v1/admin/inicio/paneles")).andExpect(jsonPath("$[*].id", hasItem((int) p)));
        avisado("panel-en-revision", "panel-" + p + "-");

        como(admin, post("/api/v1/admin/inicio/paneles/" + p + "/aprobacion")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/inicio/paneles")).andExpect(jsonPath("$[*].id", hasItem((int) p)));

        como(disenador, put("/api/v1/admin/inicio/paneles/" + p).content(panel("Dragon Ball Z", "/catalogo/figuras")))
                .andExpect(jsonPath("$.titulo").value("Dragon Ball"))
                .andExpect(jsonPath("$.propuesta.titulo").value("Dragon Ball Z"));
        como(disenador, delete("/api/v1/admin/inicio/paneles/" + p)).andExpect(status().isConflict());
        como(admin, post("/api/v1/admin/inicio/paneles/" + p + "/aprobacion"))
                .andExpect(jsonPath("$.titulo").value("Dragon Ball Z"));
        como(admin, post("/api/v1/admin/inicio/paneles/" + p + "/rechazo").content("{\"motivo\":\"x\"}"))
                .andExpect(status().isConflict());

        long q = id(como(disenador, post("/api/v1/admin/inicio/paneles").content(panel("Retro", "/catalogo/consolas"))));
        como(admin, post("/api/v1/admin/inicio/paneles/" + q + "/rechazo").content("{\"motivo\":\"Repetido\"}"))
                .andExpect(jsonPath("$.revision.estado").value("RECHAZADO"));
        como(disenador, put("/api/v1/admin/inicio/paneles/" + q).content(panel("Retro gamer", "/catalogo/consolas")))
                .andExpect(jsonPath("$.revision.estado").value("PENDIENTE"));
        como(disenador, delete("/api/v1/admin/inicio/paneles/" + q)).andExpect(status().isNoContent());
        como(admin, delete("/api/v1/admin/inicio/paneles/" + p)).andExpect(status().isNoContent());
    }

    // ---------- eventos ----------

    @Test
    void evento_delDisenador_seGuardaSinPublicar_yAprobarloLoPublica() throws Exception {
        LocalDate dia = DiasDePrueba.siguiente();
        long e = id(como(disenador, post("/api/v1/admin/eventos").content(evento("Torneo diseño", dia, 5000, true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.publicado").value(false))
                .andExpect(jsonPath("$.revision.estado").value("PENDIENTE")));
        mvc.perform(get("/api/v1/eventos/" + e)).andExpect(status().isNotFound());
        avisado("evento-en-revision", "evento-" + e + "-");

        // Ni la tienda lo publica sin aprobarlo; el diseñador no publica ni ve inscritos
        como(vendedor, patch("/api/v1/admin/eventos/" + e + "/publicacion").content("{\"publicado\":true}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("approval-required"));
        como(disenador, patch("/api/v1/admin/eventos/" + e + "/publicacion").content("{\"publicado\":true}"))
                .andExpect(status().isForbidden());
        como(disenador, get("/api/v1/admin/eventos/" + e + "/inscritos")).andExpect(status().isForbidden());

        // Editarlo mientras está pendiente lo mantiene pendiente y sin publicar
        String etag = como(admin, get("/api/v1/admin/eventos/" + e)).andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        como(admin, put("/api/v1/admin/eventos/" + e).header(HttpHeaders.IF_MATCH, etag)
                .content(evento("Torneo diseño", dia, 6000, true)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.publicado").value(false))
                .andExpect(jsonPath("$.revision.estado").value("PENDIENTE"));

        como(admin, post("/api/v1/admin/eventos/" + e + "/aprobacion")).andExpect(status().isOk())
                .andExpect(jsonPath("$.publicado").value(true))
                .andExpect(jsonPath("$.revision.estado").value("APROBADO"))
                .andExpect(header().exists(HttpHeaders.ETAG));
        mvc.perform(get("/api/v1/eventos/" + e)).andExpect(status().isOk()).andExpect(jsonPath("$.precio").value(6000));

        // Cambio propuesto: la web sigue con el precio aprobado hasta que el ADMIN lo apruebe
        etag = como(disenador, get("/api/v1/admin/eventos/" + e)).andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        como(disenador, put("/api/v1/admin/eventos/" + e).header(HttpHeaders.IF_MATCH, etag)
                .content(evento("Torneo diseño", dia, 7000, true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.precio").value(6000))
                .andExpect(jsonPath("$.propuesta.precio").value(7000))
                .andExpect(jsonPath("$.revision.cambiosPropuestos").value(true));
        mvc.perform(get("/api/v1/eventos/" + e)).andExpect(jsonPath("$.precio").value(6000));
        como(disenador, delete("/api/v1/admin/eventos/" + e)).andExpect(status().isConflict());
        como(admin, post("/api/v1/admin/eventos/" + e + "/aprobacion"))
                .andExpect(jsonPath("$.precio").value(7000)).andExpect(jsonPath("$.propuesta").value(nullValue()));

        // Otra propuesta rechazada
        etag = como(disenador, get("/api/v1/admin/eventos/" + e)).andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        como(disenador, put("/api/v1/admin/eventos/" + e).header(HttpHeaders.IF_MATCH, etag)
                .content(evento("Torneo diseño", dia, 1, true))).andExpect(status().isOk());
        como(admin, post("/api/v1/admin/eventos/" + e + "/rechazo").content("{\"motivo\":\"Precio muy bajo\"}"))
                .andExpect(jsonPath("$.precio").value(7000))
                .andExpect(jsonPath("$.revision.motivoRechazo").value("Precio muy bajo"));
        como(admin, get("/api/v1/admin/eventos")).andExpect(status().isOk());
    }

    @Test
    void evento_vendedorYDisenadorPublicaDirecto_yElDisenadorQuitaSusPendientes() throws Exception {
        LocalDate dia = DiasDePrueba.siguiente();
        como(vendedorDisenador, post("/api/v1/admin/eventos").content(evento("Torneo directo", dia, 5000, true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.publicado").value(true))
                .andExpect(jsonPath("$.revision.estado").value("APROBADO"));

        long e = id(como(disenador, post("/api/v1/admin/eventos").content(evento("Torneo borrador", dia, 5000, false))));
        como(admin, post("/api/v1/admin/eventos/" + e + "/rechazo").content("{\"motivo\":\"Duplicado\"}"))
                .andExpect(jsonPath("$.revision.estado").value("RECHAZADO"));
        como(disenador, delete("/api/v1/admin/eventos/" + e)).andExpect(status().isNoContent());
        como(admin, post("/api/v1/admin/eventos/" + e + "/aprobacion")).andExpect(status().isNotFound());
    }

    // ---------- permisos y roles ----------

    @Test
    void disenador_soloAccedeASuContenido_yVariosRolesSeSuman() throws Exception {
        como(disenador, get("/api/v1/admin/stock")).andExpect(status().isForbidden());
        como(disenador, get("/api/v1/admin/productos")).andExpect(status().isForbidden());
        como(disenador, get("/api/v1/admin/pedidos")).andExpect(status().isForbidden());
        como(disenador, get("/api/v1/admin/usuarios")).andExpect(status().isForbidden());
        como(disenador, get("/api/v1/admin/banners")).andExpect(status().isOk());
        como(vendedor, get("/api/v1/admin/banners")).andExpect(status().isForbidden());

        como(vendedorDisenador, get("/api/v1/admin/banners")).andExpect(status().isOk());
        como(vendedorDisenador, get("/api/v1/admin/productos")).andExpect(status().isOk());
    }

    @Test
    void asignarVariosRoles_yFiltrarPorRol() throws Exception {
        UsuarioConToken cliente = TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE);
        como(admin, put("/api/v1/admin/usuarios/" + cliente.id() + "/roles").content("{\"roles\":[\"vendedor\",\"disenador\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rol").value("vendedor"))
                .andExpect(jsonPath("$.roles[0]").value("vendedor"))
                .andExpect(jsonPath("$.roles[1]").value("disenador"));
        assertThat(jdbc.queryForObject("SELECT array_to_string(roles, ',') FROM usuario WHERE id = ?", String.class,
                cliente.id())).isEqualTo("DISENADOR,VENDEDOR");
        como(admin, get("/api/v1/admin/usuarios").param("rol", "disenador").param("size", "100"))
                .andExpect(jsonPath("$.content[*].id", hasItem((int) cliente.id())));

        como(admin, put("/api/v1/admin/usuarios/" + cliente.id() + "/roles").content("{\"roles\":[]}"))
                .andExpect(jsonPath("$.rol").value("usuario")).andExpect(jsonPath("$.roles[0]").value("usuario"));
        como(admin, put("/api/v1/admin/usuarios/" + cliente.id() + "/roles").content("{\"roles\":[\"jefe\"]}"))
                .andExpect(status().isBadRequest());
        como(admin, put("/api/v1/admin/usuarios/" + admin.id() + "/roles").content("{\"roles\":[\"disenador\"]}"))
                .andExpect(status().isConflict());
    }

    @Test
    void scriptQueSoloCambiaElRol_mantieneLosRolesAlDia() {
        UsuarioConToken u = TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE);
        jdbc.update("UPDATE usuario SET rol = 'DISENADOR' WHERE id = ?", u.id());
        assertThat(jdbc.queryForObject("SELECT array_to_string(roles, ',') FROM usuario WHERE id = ?", String.class,
                u.id())).isEqualTo("DISENADOR");
    }
}
