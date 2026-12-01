package cl.primerplayer.inicio.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.inicio.api.BannersUseCase;
import cl.primerplayer.inicio.api.LimiteBannersException;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio.FilaBanner;
import cl.primerplayer.inicio.application.port.out.BannerRepositorio.NuevoBanner;
import cl.primerplayer.inicio.events.ContenidoInicioEnRevision;
import cl.primerplayer.media.api.ArchivosUseCase;
import cl.primerplayer.shared.api.AprobacionRequeridaException;
import cl.primerplayer.shared.api.NadaQueRevisarException;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.Revision;
import cl.primerplayer.shared.api.RevisionesRepositorio.FilaRevision;
import cl.primerplayer.shared.api.UsuarioActual;
import cl.primerplayer.shared.api.ValidacionException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Banners del carrusel del inicio. Reglas: máximo {@value BannersUseCase#MAX_BANNERS} en total, imagen pública
 * subida a media, ruta interna opcional ({@code /…}, nunca a otro sitio) y término posterior al inicio. Lo que crea o
 * cambia un DISENADOR espera la aprobación de un ADMIN (ver {@link Revision}).
 */
@Service
class BannersService implements BannersUseCase {

    static final int MAX_TITULO = 80;
    static final int MAX_ORDEN = 9999;

    private final BannerRepositorio repo;
    private final ArchivosUseCase media;
    private final Clock clock;
    private final ApplicationEventPublisher eventos;
    private final JsonMapper json;

    BannersService(BannerRepositorio repo, ArchivosUseCase media, Clock clock, ApplicationEventPublisher eventos,
                   JsonMapper json) {
        this.repo = repo;
        this.media = media;
        this.clock = clock;
        this.eventos = eventos;
        this.json = json;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Banner> vigentes() {
        return conImagenes(repo.vigentes(clock.instant()), Map.of());
    }

    @Override
    @Transactional(readOnly = true)
    public List<Banner> todos() {
        List<FilaBanner> filas = repo.todos();
        return conImagenes(filas, repo.revisiones(filas.stream().map(FilaBanner::id).toList()));
    }

    @Override
    @Transactional(readOnly = true)
    public long porRevisar() {
        return repo.porRevisar();
    }

    @Override
    @Transactional
    public Banner crear(DatosBanner datos, UsuarioActual actor) {
        validar(datos);
        repo.bloquearAltas();
        if (repo.contar() >= MAX_BANNERS) {
            throw new LimiteBannersException();
        }
        int orden = datos.orden() == null ? repo.siguienteOrden() : orden(datos.orden());
        NuevoBanner nuevo = nuevo(datos, orden);
        long id = repo.crear(nuevo);
        if (Revision.requiereAprobacion(actor, false)) {
            Instant ahora = clock.instant();
            repo.marcarPendiente(id, actor.id(), ahora);
            avisar(id, nuevo.titulo(), true, actor, ahora);
        }
        return banner(id);
    }

    @Override
    @Transactional
    public Banner actualizar(long id, DatosBanner datos, UsuarioActual actor) {
        FilaRevision rev = revision(id);
        FilaBanner antes = fila(id);
        validar(datos);
        int orden = datos.orden() == null ? antes.orden() : orden(datos.orden());
        NuevoBanner nuevo = nuevo(datos, orden);
        Instant ahora = clock.instant();
        if (!Revision.requiereAprobacion(actor, false)) {
            repo.actualizar(id, nuevo, ahora);
        } else if (rev.revision().estado() == Revision.Estado.APROBADO) {
            repo.proponer(id, json.writeValueAsString(nuevo), actor.id(), ahora);
            avisar(id, nuevo.titulo(), false, actor, ahora);
        } else {
            repo.actualizar(id, nuevo, ahora);
            repo.marcarPendiente(id, actor.id(), ahora);
            avisar(id, nuevo.titulo(), true, actor, ahora);
        }
        return banner(id);
    }

    @Override
    @Transactional
    public void eliminar(long id, UsuarioActual actor) {
        if (Revision.requiereAprobacion(actor, false)
                && revision(id).revision().estado() == Revision.Estado.APROBADO) {
            throw new AprobacionRequeridaException("Solo un administrador puede eliminar un banner publicado.");
        }
        if (repo.eliminar(id) == 0) {
            throw noExiste();
        }
    }

    @Override
    @Transactional
    public Banner aprobar(long id, long adminId) {
        FilaRevision rev = revision(id);
        if (!rev.revision().porRevisar()) {
            throw new NadaQueRevisarException();
        }
        Instant ahora = clock.instant();
        if (rev.propuestaJson() != null) {
            NuevoBanner p = json.readValue(rev.propuestaJson(), NuevoBanner.class);
            validar(new DatosBanner(p.titulo(), p.imagenId(), p.url(), p.inicio(), p.termino(), p.orden()));
            repo.actualizar(id, p, ahora);
        }
        repo.aprobar(id, adminId, ahora);
        return banner(id);
    }

    @Override
    @Transactional
    public Banner rechazar(long id, String motivo, long adminId) {
        String m = Revision.motivo(motivo);
        if (!revision(id).revision().porRevisar()) {
            throw new NadaQueRevisarException();
        }
        repo.rechazar(id, m, adminId, clock.instant());
        return banner(id);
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

    private void avisar(long id, String titulo, boolean nuevo, UsuarioActual actor, Instant ahora) {
        eventos.publishEvent(new ContenidoInicioEnRevision("banner", id, titulo, nuevo, actor.id(), ahora));
    }

    /** Bloquea la fila: dos revisiones o una revisión y una edición no se pisan. */
    private FilaRevision revision(long id) {
        return repo.bloquearRevision(id).orElseThrow(BannersService::noExiste);
    }

    private FilaBanner fila(long id) {
        return repo.porId(id).orElseThrow(BannersService::noExiste);
    }

    private static RecursoNoEncontradoException noExiste() {
        return new RecursoNoEncontradoException("El banner no existe.");
    }

    private Banner banner(long id) {
        return conImagenes(List.of(fila(id)), repo.revisiones(List.of(id))).getFirst();
    }

    /** URLs públicas de todas las imágenes (también las de las propuestas) con una sola consulta a media. */
    private List<Banner> conImagenes(List<FilaBanner> filas, Map<Long, FilaRevision> revisiones) {
        Map<Long, NuevoBanner> propuestas = new java.util.HashMap<>();
        revisiones.forEach((id, r) -> {
            if (r.propuestaJson() != null) {
                propuestas.put(id, json.readValue(r.propuestaJson(), NuevoBanner.class));
            }
        });
        List<UUID> ids = Stream.concat(filas.stream().map(FilaBanner::imagenId),
                propuestas.values().stream().map(NuevoBanner::imagenId)).filter(Objects::nonNull).distinct().toList();
        Map<UUID, String> urls = media.urlsPublicas(ids);
        return filas.stream().map(f -> {
            FilaRevision r = revisiones.get(f.id());
            NuevoBanner p = propuestas.get(f.id());
            Banner propuesta = p == null ? null : new Banner(f.id(), p.titulo(), p.imagenId(), urls.get(p.imagenId()),
                    p.url(), p.inicio(), p.termino(), p.orden(), null, null);
            return new Banner(f.id(), f.titulo(), f.imagenId(), urls.get(f.imagenId()), f.url(), f.inicio(),
                    f.termino(), f.orden(), r == null ? Revision.aprobada() : r.revision(), propuesta);
        }).toList();
    }
}
