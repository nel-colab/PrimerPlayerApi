package cl.primerplayer.inicio.application;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.inicio.api.BannersUseCase;
import cl.primerplayer.inicio.api.LimiteBannersException;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio.FilaBanner;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio.NuevoBanner;
import cl.primerplayer.media.api.ArchivosUseCase;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.ValidacionException;

/**
 * Banners del carrusel del inicio. Reglas: máximo {@value BannersUseCase#MAX_BANNERS} en total, imagen pública
 * subida a media, ruta interna opcional ({@code /…}, nunca a otro sitio) y término posterior al inicio.
 */
@Service
class BannersService implements BannersUseCase {

    static final int MAX_TITULO = 80;
    static final int MAX_ORDEN = 9999;

    private final BannerRepositorio repo;
    private final ArchivosUseCase media;
    private final Clock clock;

    BannersService(BannerRepositorio repo, ArchivosUseCase media, Clock clock) {
        this.repo = repo;
        this.media = media;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Banner> vigentes() {
        return conImagenes(repo.vigentes(clock.instant()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Banner> todos() {
        return conImagenes(repo.todos());
    }

    @Override
    @Transactional
    public Banner crear(DatosBanner datos) {
        validar(datos);
        repo.bloquearAltas();
        if (repo.contar() >= MAX_BANNERS) {
            throw new LimiteBannersException();
        }
        int orden = datos.orden() == null ? repo.siguienteOrden() : orden(datos.orden());
        long id = repo.crear(nuevo(datos, orden));
        return banner(id);
    }

    @Override
    @Transactional
    public Banner actualizar(long id, DatosBanner datos) {
        FilaBanner antes = fila(id);
        validar(datos);
        int orden = datos.orden() == null ? antes.orden() : orden(datos.orden());
        repo.actualizar(id, nuevo(datos, orden), clock.instant());
        return banner(id);
    }

    @Override
    @Transactional
    public void eliminar(long id) {
        if (repo.eliminar(id) == 0) {
            throw new RecursoNoEncontradoException("El banner no existe.");
        }
    }

    // ---------- reglas ----------

    private void validar(DatosBanner d) {
        titulo(d.titulo());
        if (d.imagenId() == null || !media.esImagenPublica(d.imagenId())) {
            throw new ValidacionException("imagenId", "Sube una imagen para el banner.");
        }
        url(d.url());
        if (d.inicio() == null) {
            throw new ValidacionException("inicio", "Indica desde cuándo se muestra el banner.");
        }
        if (d.termino() == null) {
            throw new ValidacionException("termino", "Indica hasta cuándo se muestra el banner.");
        }
        if (!d.termino().isAfter(d.inicio())) {
            throw new ValidacionException("termino", "El término debe ser posterior al inicio.");
        }
    }

    static String titulo(String titulo) {
        String t = titulo == null ? "" : titulo.strip().replaceAll("\\s+", " ");
        if (t.isEmpty() || t.length() > MAX_TITULO) {
            throw new ValidacionException("titulo", "El nombre es obligatorio (máx. " + MAX_TITULO + " caracteres).");
        }
        return t;
    }

    /** Ruta interna de la tienda ({@link RutasInternas}). Vacía = el banner no es clicable. */
    static String url(String url) {
        return RutasInternas.normalizar(url);
    }

    private static int orden(int orden) {
        if (orden < 0 || orden > MAX_ORDEN) {
            throw new ValidacionException("orden", "El orden debe estar entre 0 y " + MAX_ORDEN + ".");
        }
        return orden;
    }

    private static NuevoBanner nuevo(DatosBanner d, int orden) {
        return new NuevoBanner(titulo(d.titulo()), d.imagenId(), url(d.url()), d.inicio(), d.termino(), orden);
    }

    private FilaBanner fila(long id) {
        return repo.porId(id).orElseThrow(() -> new RecursoNoEncontradoException("El banner no existe."));
    }

    private Banner banner(long id) {
        return conImagenes(List.of(fila(id))).getFirst();
    }

    /** URLs públicas de todas las imágenes con una sola consulta a media. */
    private List<Banner> conImagenes(List<FilaBanner> filas) {
        Map<UUID, String> urls = media.urlsPublicas(filas.stream().map(FilaBanner::imagenId).distinct().toList());
        return filas.stream()
                .map(f -> new Banner(f.id(), f.titulo(), f.imagenId(), urls.get(f.imagenId()), f.url(), f.inicio(),
                        f.termino(), f.orden()))
                .toList();
    }
}
