package cl.primerplayer.catalogo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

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
 * Fotos de producto: hasta 10 por producto, y una foto opcional por variante que la tienda muestra como principal
 * cuando el cliente elige esa variante.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class FotosVarianteIntegracionTest {

    static final String PRODUCTOS = "/api/v1/admin/productos";
    static final String EXTERNA = "https://cdn.ejemplo.cl/umbreon.webp";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

    UsuarioConToken admin, vendedor;

    @BeforeEach
    void usuarios() {
        admin = TokensDePrueba.crear(jdbc, encoder, Rol.ADMIN);
        vendedor = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR);
    }

    UUID archivo(String bucket) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO archivo (id, bucket, clave, mime, bytes, sha256)
                VALUES (?, ?, ?, 'image/webp', 100, repeat('a', 64))""", id, bucket, "imagenes/" + id + ".webp");
        return id;
    }

    ResultActions como(UsuarioConToken u, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.header(HttpHeaders.AUTHORIZATION, u.bearer()).contentType(MediaType.APPLICATION_JSON));
    }

    static String producto(String nombre, String imagenes, String variantes) {
        return """
            {"nombre":"%s","precio":3000,"categoria":"tcg","publicado":true,"imagenes":%s,
             "etiquetaVariante":"Pokémon","variantes":%s}
            """.formatted(nombre, imagenes, variantes);
    }

    static <T> T leer(ResultActions r, String path) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
    }

    long variante(long productoId, String nombre) {
        return jdbc.queryForObject("SELECT id FROM producto_variante WHERE producto_id = ? AND nombre = ? AND eliminado_en IS NULL",
                Long.class, productoId, nombre);
    }

    static String nombre() {
        return "Battle Deck " + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void cadaVarianteConSuFoto_subidaOExterna_yLaTiendaLaVe() throws Exception {
        UUID foto = archivo("public-media");
        String n = nombre();
        var creado = como(admin, post(PRODUCTOS).content(producto(n, "[]", """
                [{"nombre":"Sylveon","imagenArchivoId":"%s"},{"nombre":"Umbreon","imagen":"%s"},{"nombre":"Pikachu","imagen":" "}]
                """.formatted(foto, EXTERNA))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.variantes[0].imagenArchivoId").value(foto.toString()))
                .andExpect(jsonPath("$.variantes[0].imagen", endsWith("/public-media/imagenes/" + foto + ".webp")))
                .andExpect(jsonPath("$.variantes[1].imagen").value(EXTERNA))
                .andExpect(jsonPath("$.variantes[1].imagenArchivoId").value(nullValue()))
                .andExpect(jsonPath("$.variantes[2].imagen").value(nullValue()));
        long id = ((Number) leer(creado, "$.id")).longValue();
        // Un archivo subido se guarda por su id; una URL externa, tal cual
        assertThat(jdbc.queryForObject("SELECT imagen_url FROM producto_variante WHERE id = ?", String.class,
                variante(id, "Sylveon"))).isNull();

        // La tienda ve la foto de cada variante (sin el id del archivo)
        mvc.perform(get("/api/v1/productos/" + id))
                .andExpect(jsonPath("$.variantes[0].imagen", endsWith(foto + ".webp")))
                .andExpect(jsonPath("$.variantes[0].imagenArchivoId").value(nullValue()))
                .andExpect(jsonPath("$.variantes[1].imagen").value(EXTERNA))
                .andExpect(jsonPath("$.variantes[2].imagen").value(nullValue()));
        mvc.perform(get("/api/v1/productos?q=" + n.substring(12)))
                .andExpect(jsonPath("$.content[0].variantes[0].imagen", endsWith(foto + ".webp")));

        // Editar: quitar la foto de Sylveon y ponerle una a Pikachu
        long sylveon = variante(id, "Sylveon");
        long umbreon = variante(id, "Umbreon");
        long pikachu = variante(id, "Pikachu");
        como(admin, put(PRODUCTOS + "/" + id).header(HttpHeaders.IF_MATCH, "\"0\"").content(producto(n, "[]", """
                [{"id":%d,"nombre":"Sylveon"},{"id":%d,"nombre":"Umbreon","imagen":"%s"},
                 {"id":%d,"nombre":"Pikachu","imagenArchivoId":"%s"}]""".formatted(sylveon, umbreon, EXTERNA, pikachu, foto))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantes[0].imagen").value(nullValue()))
                .andExpect(jsonPath("$.variantes[1].imagen").value(EXTERNA))
                .andExpect(jsonPath("$.variantes[2].imagenArchivoId").value(foto.toString()));
    }

    @Test
    void fotoDeVarianteInvalida_400() throws Exception {
        UUID privado = archivo("private-docs");
        como(admin, post(PRODUCTOS).content(producto(nombre(), "[]",
                "[{\"nombre\":\"Sylveon\",\"imagenArchivoId\":\"" + privado + "\"}]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message", containsString("no es una imagen pública")));
        como(admin, post(PRODUCTOS).content(producto(nombre(), "[]",
                "[{\"nombre\":\"Sylveon\",\"imagenArchivoId\":\"" + UUID.randomUUID() + "\"}]")))
                .andExpect(status().isBadRequest());
        como(admin, post(PRODUCTOS).content(producto(nombre(), "[]",
                "[{\"nombre\":\"Sylveon\",\"imagen\":\"http://inseguro.cl/a.png\"}]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message", containsString("https://")));
    }

    @Test
    void hastaDiezFotosPorProducto() throws Exception {
        String diez = IntStream.range(0, 10)
                .mapToObj(i -> "{\"url\":\"https://cdn.ejemplo.cl/" + i + ".webp\",\"portada\":" + (i == 0) + "}")
                .collect(Collectors.joining(",", "[", "]"));
        var creado = como(admin, post(PRODUCTOS).content(producto(nombre(), diez, "[{\"nombre\":\"Sylveon\"}]")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imagenes", hasSize(10)));
        long id = ((Number) leer(creado, "$.id")).longValue();
        mvc.perform(get("/api/v1/productos/" + id)).andExpect(jsonPath("$.imagenes", hasSize(10)));

        String once = diez.replace("]", ",{\"url\":\"https://cdn.ejemplo.cl/10.webp\",\"portada\":false}]");
        como(admin, post(PRODUCTOS).content(producto(nombre(), once, "[{\"nombre\":\"Sylveon\"}]")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void vendedorPropone_fotoDeVariante_quedaEnLaRevision_yAlAprobarSeAplica() throws Exception {
        UUID foto = archivo("public-media");
        String n = nombre();
        var creado = como(admin, post(PRODUCTOS).content(producto(n, "[]", "[{\"nombre\":\"Sylveon\"}]")))
                .andExpect(status().isCreated());
        long id = ((Number) leer(creado, "$.id")).longValue();
        long sylveon = variante(id, "Sylveon");

        como(vendedor, put(PRODUCTOS + "/" + id).header(HttpHeaders.IF_MATCH, "\"0\"").content(producto(n, "[]",
                "[{\"id\":" + sylveon + ",\"nombre\":\"Sylveon\",\"imagenArchivoId\":\"" + foto + "\"}]")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.variantes[0].imagen").value(nullValue()));
        // La propuesta guarda el archivo y muestra su URL; el cambio cuenta como "variantes"
        var revisiones = como(admin, get(PRODUCTOS + "/" + id + "/revisiones"))
                .andExpect(jsonPath("$[0].propuesto.variantes[0].imagenArchivoId").value(foto.toString()))
                .andExpect(jsonPath("$[0].propuesto.variantes[0].imagen", endsWith(foto + ".webp")))
                .andExpect(jsonPath("$[0].camposModificados", hasItem("variantes")));
        long revision = ((Number) leer(revisiones, "$[0].id")).longValue();

        como(admin, post(PRODUCTOS + "/revisiones/" + revision + "/aprobacion")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/productos/" + id)).andExpect(jsonPath("$.variantes[0].imagen", endsWith(foto + ".webp")));
    }
}
