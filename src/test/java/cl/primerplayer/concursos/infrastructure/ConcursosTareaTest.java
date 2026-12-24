package cl.primerplayer.concursos.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class ConcursosTareaTest {

    @Test
    void cadaPasadaProcesaLosConcursos() {
        var veces = new AtomicInteger();
        new ConcursosTarea(veces::incrementAndGet).ejecutar();
        assertThat(veces).hasValue(1);
    }
}
