package cl.primerplayer.catalogo;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import cl.primerplayer.TestcontainersConfiguration;
import cl.primerplayer.TokensDePrueba;
import cl.primerplayer.shared.api.Rol;

/** {@code GET /api/v1/catalogo/menu}: categorías y subdivisiones con productos publicados y con stock. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class MenuCatalogoIntegracionTest {

    static final String MENU = "/api/v1/catalogo/menu";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

    /** La base es compartida: cada prueba usa su propia categoría y franquicias. */
    String u;
    String slug;

    @BeforeEach
    void categoriaPropia() {
        u = UUID.randomUUID().toString().substring(0, 8);
        slug = "menu-" + u;
        jdbc.update("INSERT INTO categoria (slug, titulo, es_hoja, orden) VALUES (?, ?, TRUE, 900)",
                slug, "Menú " + u);
    }

    String franquicia(String nombre) {
        String completo = nombre + " " + u;
        jdbc.update("INSERT INTO franquicia (nombre) VALUES (?)", completo);
        return completo;
    }

    void producto(String franquicia, String tipo, String plataforma, String marca, int stock, boolean publicado) {
        jdbc.update("""
                INSERT INTO producto (nombre, precio, categoria_id, franquicia_id, tipo, plataforma, marca, stock,
                                      publicado)
                VALUES (?, 1000, (SELECT id FROM categoria WHERE slug = ?),
                        (SELECT id FROM franquicia WHERE nombre = ?), ?, ?, ?, ?, ?)""",
                "Producto " + UUID.randomUUID(), slug, franquicia, tipo, plataforma, marca, stock, publicado);
    }

    String categoria() {
        return "$[?(@.slug == '" + slug + "')]";
    }

    @Test
    void menu_soloPublicadosNoEliminadosYConStock_agrupadoPorSubdivision() throws Exception {
        String pokemon = franquicia("Pokémon");
        String naruto = franquicia("Naruto");
        String sinStock = franquicia("Sin stock");
        producto(pokemon, "sobres", null, null, 5, true);
        producto(pokemon, "sobres", null, "Funko Pop", 1, true);
        producto(pokemon, "mazos", "PlayStation 5", null, 2, true);
        producto(naruto, "  ", " ", "", 3, true);              // textos vacíos = sin valor
        producto(null, "sobres", null, null, 1, true);           // sin franquicia
        producto(sinStock, "cajas", "Retro", "Otra", 0, true);   // agotado: no cuenta
        producto(sinStock, "cajas", "Retro", "Otra", 4, false);  // no publicado: no cuenta
        producto(sinStock, "cajas", "Retro", "Otra", 4, true);
        jdbc.update("UPDATE producto SET eliminado_en = now() WHERE franquicia_id = (SELECT id FROM franquicia WHERE nombre = ?)",
                sinStock);                                         // eliminado: no cuenta

        mvc.perform(get(MENU))
                .andExpect(status().isOk())
                .andExpect(jsonPath(categoria() + ".titulo", contains("Menú " + u)))
                .andExpect(jsonPath(categoria() + ".cantidad", contains(5)))
                .andExpect(jsonPath(categoria() + ".franquicias[*].valor", contains(pokemon, naruto)))
                .andExpect(jsonPath(categoria() + ".franquicias[0].cantidad", contains(3)))
                .andExpect(jsonPath(categoria() + ".franquicias[0].tipos[*].valor", contains("sobres", "mazos")))
                .andExpect(jsonPath(categoria() + ".franquicias[0].tipos[*].cantidad", contains(2, 1)))
                .andExpect(jsonPath(categoria() + ".franquicias[1].tipos[*]", empty()))
                .andExpect(jsonPath(categoria() + ".tipos[*].valor", contains("sobres", "mazos")))
                .andExpect(jsonPath(categoria() + ".tipos[*].cantidad", contains(3, 1)))
                .andExpect(jsonPath(categoria() + ".plataformas[*].valor", contains("PlayStation 5")))
                .andExpect(jsonPath(categoria() + ".marcas[*].valor", contains("Funko Pop")));
    }

    @Test
    void menu_categoriaSinProductosConStock_noAparece() throws Exception {
        producto(null, "sobres", null, null, 0, true);

        mvc.perform(get(MENU)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].slug", not(hasItem(slug))));
    }

    @Test
    void menu_publico_paraAnonimoYCualquierRol() throws Exception {
        producto(null, "sobres", null, null, 1, true);
        mvc.perform(get(MENU)).andExpect(status().isOk()).andExpect(jsonPath("$[*].slug", hasItem(slug)));
        for (Rol rol : Rol.values()) {
            var usuario = TokensDePrueba.crear(jdbc, encoder, rol);
            mvc.perform(get(MENU).header(HttpHeaders.AUTHORIZATION, usuario.bearer()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[*].slug", hasItem(slug)));
        }
    }

    @Test
    void juegosDeMesa_esCategoriaGeneral() throws Exception {
        mvc.perform(get("/api/v1/categorias")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.slug == 'juegos-de-mesa')].titulo", contains("Juegos de mesa")))
                .andExpect(jsonPath("$[?(@.slug == 'juegos-de-mesa')].hoja", contains(true)));
    }

    @Test
    void openApi_documentaElMenu() throws Exception {
        mvc.perform(get("/api/v1/openapi.json")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/catalogo/menu'].get").exists());
    }
}
