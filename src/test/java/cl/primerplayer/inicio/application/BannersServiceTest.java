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
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import cl.primerplayer.inicio.api.BannersUseCase.Banner;
import cl.primerplayer.inicio.api.BannersUseCase.DatosBanner;
import cl.primerplayer.inicio.api.LimiteBannersException;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio.FilaBanner;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio.NuevoBanner;
import cl.primerplayer.media.api.ArchivosUseCase;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.ValidacionException;

class BannersServiceTest {

    static final Instant AHORA = Instant.parse("2026-11-30T15:00:00Z");
    static final Instant INICIO = AHORA.minus(1, ChronoUnit.DAYS);
    static final Instant TERMINO = AHORA.plus(1, ChronoUnit.DAYS);
    static final UUID IMAGEN = UUID.randomUUID();

    final BannerRepositorio repo = mock(BannerRepositorio.class);
    final ArchivosUseCase media = mock(ArchivosUseCase.class);
    final BannersService service = new BannersService(repo, media, Clock.fixed(AHORA, ZoneOffset.UTC),
            mock(org.springframework.context.ApplicationEventPublisher.class), tools.jackson.databind.json.JsonMapper.builder().build());

    @BeforeEach
    void imagenValida() {
        when(repo.bloquearRevision(org.mockito.ArgumentMatchers.anyLong())).thenReturn(Optional.of(
                new cl.primerplayer.shared.api.RevisionesRepositorio.FilaRevision(cl.primerplayer.shared.api.Revision.aprobada(), null)));
        when(media.esImagenPublica(IMAGEN)).thenReturn(true);
        when(media.urlsPublicas(any())).thenReturn(Map.of(IMAGEN, "https://cdn/x.webp"));
    }

    static DatosBanner datos(String titulo, String url, Integer orden) {
        return new DatosBanner(titulo, IMAGEN, url, INICIO, TERMINO, orden);
    }

    static FilaBanner fila(long id, String titulo, String url, int orden) {
        return new FilaBanner(id, titulo, IMAGEN, url, INICIO, TERMINO, orden);
    }

    @Test
    void vigentesUsaElRelojYResuelveLaImagen() {
        when(repo.vigentes(AHORA)).thenReturn(List.of(fila(1, "A", "/eventos", 10)));

        List<Banner> r = service.vigentes();

        assertThat(r).singleElement().satisfies(b -> {
            assertThat(b.imagenUrl()).isEqualTo("https://cdn/x.webp");
            assertThat(b.url()).isEqualTo("/eventos");
        });
    }

    @Test
    void todosConImagenBorradaDevuelveUrlNula() {
        when(repo.todos()).thenReturn(List.of(fila(1, "A", null, 10)));
        when(media.urlsPublicas(any())).thenReturn(Map.of());

        assertThat(service.todos()).singleElement().satisfies(b -> assertThat(b.imagenUrl()).isNull());
    }

    @Test
    void crearNormalizaYPoneAlFinal() {
        when(repo.contar()).thenReturn(2L);
        when(repo.siguienteOrden()).thenReturn(30);
        when(repo.crear(any())).thenReturn(5L);
        when(repo.porId(5)).thenReturn(Optional.of(fila(5, "Preventa Pokémon", "/catalogo/tcg", 30)));

        Banner b = service.crear(datos("  Preventa   Pokémon ", " /catalogo/tcg ", null));

        ArgumentCaptor<NuevoBanner> c = ArgumentCaptor.forClass(NuevoBanner.class);
        var orden = inOrder(repo);
        orden.verify(repo).bloquearAltas();
        orden.verify(repo).contar();
        orden.verify(repo).crear(c.capture());
        assertThat(c.getValue()).isEqualTo(
                new NuevoBanner("Preventa Pokémon", IMAGEN, "/catalogo/tcg", INICIO, TERMINO, 30));
        assertThat(b.id()).isEqualTo(5);
    }

    @Test
    void crearConOrdenExplicitoYSinUrl() {
        when(repo.crear(any())).thenReturn(1L);
        when(repo.porId(1)).thenReturn(Optional.of(fila(1, "A", null, 0)));

        service.crear(datos("A", "  ", 0));

        verify(repo).crear(new NuevoBanner("A", IMAGEN, null, INICIO, TERMINO, 0));
        verify(repo, never()).siguienteOrden();
    }

    @Test
    void crearConSieteFallaConBannerLimit() {
        when(repo.contar()).thenReturn(7L);

        assertThatThrownBy(() -> service.crear(datos("A", null, null)))
                .isInstanceOf(LimiteBannersException.class)
                .satisfies(e -> assertThat(((LimiteBannersException) e).code()).isEqualTo("banner-limit"));
        verify(repo, never()).crear(any());
    }

    @Test
    void actualizarMantieneElOrdenSiNoViene() {
        when(repo.porId(3)).thenReturn(Optional.of(fila(3, "A", null, 40)));

        service.actualizar(3, datos("B", "/eventos", null));

        verify(repo).actualizar(eq(3L), eq(new NuevoBanner("B", IMAGEN, "/eventos", INICIO, TERMINO, 40)), eq(AHORA));
    }

    @Test
    void actualizarInexistente() {
        when(repo.porId(9)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.actualizar(9, datos("A", null, null)))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    void eliminar() {
        when(repo.eliminar(1)).thenReturn(1);
        service.eliminar(1);
        verify(repo).eliminar(1);

        when(repo.eliminar(2)).thenReturn(0);
        assertThatThrownBy(() -> service.eliminar(2)).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://otro.cl", "//otro.cl", "catalogo", "/con espacio", "/a\\b"})
    void urlInvalida(String url) {
        assertThatThrownBy(() -> service.crear(datos("A", url, null)))
                .isInstanceOf(ValidacionException.class)
                .satisfies(e -> assertThat(((ValidacionException) e).errores().getFirst().field()).isEqualTo("url"));
        verify(repo, never()).crear(any());
    }

    @Test
    void urlDemasiadoLarga() {
        assertThatThrownBy(() -> BannersService.url("/" + "a".repeat(300))).isInstanceOf(ValidacionException.class);
        assertThat(BannersService.url("/" + "a".repeat(299))).hasSize(300);
    }

    @Test
    void validacionesDeCampos() {
        assertCampo(new DatosBanner(" ", IMAGEN, null, INICIO, TERMINO, null), "titulo");
        assertCampo(new DatosBanner("x".repeat(81), IMAGEN, null, INICIO, TERMINO, null), "titulo");
        assertCampo(new DatosBanner("A", null, null, INICIO, TERMINO, null), "imagenId");
        assertCampo(new DatosBanner("A", UUID.randomUUID(), null, INICIO, TERMINO, null), "imagenId");
        assertCampo(new DatosBanner("A", IMAGEN, null, null, TERMINO, null), "inicio");
        assertCampo(new DatosBanner("A", IMAGEN, null, INICIO, null, null), "termino");
        assertCampo(new DatosBanner("A", IMAGEN, null, TERMINO, INICIO, null), "termino");
        assertCampo(new DatosBanner("A", IMAGEN, null, INICIO, INICIO, null), "termino");
        assertCampo(new DatosBanner("A", IMAGEN, null, INICIO, TERMINO, -1), "orden");
        assertCampo(new DatosBanner("A", IMAGEN, null, INICIO, TERMINO, 10_000), "orden");
        verify(repo, never()).crear(any());
        verify(repo, never()).actualizar(anyLong(), any(), any());
    }

    private void assertCampo(DatosBanner d, String campo) {
        assertThatThrownBy(() -> service.crear(d))
                .isInstanceOf(ValidacionException.class)
                .satisfies(e -> assertThat(((ValidacionException) e).errores().getFirst().field()).isEqualTo(campo));
    }
}
