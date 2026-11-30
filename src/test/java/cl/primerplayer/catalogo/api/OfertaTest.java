package cl.primerplayer.catalogo.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class OfertaTest {

    @Test
    void redondeaHaciaAbajoALaDecena() {
        assertThat(Oferta.precioConDescuento(6990, 15)).isEqualTo(5940);    // 5.941,5
        assertThat(Oferta.precioConDescuento(10000, 50)).isEqualTo(5000);
        assertThat(Oferta.precioConDescuento(999, 10)).isEqualTo(890);      // 899,1
        assertThat(Oferta.precioConDescuento(5, 10)).isZero();
        assertThat(Oferta.precioConDescuento(4990, 0)).isEqualTo(4990);
    }

    @Test
    void fueraDeRango() {
        assertThatThrownBy(() -> Oferta.precioConDescuento(-1, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Oferta.precioConDescuento(100, -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Oferta.precioConDescuento(100, 101)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void de_armaLaOferta() {
        Instant hasta = Instant.parse("2026-12-01T03:00:00Z");
        assertThat(Oferta.de(6990, 15, hasta)).isEqualTo(new Oferta(15, 6990, 5940, hasta));
    }
}
