package cl.primerplayer.pos.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import cl.primerplayer.ventas.api.ReembolsosUseCase.NuevoReembolso;

class SolicitudReembolsoTest {

    @Test
    void listasNulasQuedanVacias() {
        var s = new SolicitudReembolso("PP-1", null, "Falla", null, null, null, null, false);
        assertThat(s.lineas()).isEmpty();
        assertThat(s.cambio()).isEmpty();
        assertThat(s.pagos()).isEmpty();

        var n = new NuevoReembolso(1, "PP-1", null, "Falla", null, null, null, UUID.randomUUID(), "h");
        assertThat(n.lineas()).isEmpty();
        assertThat(n.cambio()).isEmpty();
    }
}
