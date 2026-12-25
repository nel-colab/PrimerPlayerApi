package cl.primerplayer.inicio.application;

import java.time.Clock;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.inicio.api.BannersUseCase;
import cl.primerplayer.inicio.api.BannersUseCase.Banner;
import cl.primerplayer.inicio.api.BannersUseCase.DatosBanner;
import cl.primerplayer.inicio.api.LimiteBannersException;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio.FilaBanner;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio.NuevoBanner;
import cl.primerplayer.media.api.ArchivosUseCase;
import cl.primerplayer.shared.api.Revision;
import cl.primerplayer.shared.api.UsuarioActual;
import cl.primerplayer.shared.api.ValidacionException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Banners del carrusel del inicio. Reglas: máximo {@value BannersUseCase#MAX_BANNERS} en total, imagen pública
 * subida a media, ruta interna opcional ({@code /…}, nunca a otro sitio) y término posterior al inicio. El flujo de
 * aprobación está en {@link ContenidoInicioService}.
 */
@Service
class BannersService extends ContenidoInicioService<DatosBanner, NuevoBanner, FilaBanner, Banner>
        implements BannersUseCase {

    static final int MAX_TITULO = 80;

    private final BannerRepositorio repo;
    private final Clock clock;

    BannersService(BannerRepositorio repo, ArchivosUseCase media, Clock clock, ApplicationEventPublisher eventos,
                   JsonMapper json) {
        super(repo, media, clock, eventos, json, NuevoBanner.class, "banner");
        this.repo = repo;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Banner> vigentes() {
        return listarPublicos(repo.vigentes(clock.instant()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Banner> todos() {
        return listarTodos();
    }

    @Override
    @Transactional(readOnly = true)
    public long porRevisar() {
        return repo.porRevisar();
    }

    @Override
    @Transactional
    public Banner crear(DatosBanner datos, UsuarioActual actor) {
        return crearContenido(datos, actor);
    }

    @Override
    @Transactional
    public Banner actualizar(long id, DatosBanner datos, UsuarioActual actor) {
        return actualizarContenido(id, datos, actor);
    }

    @Override
    @Transactional
    public void eliminar(long id, UsuarioActual actor) {
        eliminarContenido(id, actor);
    }

    @Override
    @Transactional
    public Banner aprobar(long id, long adminId) {
        return aprobarContenido(id, adminId);
    }

    @Override
    @Transactional
    public Banner rechazar(long id, String motivo, long adminId) {
        return rechazarContenido(id, motivo, adminId);
    }

    // ---------- reglas ----------

    @Override
    NuevoBanner validar(DatosBanner d, int ordenPorDefecto) {
        String titulo = titulo(d.titulo(), MAX_TITULO, "El nombre");
        imagenPublica(d.imagenId(), "Sube una imagen para el banner.");
        String url = url(d.url());
        if (d.inicio() == null) {
            throw new ValidacionException("inicio", "Indica desde cuándo se muestra el banner.");
        }
        if (d.termino() == null) {
            throw new ValidacionException("termino", "Indica hasta cuándo se muestra el banner.");
        }
        if (!d.termino().isAfter(d.inicio())) {
            throw new ValidacionException("termino", "El término debe ser posterior al inicio.");
        }
        return new NuevoBanner(titulo, d.imagenId(), url, d.inicio(), d.termino(), orden(d.orden(), ordenPorDefecto));
    }

    /** Ruta interna de la tienda ({@link RutasInternas}). Vacía = el banner no es clicable. */
    static String url(String url) {
        return RutasInternas.normalizar(url);
    }

    @Override
    void comprobarCupo(long usados) {
        if (usados >= MAX_BANNERS) {
            throw new LimiteBannersException();
        }
    }

    // ---------- conversiones ----------

    @Override
    Integer ordenPedido(DatosBanner d) {
        return d.orden();
    }

    @Override
    DatosBanner datosDe(NuevoBanner p) {
        return new DatosBanner(p.titulo(), p.imagenId(), p.url(), p.inicio(), p.termino(), p.orden());
    }

    @Override
    NuevoBanner conOrden(NuevoBanner b, int orden) {
        return new NuevoBanner(b.titulo(), b.imagenId(), b.url(), b.inicio(), b.termino(), orden);
    }

    @Override
    Banner contenido(FilaBanner f, String imagenUrl, Revision revision, Banner propuesta) {
        return new Banner(f.id(), f.titulo(), f.imagenId(), imagenUrl, f.url(), f.inicio(), f.termino(), f.orden(),
                revision, propuesta);
    }

    @Override
    Banner propuesta(long id, NuevoBanner p, String imagenUrl) {
        return new Banner(id, p.titulo(), p.imagenId(), imagenUrl, p.url(), p.inicio(), p.termino(), p.orden(), null,
                null);
    }
}
