package cl.primerplayer.inicio.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import cl.primerplayer.inicio.api.LimitePanelesException;
import cl.primerplayer.inicio.api.PanelesUseCase.DatosPanel;
import cl.primerplayer.inicio.api.PanelesUseCase.LadoImagen;
import cl.primerplayer.inicio.api.PanelesUseCase.Panel;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.FilaPanel;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.NuevoPanel;
import cl.primerplayer.media.api.ArchivosUseCase;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.ValidacionException;

class PanelesServiceTest {

    static final Instant AHORA = Instant.parse("2026-11-30T15:00:00Z");
    static final UUID IMAGEN = UUID.randomUUID();

    final PanelRepositorio repo = mock(PanelRepositorio.class);
    final ArchivosUseCase media = mock(ArchivosUseCase.class);
    final PanelesService service = new PanelesService(repo, media, Clock.fixed(AHORA, ZoneOffset.UTC),
            mock(org.springframework.context.ApplicationEventPublisher.class), tools.jackson.databind.json.JsonMapper.builder().build());

    @BeforeEach
    void imagenValida() {
        when(repo.bloquearRevision(org.mockito.ArgumentMatchers.anyLong())).thenReturn(Optional.of(
                new cl.primerplayer.shared.api.RevisionesRepositorio.FilaRevision(cl.primerplayer.shared.api.Revision.aprobada(), null)));
        when(media.esImagenPublica(IMAGEN)).thenReturn(true);
        when(media.urlsPublicas(any())).thenReturn(Map.of(IMAGEN, "https://cdn/mewtwo.png"));
    }

    static FilaPanel fila(long id, UUID imagen, LadoImagen lado, int orden) {
        return new FilaPanel(id, "TCG Pokémon", "/catalogo/tcg", imagen, lado, orden);
    }

    @Test
    void todosResuelveImagenesYDejaNulaSiNoHay() {
        when(repo.todos()).thenReturn(List.of(fila(1, IMAGEN, LadoImagen.IZQUIERDA, 10), fila(2, null,
                LadoImagen.DERECHA, 20)));

        List<Panel> r = service.todos();

        assertThat(r.get(0).imagenUrl()).isEqualTo("https://cdn/mewtwo.png");
        assertThat(r.get(0).lado()).isEqualTo(LadoImagen.IZQUIERDA);
        assertThat(r.get(1).imagenUrl()).isNull();
        verify(media).urlsPublicas(List.of(IMAGEN));   // solo los ids no nulos
    }

    @Test
    void crearConDefectosVaAlFinalYALaDerecha() {
        when(repo.siguienteOrden()).thenReturn(70);
        when(repo.crear(any())).thenReturn(7L);
        when(repo.porId(7)).thenReturn(Optional.of(fila(7, null, LadoImagen.DERECHA, 70)));

        service.crear(new DatosPanel("  TCG   One Piece ", " /catalogo/tcg?franquicia=One%20Piece ", null, null, null));

        var orden = inOrder(repo);
        orden.verify(repo).bloquearAltas();
        orden.verify(repo).contar();
        orden.verify(repo).crear(new NuevoPanel("TCG One Piece", "/catalogo/tcg?franquicia=One%20Piece", null,
                LadoImagen.DERECHA, 70));
        verify(media, never()).esImagenPublica(any());
    }

    @Test
    void crearConImagenALaIzquierdaYOrdenExplicito() {
        when(repo.crear(any())).thenReturn(1L);
        when(repo.porId(1)).thenReturn(Optional.of(fila(1, IMAGEN, LadoImagen.IZQUIERDA, 5)));

        Panel p = service.crear(new DatosPanel("Figuras", "/catalogo/figuras", IMAGEN, LadoImagen.IZQUIERDA, 5));

        verify(repo).crear(new NuevoPanel("Figuras", "/catalogo/figuras", IMAGEN, LadoImagen.IZQUIERDA, 5));
        verify(repo, never()).siguienteOrden();
        assertThat(p.imagenUrl()).isEqualTo("https://cdn/mewtwo.png");
    }

    @Test
    void crearConDoceFallaConPanelLimit() {
        when(repo.contar()).thenReturn(12L);

        assertThatThrownBy(() -> service.crear(new DatosPanel("A", "/a", null, null, null)))
                .isInstanceOf(LimitePanelesException.class)
                .satisfies(e -> assertThat(((LimitePanelesException) e).code()).isEqualTo("panel-limit"));
        verify(repo, never()).crear(any());
    }

    @Test
    void actualizarMantieneElOrdenYPuedeQuitarLaImagen() {
        when(repo.porId(3)).thenReturn(Optional.of(fila(3, IMAGEN, LadoImagen.IZQUIERDA, 40)));

        service.actualizar(3, new DatosPanel("Consolas", "/catalogo/consolas", null, LadoImagen.DERECHA, null));

        verify(repo).actualizar(eq(3L),
                eq(new NuevoPanel("Consolas", "/catalogo/consolas", null, LadoImagen.DERECHA, 40)), eq(AHORA));
    }

    @Test
    void actualizarYEliminarInexistente() {
        when(repo.porId(9)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.actualizar(9, new DatosPanel("A", "/a", null, null, null)))
                .isInstanceOf(RecursoNoEncontradoException.class);

        when(repo.eliminar(9)).thenReturn(0);
        assertThatThrownBy(() -> service.eliminar(9)).isInstanceOf(RecursoNoEncontradoException.class);

        when(repo.eliminar(1)).thenReturn(1);
        service.eliminar(1);
        verify(repo).eliminar(1);
    }

    @Test
    void validaciones() {
        assertCampo(new DatosPanel(" ", "/a", null, null, null), "titulo");
        assertCampo(new DatosPanel("x".repeat(61), "/a", null, null, null), "titulo");
        assertCampo(new DatosPanel("A", " ", null, null, null), "url");
        assertCampo(new DatosPanel("A", "https://otro.cl", null, null, null), "url");
        assertCampo(new DatosPanel("A", "//otro.cl", null, null, null), "url");
        assertCampo(new DatosPanel("A", "/a", UUID.randomUUID(), null, null), "imagenId");
        assertCampo(new DatosPanel("A", "/a", null, null, -1), "orden");
        assertCampo(new DatosPanel("A", "/a", null, null, 10_000), "orden");
        verify(repo, never()).crear(any());
        verify(repo, never()).actualizar(anyLong(), any(), any());
    }

    @Test
    void ladoDesdeElContrato() {
        assertThat(LadoImagen.de("izquierda")).isEqualTo(LadoImagen.IZQUIERDA);
        assertThat(LadoImagen.de("derecha")).isEqualTo(LadoImagen.DERECHA);
        assertThat(LadoImagen.de("arriba")).isNull();
        assertThat(LadoImagen.de(null)).isNull();
        assertThat(LadoImagen.IZQUIERDA.valor()).isEqualTo("izquierda");
    }

    private void assertCampo(DatosPanel d, String campo) {
        assertThatThrownBy(() -> service.crear(d))
                .isInstanceOf(ValidacionException.class)
                .satisfies(e -> assertThat(((ValidacionException) e).errores().getFirst().field()).isEqualTo(campo));
    }
}
