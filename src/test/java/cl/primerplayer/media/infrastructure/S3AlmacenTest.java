package cl.primerplayer.media.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class S3AlmacenTest {

    @ParameterizedTest
    @CsvSource({
            "http://localhost:9000,      http://localhost:9000",
            "http://localhost:9000/,     http://localhost:9000",
            "https://cdn.runagard.cl///, https://cdn.runagard.cl",
            "/,                          ''",
            "'',                         ''",
    })
    void quitaSoloLasBarrasFinales(String url, String esperado) {
        assertThat(S3Almacen.sinBarrasFinales(url)).isEqualTo(esperado);
    }

    @Test
    void urlLargaConMuchasBarrasEsLineal() {
        String url = "http://cdn" + "/".repeat(200_000) + "x" + "/".repeat(200_000);
        Instant inicio = Instant.now();

        String r = S3Almacen.sinBarrasFinales(url);

        assertThat(r).endsWith("x");
        assertThat(Duration.between(inicio, Instant.now())).isLessThan(Duration.ofSeconds(1));
    }
}
