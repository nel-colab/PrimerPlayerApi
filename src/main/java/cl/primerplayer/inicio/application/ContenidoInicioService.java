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

import cl.primerplayer.inicio.application.port.out.ContenidoInicioRepositorio;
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
 * Flujo común de los contenidos del inicio (banners y paneles): cupo, orden, aprobación e imágenes. Lo que crea o
 * cambia un DISENADOR espera la aprobación de un ADMIN (ver {@link Revision}).
 *
 * <p>Las transacciones las abre cada servicio en sus métodos públicos, que son los que Spring intercepta; aquí no hay
 * {@code @Transactional} porque en métodos genéricos heredados la anotación podría no aplicarse.
 *
 * @param <D> datos que llegan del mantenedor
 * @param <N> datos validados, listos para guardar (también es el formato de la propuesta en la base)
 * @param <F> fila guardada
 * @param <C> contenido que se entrega
 */
abstract class ContenidoInicioService<D, N extends ContenidoInicioRepositorio.Datos,
        F extends ContenidoInicioRepositorio.Fila, C> {

    static final int MAX_ORDEN = 9999;

    private final ContenidoInicioRepositorio<N, F> repo;
    private final ArchivosUseCase media;
    private final Clock clock;
    private final ApplicationEventPublisher eventos;
    private final JsonMapper json;
    private final Class<N> tipoDatos;
    private final String nombre;

    /** @param nombre cómo se llama en los mensajes y en el evento de revisión: {@code banner} o {@code panel} */
    ContenidoInicioService(ContenidoInicioRepositorio<N, F> repo, ArchivosUseCase media, Clock clock,
                           ApplicationEventPublisher eventos, JsonMapper json, Class<N> tipoDatos, String nombre) {
        this.repo = repo;
        this.media = media;
        this.clock = clock;
        this.eventos = eventos;
        this.json = json;
        this.tipoDatos = tipoDatos;
        this.nombre = nombre;
    }

    // ---------- lo propio de cada contenido ----------

    /** Valida y normaliza. @param ordenPorDefecto el que se usa si los datos no traen orden */
    abstract N validar(D datos, int ordenPorDefecto);

    /** Los datos guardados en una propuesta, para validarlos de nuevo al aprobarla. */
    abstract D datosDe(N propuesta);

    /** @return {@code null} si no viene: al crear va al final y al editar se mantiene */
    abstract Integer ordenPedido(D datos);

    abstract N conOrden(N datos, int orden);

    /** Lanza la excepción de límite si ya no cabe otro. */
    abstract void comprobarCupo(long usados);

    abstract C contenido(F fila, String imagenUrl, Revision revision, C propuesta);

    abstract C propuesta(long id, N datos, String imagenUrl);

    // ---------- flujo ----------

    final List<C> listarPublicos(List<F> filas) {
        return conImagenes(filas, Map.of());
    }

    final List<C> listarTodos() {
        List<F> filas = repo.todos();
        return conImagenes(filas, repo.revisiones(filas.stream().map(F::id).toList()));
    }

    final C crearContenido(D datos, UsuarioActual actor) {
        N nuevo = validar(datos, 0);
        repo.bloquearAltas();
        comprobarCupo(repo.contar());
        if (ordenPedido(datos) == null) {
            nuevo = conOrden(nuevo, repo.siguienteOrden());
        }
        long id = repo.crear(nuevo);
        if (Revision.requiereAprobacion(actor, false)) {
            Instant ahora = clock.instant();
            repo.marcarPendiente(id, actor.id(), ahora);
            avisar(id, nuevo.titulo(), true, actor, ahora);
        }
        return uno(id);
    }

    final C actualizarContenido(long id, D datos, UsuarioActual actor) {
        FilaRevision rev = revision(id);
        N nuevo = validar(datos, fila(id).orden());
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
        return uno(id);
    }

    final void eliminarContenido(long id, UsuarioActual actor) {
        if (Revision.requiereAprobacion(actor, false)
                && revision(id).revision().estado() == Revision.Estado.APROBADO) {
            throw new AprobacionRequeridaException("Solo un administrador puede eliminar un " + nombre + " publicado.");
        }
        if (repo.eliminar(id) == 0) {
            throw noExiste();
        }
    }

    final C aprobarContenido(long id, long adminId) {
        FilaRevision rev = revision(id);
        if (!rev.revision().porRevisar()) {
            throw new NadaQueRevisarException();
        }
        Instant ahora = clock.instant();
        if (rev.propuestaJson() != null) {
            repo.actualizar(id, validar(datosDe(leer(rev.propuestaJson())), 0), ahora);
        }
        repo.aprobar(id, adminId, ahora);
        return uno(id);
    }

    final C rechazarContenido(long id, String motivo, long adminId) {
        String m = Revision.motivo(motivo);
        if (!revision(id).revision().porRevisar()) {
            throw new NadaQueRevisarException();
        }
        repo.rechazar(id, m, adminId, clock.instant());
        return uno(id);
    }

    // ---------- reglas comunes ----------

    /** Sin espacios sobrantes, obligatorio y de largo acotado. @param etiqueta cómo lo llama el formulario */
    static String titulo(String titulo, int maximo, String etiqueta) {
        String t = titulo == null ? "" : titulo.strip().replaceAll("\\s+", " ");
        if (t.isEmpty() || t.length() > maximo) {
            throw new ValidacionException("titulo", etiqueta + " es obligatorio (máx. " + maximo + " caracteres).");
        }
        return t;
    }

    static int orden(Integer orden, int porDefecto) {
        if (orden == null) {
            return porDefecto;
        }
        if (orden < 0 || orden > MAX_ORDEN) {
            throw new ValidacionException("orden", "El orden debe estar entre 0 y " + MAX_ORDEN + ".");
        }
        return orden;
    }

    final void imagenPublica(UUID imagenId, String mensaje) {
        if (imagenId == null || !media.esImagenPublica(imagenId)) {
            throw new ValidacionException("imagenId", mensaje);
        }
    }

    // ---------- apoyo ----------

    private void avisar(long id, String titulo, boolean nuevo, UsuarioActual actor, Instant ahora) {
        eventos.publishEvent(new ContenidoInicioEnRevision(nombre, id, titulo, nuevo, actor.id(), ahora));
    }

    /** Bloquea la fila: dos revisiones o una revisión y una edición no se pisan. */
    private FilaRevision revision(long id) {
        return repo.bloquearRevision(id).orElseThrow(this::noExiste);
    }

    private F fila(long id) {
        return repo.porId(id).orElseThrow(this::noExiste);
    }

    private RecursoNoEncontradoException noExiste() {
        return new RecursoNoEncontradoException("El " + nombre + " no existe.");
    }

    private N leer(String propuestaJson) {
        return json.readValue(propuestaJson, tipoDatos);
    }

    private C uno(long id) {
        return conImagenes(List.of(fila(id)), repo.revisiones(List.of(id))).getFirst();
    }

    /** URLs públicas de todas las imágenes (también las de las propuestas) con una sola consulta a media. */
    private List<C> conImagenes(List<F> filas, Map<Long, FilaRevision> revisiones) {
        Map<Long, N> propuestas = new HashMap<>();
        revisiones.forEach((id, r) -> {
            if (r.propuestaJson() != null) {
                propuestas.put(id, leer(r.propuestaJson()));
            }
        });
        List<UUID> ids = Stream.concat(filas.stream().map(F::imagenId), propuestas.values().stream().map(N::imagenId))
                .filter(Objects::nonNull).distinct().toList();
        Map<UUID, String> urls = media.urlsPublicas(ids);
        return filas.stream().map(f -> {
            FilaRevision r = revisiones.get(f.id());
            N p = propuestas.get(f.id());
            return contenido(f, url(urls, f.imagenId()), r == null ? Revision.aprobada() : r.revision(),
                    p == null ? null : propuesta(f.id(), p, url(urls, p.imagenId())));
        }).toList();
    }

    private static String url(Map<UUID, String> urls, UUID imagenId) {
        return imagenId == null ? null : urls.get(imagenId);
    }
}
