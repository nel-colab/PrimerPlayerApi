package cl.primerplayer.inicio.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.inicio.api.PanelesUseCase.DatosPanel;
import cl.primerplayer.inicio.api.PanelesUseCase.LadoImagen;
import cl.primerplayer.inicio.api.PanelesUseCase.Panel;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.FilaPanel;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.NuevoPanel;
import cl.primerplayer.inicio.events.ContenidoInicioEnRevision;
import cl.primerplayer.media.api.ArchivosUseCase;
import cl.primerplayer.shared.api.AprobacionRequeridaException;
import cl.primerplayer.shared.api.NadaQueRevisarException;
import cl.primerplayer.shared.api.Revision;
import cl.primerplayer.shared.api.Revision.Estado;
import cl.primerplayer.shared.api.RevisionesRepositorio.FilaRevision;
import cl.primerplayer.shared.api.Rol;
import cl.primerplayer.shared.api.UsuarioActual;
import cl.primerplayer.shared.api.ValidacionException;
import tools.jackson.databind.json.JsonMapper;

/** Flujo de aprobación común a banners y paneles, probado con paneles. */
class ContenidoInicioServiceTest {

    static final Instant AHORA = Instant.parse("2026-11-30T15:00:00Z");
    static final UUID IMAGEN = UUID.randomUUID();
    static final DatosPanel DATOS = new DatosPanel(" Figuras ", "/catalogo/figuras", IMAGEN, null, null);
    static final NuevoPanel GUARDADO = new NuevoPanel("Figuras", "/catalogo/figuras", IMAGEN, LadoImagen.DERECHA, 30);
    static final FilaPanel FILA = new FilaPanel(3, "TCG", "/catalogo/tcg", null, LadoImagen.IZQUIERDA, 30);

    final PanelRepositorio repo = mock(PanelRepositorio.class);
    final ArchivosUseCase media = mock(ArchivosUseCase.class);
    final ApplicationEventPublisher eventos = mock(ApplicationEventPublisher.class);
    final JsonMapper json = JsonMapper.builder().build();
    final UsuarioActual disenador = new UsuarioActual(8, "disenador@primerplayer.cl", Set.of(Rol.DISENADOR));
    final PanelesService service =
            new PanelesService(repo, media, Clock.fixed(AHORA, ZoneOffset.UTC), eventos, json);

    @BeforeEach
    void preparar() {
        when(media.esImagenPublica(IMAGEN)).thenReturn(true);
        when(media.urlsPublicas(any())).thenReturn(Map.of(IMAGEN, "https://cdn/x.webp"));
        when(repo.porId(3)).thenReturn(Optional.of(FILA));
        when(repo.siguienteOrden()).thenReturn(30);
        when(repo.crear(any())).thenReturn(3L);
    }

    void estado(Estado estado, NuevoPanel propuesta) {
        Revision r = new Revision(estado, propuesta != null, 8L, AHORA, null, null, null);
        FilaRevision fila = new FilaRevision(r, propuesta == null ? null : json.writeValueAsString(propuesta));
        when(repo.bloquearRevision(3)).thenReturn(Optional.of(fila));
        when(repo.revisiones(List.of(3L))).thenReturn(Map.of(3L, fila));
    }

    ContenidoInicioEnRevision aviso() {
        ArgumentCaptor<Object> c = ArgumentCaptor.forClass(Object.class);
        verify(eventos).publishEvent(c.capture());
        return (ContenidoInicioEnRevision) c.getValue();
    }

    @Test
    void loQueCreaUnDisenadorQuedaPendienteYAvisa() {
        service.crear(DATOS, disenador);

        verify(repo).crear(GUARDADO);
        verify(repo).marcarPendiente(3, 8, AHORA);
        assertThat(aviso()).isEqualTo(new ContenidoInicioEnRevision("panel", 3, "Figuras", true, 8L, AHORA));
    }

    @Test
    void editarUnoAprobadoDejaUnaPropuestaSinTocarLoPublicado() {
        estado(Estado.APROBADO, null);

        service.actualizar(3, DATOS, disenador);

        verify(repo).proponer(3, json.writeValueAsString(GUARDADO), 8, AHORA);
        verify(repo, never()).actualizar(anyLong(), any(), any());
        assertThat(aviso()).isEqualTo(new ContenidoInicioEnRevision("panel", 3, "Figuras", false, 8L, AHORA));
    }

    @Test
    void editarUnoSinAprobarLoCambiaYVuelveAQuedarPendiente() {
        estado(Estado.RECHAZADO, null);

        service.actualizar(3, DATOS, disenador);

        verify(repo).actualizar(3, GUARDADO, AHORA);
        verify(repo).marcarPendiente(3, 8, AHORA);
        verify(repo, never()).proponer(anyLong(), anyString(), anyLong(), any());
    }

    @Test
    void elDisenadorSoloEliminaLoQueNoSeHaAprobado() {
        estado(Estado.APROBADO, null);
        assertThatThrownBy(() -> service.eliminar(3, disenador)).isInstanceOf(AprobacionRequeridaException.class)
                .hasMessageContaining("eliminar un panel publicado");
        verify(repo, never()).eliminar(3);

        estado(Estado.PENDIENTE, null);
        when(repo.eliminar(3)).thenReturn(1);
        service.eliminar(3, disenador);
        verify(repo).eliminar(3);
    }

    @Test
    void laPropuestaSeEntregaConSuImagenYSinRevisionPropia() {
        estado(Estado.APROBADO, GUARDADO);
        when(repo.todos()).thenReturn(List.of(FILA));

        Panel p = service.todos().getFirst();

        assertThat(p.imagenUrl()).isNull();
        assertThat(p.revision().cambiosPropuestos()).isTrue();
        assertThat(p.propuesta()).isEqualTo(new Panel(3, "Figuras", "/catalogo/figuras", IMAGEN, "https://cdn/x.webp",
                LadoImagen.DERECHA, 30, null, null));
    }

    @Test
    void aprobarAplicaLaPropuestaYLaValidaDeNuevo() {
        estado(Estado.APROBADO, GUARDADO);

        service.aprobar(3, 1);

        verify(repo).actualizar(3, GUARDADO, AHORA);
        verify(repo).aprobar(3, 1, AHORA);
        verifyNoInteractions(eventos);
    }

    @Test
    void noSeApruebaUnaPropuestaCuyaImagenYaNoExiste() {
        estado(Estado.APROBADO, GUARDADO);
        when(media.esImagenPublica(IMAGEN)).thenReturn(false);

        assertThatThrownBy(() -> service.aprobar(3, 1)).isInstanceOf(ValidacionException.class);

        verify(repo, never()).aprobar(anyLong(), anyLong(), any());
    }

    @Test
    void rechazarGuardaElMotivoSinAplicarNada() {
        estado(Estado.PENDIENTE, null);

        service.rechazar(3, " Muy oscuro ", 1);

        verify(repo).rechazar(eq(3L), eq("Muy oscuro"), eq(1L), eq(AHORA));
        verify(repo, never()).actualizar(anyLong(), any(), any());
    }

    @Test
    void sinNadaPorRevisarNoSeApruebaNiRechaza() {
        estado(Estado.APROBADO, null);

        assertThatThrownBy(() -> service.aprobar(3, 1)).isInstanceOf(NadaQueRevisarException.class);
        assertThatThrownBy(() -> service.rechazar(3, "x", 1)).isInstanceOf(NadaQueRevisarException.class);
    }

    /** El flujo vive en la clase base: si un servicio olvida abrir la transacción, el lock de altas no protege nada. */
    @ParameterizedTest
    @ValueSource(classes = {BannersService.class, PanelesService.class})
    void cadaOperacionPublicaAbreSuTransaccion(Class<?> servicio) {
        List<Method> publicos = Arrays.stream(servicio.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()) && !m.isBridge()).toList();

        assertThat(publicos).hasSize(8).allSatisfy(m -> assertThat(m.getAnnotation(Transactional.class))
                .as(m.getName()).isNotNull()
                .extracting(Transactional::readOnly)
                .isEqualTo(List.of("vigentes", "publicados", "todos", "porRevisar").contains(m.getName())));
    }
}
