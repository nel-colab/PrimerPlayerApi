package cl.primerplayer.inicio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class BannersIntegracionTest {

    static final String ADMIN_BANNERS = "/api/v1/admin/banners";
    static final String PUBLICO = "/api/v1/banners";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

    UsuarioConToken admin, vendedor, cliente;
    UUID imagen;

    @BeforeEach
    void preparar() {
        jdbc.update("DELETE FROM banner");   // solo esta clase usa la tabla: cada prueba parte sin banners
        admin = TokensDePrueba.crear(jdbc, encoder, Rol.ADMIN);
        vendedor = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR);
        cliente = TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE);
        imagen = archivo("public-media");
    }

    UUID archivo(String bucket) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO archivo (id, bucket, clave, mime, bytes, sha256)
                VALUES (?, ?, ?, 'image/webp', 100, repeat('a', 64))""", id, bucket, "banners/" + id + ".webp");
        return id;
    }

    ResultActions como(UsuarioConToken u, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.header(HttpHeaders.AUTHORIZATION, u.bearer()).contentType(MediaType.APPLICATION_JSON));
    }

    static String json(String titulo, UUID imagen, String url, String inicio, String termino) {
        return """
                {"titulo":"%s","imagenId":"%s",%s"inicio":"%s","termino":"%s"}"""
                .formatted(titulo, imagen, url == null ? "" : "\"url\":\"" + url + "\",", inicio, termino);
    }

    /** Banner vigente hoy (de ayer a mañana). */
    String vigente(String titulo) {
        Instant ahora = Instant.now();
        return json(titulo, imagen, "/catalogo/tcg", ahora.minus(1, ChronoUnit.DAYS).toString(),
                ahora.plus(1, ChronoUnit.DAYS).toString());
    }

    long crear(String body) throws Exception {
        String r = como(admin, post(ADMIN_BANNERS).content(body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(r, "$.id")).longValue();
    }

    @Test
    void crearEditarYEliminar() throws Exception {
        long id = crear(vigente("Preventa"));

        como(admin, get(ADMIN_BANNERS)).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].titulo").value("Preventa"))
                .andExpect(jsonPath("$[0].url").value("/catalogo/tcg"))
                .andExpect(jsonPath("$[0].imagenId").value(imagen.toString()))
                .andExpect(jsonPath("$[0].imagenUrl").isNotEmpty())
                .andExpect(jsonPath("$[0].orden").value(10));

        como(admin, put(ADMIN_BANNERS + "/" + id).content(json("Preventa 2", imagen, null,
                "2026-12-01T00:00", "2026-12-31T23:59")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titulo").value("Preventa 2"))
                .andExpect(jsonPath("$.url").doesNotExist())
                .andExpect(jsonPath("$.inicio").value("2026-12-01T00:00:00-03:00"))
                .andExpect(jsonPath("$.orden").value(10));

        como(admin, delete(ADMIN_BANNERS + "/" + id)).andExpect(status().isNoContent());
        como(admin, delete(ADMIN_BANNERS + "/" + id)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("item-unavailable"));
        como(admin, put(ADMIN_BANNERS + "/" + id).content(vigente("X"))).andExpect(status().isNotFound());
    }

    @Test
    void elPublicoSoloVeLosVigentesEnOrden() throws Exception {
        Instant ahora = Instant.now();
        String ayer = ahora.minus(1, ChronoUnit.DAYS).toString();
        String manana = ahora.plus(1, ChronoUnit.DAYS).toString();
        crear(json("Segundo", imagen, null, ayer, manana).replace("}", ",\"orden\":20}"));
        crear(json("Primero", imagen, null, ayer, manana).replace("}", ",\"orden\":5}"));
        crear(json("Programado", imagen, null, manana, ahora.plus(2, ChronoUnit.DAYS).toString()));
        crear(json("Vencido", imagen, null, ahora.minus(2, ChronoUnit.DAYS).toString(), ayer));

        mvc.perform(get(PUBLICO)).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].titulo").value("Primero"))
                .andExpect(jsonPath("$[1].titulo").value("Segundo"));
        como(admin, get(ADMIN_BANNERS)).andExpect(jsonPath("$", hasSize(4)));
    }

    @Test
    void maximoSieteBanners() throws Exception {
        for (int i = 0; i < 7; i++) {
            crear(vigente("Banner " + i));
        }
        como(admin, post(ADMIN_BANNERS).content(vigente("Octavo")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("banner-limit"));
    }

    @Test
    void validaciones() throws Exception {
        String ini = "2026-12-01T00:00";
        String fin = "2026-12-31T00:00";
        como(admin, post(ADMIN_BANNERS).content(json(" ", imagen, null, ini, fin)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation"));
        como(admin, post(ADMIN_BANNERS).content(json("A", imagen, null, fin, ini)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("termino"));
        como(admin, post(ADMIN_BANNERS).content(json("A", imagen, "https://otro.cl", ini, fin)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("url"));
        como(admin, post(ADMIN_BANNERS).content(json("A", imagen, "//otro.cl", ini, fin)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("url"));
        como(admin, post(ADMIN_BANNERS).content(json("A", imagen, null, "mañana", fin)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("inicio"));
        // un comprobante (bucket privado) o un archivo inexistente no sirven como imagen
        como(admin, post(ADMIN_BANNERS).content(json("A", archivo("private-docs"), null, ini, fin)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("imagenId"));
        como(admin, post(ADMIN_BANNERS).content(json("A", UUID.randomUUID(), null, ini, fin)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("imagenId"));
    }

    @Test
    void laBaseRechazaVigenciaInvertidaYUrlExterna() {
        Timestamp t = Timestamp.from(Instant.now());
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO banner (titulo, imagen_archivo_id, inicio, termino) VALUES ('x', ?, ?, ?)""", imagen, t, t))
                .isInstanceOf(DataIntegrityViolationException.class);
        Timestamp despues = Timestamp.from(Instant.now().plusSeconds(60));
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO banner (titulo, imagen_archivo_id, url, inicio, termino) VALUES ('x', ?, '//otro.cl', ?, ?)""",
                imagen, t, despues))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM banner", Long.class)).isZero();
    }

    @Test
    void seguridad_rolPorEndpoint() throws Exception {
        long id = crear(vigente("Seguridad"));

        // público: sin token
        mvc.perform(get(PUBLICO)).andExpect(status().isOk());

        // mantenedor: anónimo 401
        mvc.perform(get(ADMIN_BANNERS)).andExpect(status().isUnauthorized());
        mvc.perform(post(ADMIN_BANNERS).contentType(MediaType.APPLICATION_JSON).content(vigente("X")))
                .andExpect(status().isUnauthorized());
        mvc.perform(put(ADMIN_BANNERS + "/" + id).contentType(MediaType.APPLICATION_JSON).content(vigente("X")))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete(ADMIN_BANNERS + "/" + id)).andExpect(status().isUnauthorized());

        // CLIENTE y VENDEDOR: 403
        for (UsuarioConToken u : new UsuarioConToken[] {cliente, vendedor}) {
            como(u, get(ADMIN_BANNERS)).andExpect(status().isForbidden());
            como(u, post(ADMIN_BANNERS).content(vigente("X"))).andExpect(status().isForbidden());
            como(u, put(ADMIN_BANNERS + "/" + id).content(vigente("X"))).andExpect(status().isForbidden());
            como(u, delete(ADMIN_BANNERS + "/" + id)).andExpect(status().isForbidden());
        }

        // ADMIN: permitido
        como(admin, get(ADMIN_BANNERS)).andExpect(status().isOk());
    }

    @Test
    void openApiIncluyeLosEndpoints() throws Exception {
        mvc.perform(get("/api/v1/openapi.json")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/banners']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/banners']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/banners/{id}']").exists());
    }
}
