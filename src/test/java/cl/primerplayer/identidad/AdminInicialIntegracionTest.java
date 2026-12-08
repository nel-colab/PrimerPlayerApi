package cl.primerplayer.identidad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
import cl.primerplayer.notificaciones.CorreosCapturados;

/** Instalación nueva: el primer administrador sale de la configuración y entra con esa contraseña. */
@SpringBootTest(properties = {"pp.admin-inicial.email=Duena@Tienda.test", "pp.admin-inicial.password=ClaveSegura2026",
        "pp.admin-inicial.nombre=Dueña de la tienda"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, CorreosCapturados.Config.class})
@ActiveProfiles("test")
class AdminInicialIntegracionTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationContext ctx;

    @Test
    void creaElAdministradorYPuedeIniciarSesion() throws Exception {
        assertThat(jdbc.queryForObject("SELECT rol FROM usuario WHERE email = 'duena@tienda.test'", String.class))
                .isEqualTo("ADMIN");
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"duena@tienda.test\",\"password\":\"ClaveSegura2026\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("admin"));
    }

    @Test
    void siYaHayAdministrador_noCreaOtro() throws Exception {
        Integer antes = jdbc.queryForObject("SELECT count(*) FROM usuario WHERE rol = 'ADMIN'", Integer.class);
        ApplicationRunner runner = ctx.getBeansOfType(ApplicationRunner.class).values().stream()
                .filter(r -> r.getClass().getSimpleName().startsWith("AdminInicial")).findFirst().orElseThrow();

        runner.run(new DefaultApplicationArguments());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM usuario WHERE rol = 'ADMIN'", Integer.class))
                .isEqualTo(antes);
    }
}
