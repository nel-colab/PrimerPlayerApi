package cl.primerplayer.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import cl.primerplayer.TestcontainersConfiguration;
import cl.primerplayer.media.AlmacenEnMemoria;
import cl.primerplayer.notificaciones.CorreosCapturados;

/**
 * Tienda en modo demo con su propia base (contexto aparte): arranca vacía y queda con el dataset ficticio, imágenes
 * grises con su resolución y una cuenta por rol que inicia sesión con la contraseña pública de la demo.
 */
@SpringBootTest(properties = {"pp.demo.activo=true", "pp.demo.dominio-correos=demo.test", "pp.demo.password=Prueba123!"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AlmacenEnMemoria.Config.class, CorreosCapturados.Config.class})
@ActiveProfiles("test")
class DemoIntegracionTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AlmacenEnMemoria almacen;
    @Autowired ApplicationContext ctx;

    @Test
    void cargaElDatasetCompleto() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM producto", Integer.class)).isGreaterThan(50);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM evento", Integer.class)).isPositive();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pedido", Integer.class)).isPositive();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM banner", Integer.class)).isEqualTo(3);
    }

    @Test
    void ningunaImagenExterna_todasGrisesConSuResolucion() throws Exception {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM producto_imagen WHERE url_externa IS NOT NULL",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM panel_inicio WHERE imagen_archivo_id IS NULL",
                Integer.class)).isZero();
        Map<String, Object> banner = jdbc.queryForMap("""
                SELECT a.bucket, a.clave FROM banner b JOIN archivo a ON a.id = b.imagen_archivo_id LIMIT 1""");
        byte[] png = almacen.objetos.get(banner.get("bucket") + "/" + banner.get("clave"));
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(List.of(img.getWidth(), img.getHeight())).containsExactly(1600, 500);
    }

    @Test
    void ningunaCuentaConCorreoReal_ySoloElDeMostrador() {
        assertThat(jdbc.queryForList("SELECT email FROM usuario WHERE email LIKE '%primerplayer.cl'", String.class))
                .containsExactly("mostrador@primerplayer.cl");
        assertThat(jdbc.queryForList("SELECT rol FROM usuario WHERE email = 'disenador@demo.test'", String.class))
                .containsExactly("DISENADOR");
    }

    @ParameterizedTest
    @CsvSource({"admin@demo.test,admin", "vendedor@demo.test,vendedor", "disenador@demo.test,disenador",
            "cliente@demo.test,usuario"})
    void cadaCuentaDePruebaIniciaSesionConSuRol(String email, String rol) throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Prueba123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value(rol));
    }

    @Test
    void marcaPublica_traeUnaCuentaDePruebaPorRol() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/marca"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demo.cuentas.length()").value(4))
                .andExpect(jsonPath("$.demo.cuentas[0].rol").value("admin"))
                .andExpect(jsonPath("$.demo.cuentas[0].email").value("admin@demo.test"))
                .andExpect(jsonPath("$.demo.cuentas[3].rol").value("usuario"))
                .andExpect(jsonPath("$.demo.cuentas[3].email").value("cliente@demo.test"))
                .andExpect(jsonPath("$.demo.cuentas[1].password").value("Prueba123!"));
    }

    @Test
    void reiniciar_noDuplicaNada() throws Exception {
        Integer productos = jdbc.queryForObject("SELECT count(*) FROM producto", Integer.class);
        int objetos = almacen.objetos.size();
        ApplicationRunner inicializador = ctx.getBeansOfType(ApplicationRunner.class).values().stream()
                .filter(r -> r.getClass().getSimpleName().startsWith("DemoInicializador")).findFirst().orElseThrow();
        ApplicationArguments args = new DefaultApplicationArguments();

        inicializador.run(args);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM producto", Integer.class)).isEqualTo(productos);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM banner", Integer.class)).isEqualTo(3);
        assertThat(almacen.objetos).hasSize(objetos);
    }
}
