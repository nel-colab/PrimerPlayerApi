package cl.primerplayer.eventos.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import cl.primerplayer.eventos.api.ArriendosUseCase.Hueco;
import cl.primerplayer.eventos.domain.Bloque;

/** Huecos libres del día: lo que queda del horario al descontar reservas, bloqueos y cumpleaños. */
class ArriendosHuecosTest {

    static Instant h(String hora) {
        return Instant.parse("2026-12-08T" + hora + ":00Z");
    }

    static Bloque b(String desde, String hasta) {
        return new Bloque(h(desde), h(hasta));
    }

    @Test
    void sinOcupados_todoElHorarioEsUnHueco() {
        assertThat(ArriendosService.huecos(h("14:00"), h("20:00"), List.of()))
                .containsExactly(new Hueco(h("14:00"), h("20:00")));
    }

    @Test
    void descuentaOcupadosDesordenadosYTraslapados() {
        var huecos = ArriendosService.huecos(h("14:00"), h("20:00"),
                List.of(b("17:00", "18:00"), b("15:17", "16:17"), b("15:40", "16:30")));
        assertThat(huecos).containsExactly(new Hueco(h("14:00"), h("15:17")), new Hueco(h("16:30"), h("17:00")),
                new Hueco(h("18:00"), h("20:00")));
    }

    @Test
    void ignoraLoQueQuedaFueraDelHorario_yDescartaHuecosDeMenosDe30Min() {
        var huecos = ArriendosService.huecos(h("14:00"), h("20:00"),
                List.of(b("10:00", "14:10"), b("14:30", "19:45"), b("21:00", "22:00")));
        // 14:10–14:30 (20 min) y 19:45–20:00 (15 min) no alcanzan para la reserva más corta
        assertThat(huecos).isEmpty();
    }

    @Test
    void ocupadoQueCruzaElCierre_recortaElUltimoHueco() {
        var huecos = ArriendosService.huecos(h("14:00"), h("20:00"), List.of(b("19:00", "21:00"), b("13:00", "13:30")));
        assertThat(huecos).containsExactly(new Hueco(h("14:00"), h("19:00")));
    }

    @Test
    void ocupadoQueEmpiezaDespuesDelCierre_noAgregaHuecoFalso() {
        var huecos = ArriendosService.huecos(h("19:00"), h("20:00"), List.of(b("20:30", "21:00")));
        assertThat(huecos).containsExactly(new Hueco(h("19:00"), h("20:00")));
    }

    @Test
    void horarioYaTerminado_sinHuecos() {
        assertThat(ArriendosService.huecos(h("20:01"), h("20:00"), List.of())).isEmpty();
    }
}
