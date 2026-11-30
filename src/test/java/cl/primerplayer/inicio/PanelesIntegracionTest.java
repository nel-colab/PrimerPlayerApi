package cl.primerplayer.inicio;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class PanelesIntegracionTest {

    static final String ADMIN_PANELES = "/api/v1/admin/inicio/paneles";
    static final String PUBLICO = "/api/v1/inicio/paneles";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

    UsuarioConToken admin, vendedor, cliente;
    UUID imagen;

    @BeforeEach
    void preparar() {
        jdbc.update("DELETE FROM panel_inicio");   // solo esta clase la modifica: cada prueba parte sin paneles
        admin = TokensDePrueba.crear(jdbc, encoder, Rol.ADMIN);
        vendedor = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR);
        cliente = TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE);
        imagen = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO archivo (id, bucket, clave, mime, bytes, sha256)
                VALUES (?, 'public-media', ?, 'image/png', 100, repeat('a', 64))""", imagen, "paneles/" + imagen + ".png");
    }

    ResultActions como(UsuarioConToken u, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.header(HttpHeaders.AUTHORIZATION, u.bearer()).contentType(MediaType.APPLICATION_JSON));
    }

    long crear(String body) throws Exception {
        String r = como(admin, post(ADMIN_PANELES).content(body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(r, "$.id")).longValue();
    }

    @Test
    void crearEditarYEliminarConImagenYLado() throws Exception {
        long id = crear("""
                {"titulo":"TCG Pokémon","url":"/catalogo/tcg?franquicia=Pokémon","imagenId":"%s","lado":"izquierda"}"""
                .formatted(imagen));

        mvc.perform(get(PUBLICO)).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].titulo").value("TCG Pokémon"))
                .andExpect(jsonPath("$[0].url").value("/catalogo/tcg?franquicia=Pokémon"))
                .andExpect(jsonPath("$[0].lado").value("izquierda"))
                .andExpect(jsonPath("$[0].imagenUrl").isNotEmpty())
                .andExpect(jsonPath("$[0].orden").value(10));

        como(admin, put(ADMIN_PANELES + "/" + id).content("""
                {"titulo":"Figuras","url":"/catalogo/figuras"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imagenId").doesNotExist())
                .andExpect(jsonPath("$.imagenUrl").doesNotExist())
                .andExpect(jsonPath("$.lado").value("derecha"))
                .andExpect(jsonPath("$.orden").value(10));

        como(admin, delete(ADMIN_PANELES + "/" + id)).andExpect(status().isNoContent());
        como(admin, delete(ADMIN_PANELES + "/" + id)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("item-unavailable"));
    }

    @Test
    void ordenPublico() throws Exception {
        crear("{\"titulo\":\"B\",\"url\":\"/b\",\"orden\":20}");
        crear("{\"titulo\":\"A\",\"url\":\"/a\",\"orden\":5}");
        mvc.perform(get(PUBLICO)).andExpect(jsonPath("$[0].titulo").value("A"))
                .andExpect(jsonPath("$[1].titulo").value("B"));
    }

    @Test
    void maximoDocePaneles() throws Exception {
        for (int i = 0; i < 12; i++) {
            crear("{\"titulo\":\"P" + i + "\",\"url\":\"/p\"}");
        }
        como(admin, post(ADMIN_PANELES).content("{\"titulo\":\"X\",\"url\":\"/x\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("panel-limit"));
    }

    @Test
    void validaciones() throws Exception {
        como(admin, post(ADMIN_PANELES).content("{\"titulo\":\"A\",\"url\":\"/a\",\"lado\":\"arriba\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("lado"));
        como(admin, post(ADMIN_PANELES).content("{\"titulo\":\"A\",\"url\":\"https://otro.cl\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("url"));
        como(admin, post(ADMIN_PANELES).content("{\"titulo\":\"A\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation"));
        como(admin, post(ADMIN_PANELES).content("{\"titulo\":\"A\",\"url\":\"/a\",\"imagenId\":\"" + UUID.randomUUID()
                + "\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("imagenId"));
    }

    @Test
    void laBaseRechazaLadoYUrlInvalidos() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO panel_inicio (titulo, url, imagen_lado) VALUES ('x', '/a', 'arriba')"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO panel_inicio (titulo, url) VALUES ('x', '//otro.cl')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void seguridad_rolPorEndpoint() throws Exception {
        long id = crear("{\"titulo\":\"S\",\"url\":\"/s\"}");
        String body = "{\"titulo\":\"X\",\"url\":\"/x\"}";

        mvc.perform(get(PUBLICO)).andExpect(status().isOk());

        mvc.perform(get(ADMIN_PANELES)).andExpect(status().isUnauthorized());
        mvc.perform(post(ADMIN_PANELES).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(put(ADMIN_PANELES + "/" + id).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete(ADMIN_PANELES + "/" + id)).andExpect(status().isUnauthorized());

        for (UsuarioConToken u : new UsuarioConToken[] {cliente, vendedor}) {
            como(u, get(ADMIN_PANELES)).andExpect(status().isForbidden());
            como(u, post(ADMIN_PANELES).content(body)).andExpect(status().isForbidden());
            como(u, put(ADMIN_PANELES + "/" + id).content(body)).andExpect(status().isForbidden());
            como(u, delete(ADMIN_PANELES + "/" + id)).andExpect(status().isForbidden());
        }

        como(admin, get(ADMIN_PANELES)).andExpect(status().isOk());
    }

    @Test
    void openApiIncluyeLosEndpoints() throws Exception {
        mvc.perform(get("/api/v1/openapi.json")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/inicio/paneles']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/inicio/paneles']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/inicio/paneles/{id}']").exists());
    }
}
