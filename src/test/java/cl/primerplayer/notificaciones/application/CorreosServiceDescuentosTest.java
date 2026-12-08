package cl.primerplayer.notificaciones.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

import cl.primerplayer.catalogo.events.DescuentoEnRevision;
import cl.primerplayer.identidad.api.ConsultarUsuarioUseCase;
import cl.primerplayer.identidad.api.EnlacesCuentaUseCase;
import cl.primerplayer.notificaciones.application.port.out.EnvioCorreo;
import cl.primerplayer.notificaciones.infrastructure.CorreoEnviadoRepositorio;

class CorreosServiceDescuentosTest {

    final EnvioCorreo correo = mock(EnvioCorreo.class);
    final CorreoEnviadoRepositorio enviados = mock(CorreoEnviadoRepositorio.class);
    final ConsultarUsuarioUseCase usuarios = mock(ConsultarUsuarioUseCase.class);
    final CorreosService service = new CorreosService(correo, enviados, usuarios, mock(EnlacesCuentaUseCase.class),
            Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC), cl.primerplayer.shared.api.Marca.porDefecto());

    static DescuentoEnRevision evento() {
        Instant t = Instant.parse("2026-12-01T12:00:00Z");
        return new DescuentoEnRevision(1, 2, "Sobre", 6990, null, 15, 5940, t, t.plusSeconds(3600), 9, t);
    }

    @Test
    void sinAdministradoresActivos_noEnviaNada() {
        when(usuarios.administradoresActivos()).thenReturn(List.of());

        service.alQuedarDescuentoEnRevision(evento());

        verify(usuarios, never()).buscarPorIds(any());
        verifyNoInteractions(correo);
        verify(enviados, never()).reservar(anyString(), anyString(), anyString(), any());
    }
}
