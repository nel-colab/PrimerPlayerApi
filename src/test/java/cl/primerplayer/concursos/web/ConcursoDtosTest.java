package cl.primerplayer.concursos.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import cl.primerplayer.concursos.api.Tematica;
import cl.primerplayer.concursos.web.dto.ConcursoDtos.ConcursoRequest;
import cl.primerplayer.concursos.web.dto.ConcursoDtos.ContactoRequest;
import cl.primerplayer.shared.api.ValidacionException;

class ConcursoDtosTest {

    static ConcursoRequest request(String descripcion, String imagen) {
        return new ConcursoRequest(" Título ", descripcion, "Premio", 1000L, imagen, 1L, "uno\r\ndos", 1,
                "2026-11-14T15:00", "2026-11-15T15:00", "2026-11-16T15:00", Tematica.TORRE);
    }

    @Test
    void normalizaElBorrador() {
        var d = request(null, null).datos();
        assertThat(d.titulo()).isEqualTo("Título");
        assertThat(d.descripcion()).isEmpty();
        assertThat(d.tematica()).isEqualTo(Tematica.TORRE);
        assertThat(d.premioImagenUrl()).isNull();
        assertThat(d.bases()).isEqualTo("uno\ndos");   // la huella no depende del sistema de quien escribe
        assertThat(d.iniciaEn()).hasToString("2026-11-14T18:00:00Z");
        assertThat(request(" x ", " ").datos().premioImagenUrl()).isNull();
        assertThat(request(" x ", " https://a.cl/i.png ").datos().premioImagenUrl()).isEqualTo("https://a.cl/i.png");
    }

    @ParameterizedTest
    @ValueSource(strings = { "11.111.111-1", "12345678-5", "10.000.013-k", "10.000.004-0" })
    void aceptaRutValidos(String rut) {
        assertThat(new ContactoRequest("A", "a@b.cl", "1", rut).contacto().rut()).doesNotContain(".").contains("-");
    }

    @Test
    void rechazaOtroDigito() {
        var c = new ContactoRequest("A", "a@b.cl", "1", "11.111.111-2");
        assertThatThrownBy(c::contacto).isInstanceOf(ValidacionException.class);
    }
}
