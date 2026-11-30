package cl.primerplayer.ventas.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import cl.primerplayer.ventas.api.CanalPedido;
import cl.primerplayer.ventas.api.EstadoPedido;

class ReglasReembolsoTest {

    @Test
    void elegibles_mostradorVigenteYWebEntregado() {
        assertThat(ReglasReembolso.motivoNoElegible(CanalPedido.TIENDA, EstadoPedido.ENTREGADO)).isNull();
        assertThat(ReglasReembolso.motivoNoElegible(CanalPedido.TIENDA, EstadoPedido.PAGADO)).isNull();
        assertThat(ReglasReembolso.motivoNoElegible(CanalPedido.WEB, EstadoPedido.ENTREGADO)).isNull();
    }

    @Test
    void webSinRetirar_explicaQueDebeEntregarse() {
        assertThat(ReglasReembolso.motivoNoElegible(CanalPedido.WEB, EstadoPedido.PAGADO)).contains("aún no se retira");
        assertThat(ReglasReembolso.motivoNoElegible(CanalPedido.WEB, EstadoPedido.LISTO_RETIRO)).contains("aún no se retira");
    }

    @ParameterizedTest
    @EnumSource(value = EstadoPedido.class, names = {"PENDIENTE_PAGO", "RECHAZADO", "EXPIRADO", "ANULADO", "REEMBOLSADO"})
    void noElegibles(EstadoPedido estado) {
        assertThat(ReglasReembolso.motivoNoElegible(CanalPedido.TIENDA, estado)).contains(estado.name());
        assertThat(ReglasReembolso.motivoNoElegible(CanalPedido.WEB, estado)).contains(estado.name());
    }

    @Test
    void plazo_desdeElPagoOLaCreacion_inclusive() {
        Instant pago = Instant.parse("2026-11-01T15:00:00Z");
        Instant creada = Instant.parse("2026-10-31T15:00:00Z");
        Instant limite = ReglasReembolso.plazoHasta(pago, creada, 30);
        assertThat(limite).isEqualTo(Instant.parse("2026-12-01T15:00:00Z"));
        assertThat(ReglasReembolso.plazoHasta(null, creada, 30)).isEqualTo(Instant.parse("2026-11-30T15:00:00Z"));
        assertThat(ReglasReembolso.dentroDelPlazo(limite, limite)).isTrue();
        assertThat(ReglasReembolso.dentroDelPlazo(limite, limite.plusSeconds(1))).isFalse();
    }

    @Test
    void reparto_devolucionCambioConExtraYConExcedente() {
        assertThat(ReglasReembolso.repartir(5000, 0)).isEqualTo(new ReglasReembolso.Reparto(0, 5000, 0));
        assertThat(ReglasReembolso.repartir(5000, 8000)).isEqualTo(new ReglasReembolso.Reparto(5000, 0, 3000));
        assertThat(ReglasReembolso.repartir(9000, 4000)).isEqualTo(new ReglasReembolso.Reparto(4000, 5000, 0));
        assertThat(ReglasReembolso.repartir(4000, 4000)).isEqualTo(new ReglasReembolso.Reparto(4000, 0, 0));
        assertThatThrownBy(() -> ReglasReembolso.repartir(-1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReglasReembolso.repartir(0, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
