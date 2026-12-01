package cl.primerplayer.inicio.application;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.inicio.api.LimitePanelesException;
import cl.primerplayer.inicio.api.PanelesUseCase;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.FilaPanel;
import cl.primerplayer.inicio.application.port.out.PanelRepositorio.NuevoPanel;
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
 * Paneles de categoría del inicio. Reglas: máximo {@value PanelesUseCase#MAX_PANELES}, título obligatorio, ruta
 * interna obligatoria, imagen opcional (pública, subida a media) y lado derecha por defecto. Lo que crea o cambia un
 * DISENADOR espera la aprobación de un ADMIN (ver {@link Revision}).
 */
@Service
class PanelesService implements PanelesUseCase {

    static final int MAX_TITULO = 60;
    static final int MAX_ORDEN = 9999;

    private final PanelRepositorio repo;
    private final ArchivosUseCase media;
    private final Clock clock;
    private final ApplicationEventPublisher eventos;
    private final JsonMapper json;

    PanelesService(PanelRepositorio repo, ArchivosUseCase media, Clock clock, ApplicationEventPublisher eventos,
                   JsonMapper json) {
        this.repo = repo;
        this.media = media;
        this.clock = clock;
        this.eventos = eventos;
        this.json = json;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Panel> publicados() {
        return conImagenes(repo.publicados(), Map.of());
    }

    @Override
    @Transactional(readOnly = true)
    public List<Panel> todos() {
        List<FilaPanel> filas = repo.todos();
        return conImagenes(filas, repo.revisiones(filas.stream().map(FilaPanel::id).toList()));
    }

    @Override
    @Transactional(readOnly = true)
    public long porRevisar() {
        return repo.porRevisar();
    }

    @Override
    @Transactional
    public Panel crear(DatosPanel datos, UsuarioActual actor) {
        NuevoPanel validado = validar(datos, null);
        repo.bloquearAltas();
        if (repo.contar() >= MAX_PANELES) {
            throw new LimitePanelesException();
        }
        int orden = datos.orden() == null ? repo.siguienteOrden() : validado.orden();
        long id = repo.crear(new NuevoPanel(validado.titulo(), validado.url(), validado.imagenId(), validado.lado(),
                orden));
        if (Revision.requiereAprobacion(actor, false)) {
            Instant ahora = clock.instant();
            repo.marcarPendiente(id, actor.id(), ahora);
            avisar(id, validado.titulo(), true, actor, ahora);
        }
        return panel(id);
    }

    @Override
    @Transactional
    public Panel actualizar(long id, DatosPanel datos, UsuarioActual actor) {
        FilaRevision rev = revision(id);
        FilaPanel antes = fila(id);
        NuevoPanel nuevo = validar(datos, antes.orden());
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
        return panel(id);
    }

    @Override
    @Transactional
    public void eliminar(long id, UsuarioActual actor) {
        if (Revision.requiereAprobacion(actor, false)
                && revision(id).revision().estado() == Revision.Estado.APROBADO) {
            throw new AprobacionRequeridaException("Solo un administrador puede eliminar un panel publicado.");
        }
        if (repo.eliminar(id) == 0) {
            throw noExiste();
        }
    }

    @Override
    @Transactional
    public Panel aprobar(long id, long adminId) {
        FilaRevision rev = revision(id);
        if (!rev.revision().porRevisar()) {
            throw new NadaQueRevisarException();
        }
        Instant ahora = clock.instant();
        if (rev.propuestaJson() != null) {
            NuevoPanel p = json.readValue(rev.propuestaJson(), NuevoPanel.class);
            repo.actualizar(id, validar(new DatosPanel(p.titulo(), p.url(), p.imagenId(), p.lado(), p.orden()), null),
                    ahora);
        }
        repo.aprobar(id, adminId, ahora);
        return panel(id);
    }

    @Override
    @Transactional
    public Panel rechazar(long id, String motivo, long adminId) {
        String m = Revision.motivo(motivo);
        if (!revision(id).revision().porRevisar()) {
            throw new NadaQueRevisarException();
        }
        repo.rechazar(id, m, adminId, clock.instant());
        return panel(id);
    }

    // ---------- reglas ----------

    /** @param ordenActual orden si no viene uno ({@code null} al crear: se calcula después del lock) */
    private NuevoPanel validar(DatosPanel d, Integer ordenActual) {
        String titulo = titulo(d.titulo());
        String url = RutasInternas.normalizar(d.url());
        if (url == null) {
            throw new ValidacionException("url", "Indica a qué página de la tienda lleva el panel, p. ej. /catalogo/tcg.");
        }
        if (d.imagenId() != null && !media.esImagenPublica(d.imagenId())) {
            throw new ValidacionException("imagenId", "La imagen no existe. Súbela de nuevo.");
        }
        int orden = d.orden() == null ? Objects.requireNonNullElse(ordenActual, 0) : orden(d.orden());
        LadoImagen lado = d.lado() == null ? LadoImagen.DERECHA : d.lado();
        return new NuevoPanel(titulo, url, d.imagenId(), lado, orden);
    }

    static String titulo(String titulo) {
        String t = titulo == null ? "" : titulo.strip().replaceAll("\\s+", " ");
        if (t.isEmpty() || t.length() > MAX_TITULO) {
            throw new ValidacionException("titulo", "El título es obligatorio (máx. " + MAX_TITULO + " caracteres).");
        }
        return t;
    }

    private static int orden(int orden) {
        if (orden < 0 || orden > MAX_ORDEN) {
            throw new ValidacionException("orden", "El orden debe estar entre 0 y " + MAX_ORDEN + ".");
        }
        return orden;
    }

    private void avisar(long id, String titulo, boolean nuevo, UsuarioActual actor, Instant ahora) {
        eventos.publishEvent(new ContenidoInicioEnRevision("panel", id, titulo, nuevo, actor.id(), ahora));
    }

    /** Bloquea la fila: dos revisiones o una revisión y una edición no se pisan. */
    private FilaRevision revision(long id) {
        return repo.bloquearRevision(id).orElseThrow(PanelesService::noExiste);
    }

    private FilaPanel fila(long id) {
        return repo.porId(id).orElseThrow(PanelesService::noExiste);
    }

    private static RecursoNoEncontradoException noExiste() {
        return new RecursoNoEncontradoException("El panel no existe.");
    }

    private Panel panel(long id) {
        return conImagenes(List.of(fila(id)), repo.revisiones(List.of(id))).getFirst();
    }

    /** URLs públicas de todas las imágenes (también las de las propuestas) con una sola consulta a media. */
    private List<Panel> conImagenes(List<FilaPanel> filas, Map<Long, FilaRevision> revisiones) {
        Map<Long, NuevoPanel> propuestas = new HashMap<>();
        revisiones.forEach((id, r) -> {
            if (r.propuestaJson() != null) {
                propuestas.put(id, json.readValue(r.propuestaJson(), NuevoPanel.class));
            }
        });
        List<UUID> ids = Stream.concat(filas.stream().map(FilaPanel::imagenId),
                propuestas.values().stream().map(NuevoPanel::imagenId)).filter(Objects::nonNull).distinct().toList();
        Map<UUID, String> urls = media.urlsPublicas(ids);
        return filas.stream().map(f -> {
            FilaRevision r = revisiones.get(f.id());
            NuevoPanel p = propuestas.get(f.id());
            Panel propuesta = p == null ? null : new Panel(f.id(), p.titulo(), p.url(), p.imagenId(),
                    p.imagenId() == null ? null : urls.get(p.imagenId()), p.lado(), p.orden(), null, null);
            return new Panel(f.id(), f.titulo(), f.url(), f.imagenId(),
                    f.imagenId() == null ? null : urls.get(f.imagenId()), f.lado(), f.orden(),
                    r == null ? Revision.aprobada() : r.revision(), propuesta);
        }).toList();
    }
}
