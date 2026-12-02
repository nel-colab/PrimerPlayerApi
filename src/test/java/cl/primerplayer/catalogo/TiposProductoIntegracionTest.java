package cl.primerplayer.catalogo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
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

/** Tipos de producto y editoriales: mantenedor (solo ADMIN), lectura pública y validación al guardar productos. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class TiposProductoIntegracionTest {

    static final String TIPOS = "/api/v1/admin/tipos-producto";
    static final String EDITORIALES = "/api/v1/admin/editoriales";
    static final String PRODUCTOS = "/api/v1/admin/productos";
    static final Duration ESPERA = Duration.ofSeconds(10);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

    UsuarioConToken admin, vendedor, cliente;

    @BeforeEach
    void usuarios() {
        admin = TokensDePrueba.crear(jdbc, encoder, Rol.ADMIN);
        vendedor = TokensDePrueba.crear(jdbc, encoder, Rol.VENDEDOR);
        cliente = TokensDePrueba.crear(jdbc, encoder, Rol.CLIENTE);
    }

    ResultActions como(UsuarioConToken u, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.header(HttpHeaders.AUTHORIZATION, u.bearer()).contentType(MediaType.APPLICATION_JSON));
    }

    static String unico() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    static int id(ResultActions r) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id");
    }

    int categoria(String slug) {
        return jdbc.queryForObject("SELECT id FROM categoria WHERE slug = ?", Integer.class, slug);
    }

    int franquicia(String nombre) {
        return jdbc.queryForObject("""
                INSERT INTO franquicia (nombre) VALUES (?)
                ON CONFLICT (nombre) DO UPDATE SET nombre = EXCLUDED.nombre RETURNING id""", Integer.class, nombre);
    }

    static String tipo(Integer categoriaId, Integer franquiciaId, Integer editorialId, String nombre, Integer orden) {
        return """
                {"categoriaId":%s,"franquiciaId":%s,"editorialId":%s,"nombre":%s,"orden":%s}"""
                .formatted(categoriaId, franquiciaId, editorialId, nombre == null ? "null" : "\"" + nombre + "\"",
                        orden);
    }

    static String producto(String categoria, String tipo, String franquicia, String marca) {
        return """
                {"nombre":"Producto %s","precio":1990,"categoria":"%s","tipo":%s,"franquicia":%s,"marca":%s,
                 "publicado":false,"imagenes":[]}"""
                .formatted(unico(), categoria, texto(tipo), texto(franquicia), texto(marca));
    }

    static String texto(String s) {
        return s == null ? "null" : "\"" + s + "\"";
    }

    void auditado(String entidad, int id, String accion) {
        await().atMost(ESPERA).until(() -> jdbc.queryForObject("""
                SELECT count(*) FROM auditoria WHERE entidad = ? AND entidad_id = ? AND accion = ?""",
                Integer.class, entidad, String.valueOf(id), accion) == 1);
    }

    // ---------- semilla ----------

    @Test
    void laMigracionCargaLosTiposDeSiempre_yLaListaEsPublica() throws Exception {
        mvc.perform(get("/api/v1/tipos-producto")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.categoria == 'tcg')].valor").value(hasItems("sobres", "cajas", "singles")))
                .andExpect(jsonPath("$[?(@.categoria == 'tcg' && @.valor == 'cajas')].nombre").value(hasItem("Cajas y ETB")))
                .andExpect(jsonPath("$[?(@.categoria == 'consolas')].valor").value(hasItems("Venta", "Usadas", "Arriendo")))
                .andExpect(jsonPath("$[?(@.categoria == 'juegos-de-mesa')].valor").value(hasItems("Party", "Estrategia")));
        mvc.perform(get("/api/v1/editoriales")).andExpect(status().isOk());
        como(admin, get(TIPOS)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.categoria == 'tcg' && @.valor == 'sobres')].categoriaTitulo").value(hasItem("TCG")));
    }

    // ---------- tipos ----------

    @Test
    void tipoPorFranquicia_validaElProducto_yNoSeEliminaEnUso() throws Exception {
        int tcg = categoria("tcg");
        String nombreFranquicia = "Franquicia " + unico();
        int fr = franquicia(nombreFranquicia);
        String otraFranquicia = "Otra " + unico();
        franquicia(otraFranquicia);
        String etb = "ETB " + unico();

        int t = id(como(admin, post(TIPOS).content(tipo(tcg, fr, null, "  " + etb + "  ", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.valor").value(etb)).andExpect(jsonPath("$.nombre").value(etb))
                .andExpect(jsonPath("$.franquicia").value(nombreFranquicia))
                .andExpect(jsonPath("$.categoria").value("tcg"))
                .andExpect(jsonPath("$.enUso").value(false)));
        auditado("tipo_producto", t, "TIPO_PRODUCTO_CREADO");
        mvc.perform(get("/api/v1/tipos-producto"))
                .andExpect(jsonPath("$[?(@.valor == '" + etb + "')].franquicia").value(hasItem(nombreFranquicia)));

        // Duplicado por nombre o por valor (sin importar mayúsculas)
        como(admin, post(TIPOS).content(tipo(tcg, null, null, etb.toUpperCase(), 5))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("product-type-exists"));
        como(admin, post(TIPOS).content(tipo(tcg, null, null, "Sobres", null))).andExpect(status().isConflict());

        // Al guardar un producto: el tipo se acepta por nombre y queda con su valor; debe ser de esa franquicia
        como(admin, post(PRODUCTOS).content(producto("tcg", etb.toLowerCase(), nombreFranquicia, null)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.tipo").value(etb));
        como(admin, post(PRODUCTOS).content(producto("tcg", etb, otraFranquicia, null)))
                .andExpect(status().isBadRequest());
        como(admin, post(PRODUCTOS).content(producto("tcg", etb, null, null))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field").value(hasItem("tipo")));
        como(admin, post(PRODUCTOS).content(producto("tcg", "No existe " + unico(), null, null)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[*].field").value(hasItem("tipo")));
        como(admin, post(PRODUCTOS).content(producto("tcg", "Cajas y ETB", null, null)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.tipo").value("cajas"));
        como(admin, post(PRODUCTOS).content(producto("tcg", " ", null, null))).andExpect(status().isCreated());

        // En uso: se puede renombrar y reordenar, pero no cambiar a quién aplica ni eliminar
        como(admin, put(TIPOS + "/" + t).content(tipo(null, fr, null, "Elite Trainer Box " + unico().substring(0, 4), 3)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.valor").value(etb))
                .andExpect(jsonPath("$.orden").value(3)).andExpect(jsonPath("$.enUso").value(true))
                .andExpect(jsonPath("$.productos").value(1));
        como(admin, put(TIPOS + "/" + t).content(tipo(null, null, null, etb, null)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("product-type-in-use"));
        como(admin, delete(TIPOS + "/" + t)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("product-type-in-use"));
        como(admin, put(TIPOS + "/" + t).content(tipo(null, fr, null, "Sobres", null))).andExpect(status().isConflict());
    }

    @Test
    void tipoSinUso_cambiaDeAmbito_ySeElimina() throws Exception {
        int mesa = categoria("juegos-de-mesa");
        int ed = id(como(admin, post(EDITORIALES).content("{\"nombre\":\"Editorial " + unico() + "\"}"))
                .andExpect(status().isCreated()));
        String nombre = "Dungeon crawler " + unico();
        int t = id(como(admin, post(TIPOS).content(tipo(mesa, null, null, nombre, 15))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.orden").value(15)));
        como(admin, put(TIPOS + "/" + t).content(tipo(null, null, ed, nombre, null))).andExpect(status().isOk())
                .andExpect(jsonPath("$.editorialId").value(ed)).andExpect(jsonPath("$.orden").value(15));
        auditado("tipo_producto", t, "TIPO_PRODUCTO_EDITADO");
        como(admin, delete(TIPOS + "/" + t)).andExpect(status().isNoContent());
        auditado("tipo_producto", t, "TIPO_PRODUCTO_ELIMINADO");
        como(admin, delete(TIPOS + "/" + t)).andExpect(status().isNotFound());
        como(admin, put(TIPOS + "/" + t).content(tipo(null, null, null, "x", null))).andExpect(status().isNotFound());

        // En una categoría nueva (sin tipos), el primero queda con orden 10
        String slug = "nueva-" + unico();
        int nueva = jdbc.queryForObject("""
                INSERT INTO categoria (slug, titulo, parent_id, es_hoja, orden) VALUES (?, ?, NULL, TRUE, 999)
                RETURNING id""", Integer.class, slug, "Nueva " + slug);
        como(admin, post(TIPOS).content(tipo(nueva, null, null, "Primero", null))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.orden").value(10)).andExpect(jsonPath("$.categoria").value(slug));
    }

    @Test
    void tipo_validaciones_yPermisos() throws Exception {
        int tcg = categoria("tcg");
        int fr = franquicia("Validación " + unico());
        como(admin, post(TIPOS).content(tipo(null, null, null, "Sin categoría", null))).andExpect(status().isBadRequest());
        como(admin, post(TIPOS).content(tipo(categoria("todos"), null, null, "Agrupadora", null)))
                .andExpect(status().isBadRequest());
        como(admin, post(TIPOS).content(tipo(9999, null, null, "Categoría inexistente", null)))
                .andExpect(status().isBadRequest());
        como(admin, post(TIPOS).content(tipo(tcg, fr, 1, "Ambos", null))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field").value(hasItem("editorialId")));
        como(admin, post(TIPOS).content(tipo(tcg, 9999, null, "Franquicia inexistente", null)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[*].field").value(hasItem("franquiciaId")));
        como(admin, post(TIPOS).content(tipo(tcg, null, 9999, "Editorial inexistente", null)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[*].field").value(hasItem("editorialId")));
        como(admin, post(TIPOS).content(tipo(tcg, null, null, " ", null))).andExpect(status().isBadRequest());
        como(admin, post(TIPOS).content(tipo(tcg, null, null, "Orden " + unico(), 10_000))).andExpect(status().isBadRequest());

        como(vendedor, get(TIPOS)).andExpect(status().isForbidden());
        como(vendedor, post(TIPOS).content(tipo(tcg, null, null, "x", null))).andExpect(status().isForbidden());
        como(cliente, delete(TIPOS + "/1")).andExpect(status().isForbidden());
        mvc.perform(get(TIPOS)).andExpect(status().isUnauthorized());
    }

    // ---------- editoriales ----------

    @Test
    void editorial_renombrarCambiaLaMarcaDeLosProductos_yNoSeEliminaEnUso() throws Exception {
        String nombre = "Devir " + unico();
        int ed = id(como(admin, post(EDITORIALES).content("{\"nombre\":\" " + nombre + " \"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.nombre").value(nombre))
                .andExpect(jsonPath("$.enUso").value(false)));
        auditado("editorial", ed, "EDITORIAL_CREADA");
        como(admin, post(EDITORIALES).content("{\"nombre\":\"" + nombre.toUpperCase() + "\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("publisher-exists"));
        mvc.perform(get("/api/v1/editoriales")).andExpect(jsonPath("$").value(hasItem(nombre)));

        // Un juego de mesa con esa editorial y un tipo que es solo de ella
        int mesa = categoria("juegos-de-mesa");
        String exclusivo = "Exclusivo " + unico();
        como(admin, post(TIPOS).content(tipo(mesa, null, ed, exclusivo, null))).andExpect(status().isCreated());
        como(admin, post(PRODUCTOS).content(producto("juegos-de-mesa", exclusivo, null, "Otra editorial")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[*].field").value(hasItem("tipo")));
        long producto = id(como(admin, post(PRODUCTOS).content(producto("juegos-de-mesa", exclusivo, null, nombre)))
                .andExpect(status().isCreated()));
        long otroProducto = jdbc.queryForObject("""
                INSERT INTO producto (nombre, precio, categoria_id) VALUES ('Sin marca ' || ?, 1000, ?) RETURNING id""",
                Long.class, unico(), mesa);
        jdbc.update("""
                INSERT INTO producto_revision (producto_id, tipo, estado, datos_propuestos, version_base, solicitado_por)
                VALUES (?, 'EDICION', 'PENDIENTE', CAST(? AS jsonb), 0, ?)""", otroProducto,
                "{\"nombre\":\"x\",\"precio\":1000,\"categoria\":\"juegos-de-mesa\",\"marca\":\"" + nombre + "\","
                        + "\"publicado\":false,\"imagenes\":[]}", vendedor.id());

        como(admin, get(EDITORIALES)).andExpect(jsonPath("$[?(@.id == " + ed + ")].enUso").value(hasItem(true)));
        como(admin, put(EDITORIALES + "/" + ed).content("{\"nombre\":\"" + nombre + "\"}")).andExpect(status().isOk());
        String nuevo = "Devir Chile " + unico();
        como(admin, put(EDITORIALES + "/" + ed).content("{\"nombre\":\"" + nuevo + "\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value(nuevo)).andExpect(jsonPath("$.productos").value(1));
        auditado("editorial", ed, "EDITORIAL_EDITADA");
        assertThat(jdbc.queryForObject("SELECT marca FROM producto WHERE id = ?", String.class, producto)).isEqualTo(nuevo);
        assertThat(jdbc.queryForObject("""
                SELECT datos_propuestos ->> 'marca' FROM producto_revision WHERE producto_id = ?""", String.class,
                otroProducto)).isEqualTo(nuevo);
        mvc.perform(get("/api/v1/tipos-producto"))
                .andExpect(jsonPath("$[?(@.valor == '" + exclusivo + "')].editorial").value(hasItem(nuevo)));

        int otra = id(como(admin, post(EDITORIALES).content("{\"nombre\":\"Asmodee " + unico() + "\"}")));
        como(admin, put(EDITORIALES + "/" + otra).content("{\"nombre\":\"" + nuevo + "\"}"))
                .andExpect(status().isConflict());
        como(admin, delete(EDITORIALES + "/" + ed)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("publisher-in-use"));
        como(admin, delete(EDITORIALES + "/" + otra)).andExpect(status().isNoContent());
        auditado("editorial", otra, "EDITORIAL_ELIMINADA");
        como(admin, delete(EDITORIALES + "/" + otra)).andExpect(status().isNotFound());
        como(admin, put(EDITORIALES + "/" + otra).content("{\"nombre\":\"x\"}")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/editoriales")).andExpect(jsonPath("$").value(not(hasItem(nombre))));
    }

    @Test
    void editorial_validacionesYPermisos() throws Exception {
        como(admin, post(EDITORIALES).content("{\"nombre\":\" \"}")).andExpect(status().isBadRequest());
        como(admin, post(EDITORIALES).content("{\"nombre\":\"" + "x".repeat(61) + "\"}")).andExpect(status().isBadRequest());
        como(vendedor, get(EDITORIALES)).andExpect(status().isForbidden());
        como(vendedor, post(EDITORIALES).content("{\"nombre\":\"x\"}")).andExpect(status().isForbidden());
        mvc.perform(get(EDITORIALES)).andExpect(status().isUnauthorized());
    }
}
