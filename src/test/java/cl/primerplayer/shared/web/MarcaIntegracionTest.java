package cl.primerplayer.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import cl.primerplayer.TestcontainersConfiguration;
import cl.primerplayer.notificaciones.CorreosCapturados;
import cl.primerplayer.notificaciones.application.MensajeCorreo;
import cl.primerplayer.notificaciones.infrastructure.RenderizadorCorreo;
import cl.primerplayer.shared.api.Marca;

/**
 * Otra tienda que usa la plantilla: con {@code pp.marca.*} configurado, el endpoint público y los correos muestran su
 * identidad y nunca la de Primer Player. Las cuentas del modo demo se prueban en {@code DemoIntegracionTest}.
 */
@SpringBootTest(properties = {
        "pp.marca.nombre=Tienda Andina",
        "pp.marca.ciudad=Rancagua",
        "pp.marca.eslogan=Juegos de mesa",
        "pp.marca.color-acento=#00aa55",
        "pp.marca.instagram-url=",
        "pp.marca.tiktok-url=https://www.tiktok.com/@andina"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, CorreosCapturados.Config.class})
@ActiveProfiles("test")
class MarcaIntegracionTest {

    @Autowired MockMvc mvc;
    @Autowired RenderizadorCorreo renderizador;
    @Autowired Marca marca;

    @Test
    void marca_esPublicaYTraeLaIdentidadConfigurada() throws Exception {
        mvc.perform(get("/api/v1/marca"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=300, public"))
                .andExpect(jsonPath("$.nombre").value("Tienda Andina"))
                .andExpect(jsonPath("$.ciudad").value("Rancagua"))
                .andExpect(jsonPath("$.colorAcento").value("#00aa55"))
                .andExpect(jsonPath("$.instagramUrl").value(""))
                // lo no configurado conserva el valor por defecto
                .andExpect(jsonPath("$.colorPrimario").value("#7b1fe0"));
    }

    @Test
    void sinModoDemo_noPublicaCuentas() throws Exception {
        mvc.perform(get("/api/v1/marca"))
                .andExpect(jsonPath("$.demo").doesNotExist())
                .andExpect(jsonPath("$.tiktokUrl").value("https://www.tiktok.com/@andina"));
    }

    @Test
    void correos_firmanConLaMarcaConfigurada() {
        MensajeCorreo m = new MensajeCorreo("Asunto", "Pre", "Título", null, List.of("Hola."), null, List.of(),
                List.of("Paso."), null);

        String html = renderizador.html(m);
        assertThat(html).contains("Tienda Andina").contains("Juegos de mesa").contains("Rancagua")
                .contains("#00aa55").doesNotContain("Primer Player").doesNotContain("#c9a227");
        assertThat(m.asuntoCompleto(marca)).isEqualTo("Asunto · Tienda Andina");
        assertThat(m.textoPlano(marca)).contains("— Tienda Andina, Rancagua").doesNotContain("San Bernardo");
    }

    @Test
    void openApiIncluyeElEndpoint() throws Exception {
        mvc.perform(get("/api/v1/openapi.json")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/marca'].get").exists());
    }
}
