package cl.primerplayer.eventos.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.eventos.api.AdministrarEventosUseCase;
import cl.primerplayer.eventos.api.ConsultarEventosUseCase;
import cl.primerplayer.eventos.api.DatosEvento;
import cl.primerplayer.eventos.api.EventoVista;
import cl.primerplayer.eventos.application.port.out.EventoRepositorio;
import cl.primerplayer.eventos.domain.Bloque;
import cl.primerplayer.eventos.domain.Evento;
import cl.primerplayer.eventos.events.EventoEnRevision;
import cl.primerplayer.shared.api.AprobacionRequeridaException;
import cl.primerplayer.shared.api.ConflictoVersionException;
import cl.primerplayer.shared.api.NadaQueRevisarException;
import cl.primerplayer.shared.api.Pagina;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.Revision;
import cl.primerplayer.shared.api.RevisionesRepositorio.FilaRevision;
import cl.primerplayer.shared.api.Rol;
import cl.primerplayer.shared.api.UsuarioActual;
import cl.primerplayer.shared.api.ValidacionException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Mantenedor y consultas de eventos. Lo que crea o cambia un DISENADOR (sin ser VENDEDOR ni ADMIN) espera la
 * aprobación de un ADMIN: un alta queda PENDIENTE y sin publicar (la base lo exige); un cambio sobre uno aprobado queda
 * como propuesta en JSON y sigue rigiendo lo aprobado.
 */
@Service
class EventosService implements AdministrarEventosUseCase, ConsultarEventosUseCase {

    static final Duration MAX_RANGO_AGENDA = Duration.ofDays(92);

    private final EventoRepositorio eventos;
    private final Agenda agenda;
    private final Clock clock;
    private final ApplicationEventPublisher publicador;
    private final JsonMapper json;

    EventosService(EventoRepositorio eventos, Agenda agenda, Clock clock, ApplicationEventPublisher publicador,
                   JsonMapper json) {
        this.eventos = eventos;
        this.agenda = agenda;
        this.clock = clock;
        this.publicador = publicador;
        this.json = json;
    }

    // ---------- comandos ----------

    @Override
    @Transactional
    public EventoVista crear(DatosEvento datos, UsuarioActual actor) {
        boolean revisar = requiereAprobacion(actor);
        agenda.bloquear();
        Instant ahora = clock.instant();
        Evento nuevo = Evento.crear(revisar ? Eventos.conPublicado(datos, false) : datos, ahora);
        agenda.exigirLibre(nuevo, null);
        Evento guardado = eventos.guardarNuevo(nuevo);
        if (revisar) {
            eventos.marcarPendiente(guardado.id(), actor.id(), ahora);
            avisar(guardado, true, actor, ahora);
        }
        return vistaAdmin(guardado);
    }

    @Override
    @Transactional
    public EventoVista actualizar(long id, int versionEsperada, DatosEvento datos, UsuarioActual actor) {
        agenda.bloquear();
        FilaRevision rev = revision(id);
        Evento actual = activo(id);
        if (actual.version() != versionEsperada) {
            throw new ConflictoVersionException();
        }
        boolean aprobado = rev.revision().estado() == Revision.Estado.APROBADO;
        Instant ahora = clock.instant();
        // Lo que nunca se aprobó no se publica al editarlo: se publica al aprobarlo
        DatosEvento d = aprobado ? datos : Eventos.conPublicado(datos, false);
        Evento cambiado = actual.actualizar(d, actor.rol(), ahora);
        agenda.exigirLibre(cambiado, id);
        if (requiereAprobacion(actor) && aprobado) {
            eventos.proponer(id, json.writeValueAsString(cambiado.datos()), actor.id(), ahora);
            avisar(cambiado, false, actor, ahora);
            return vistaAdmin(actual);
        }
        Evento guardado = eventos.actualizar(cambiado, versionEsperada);
        if (requiereAprobacion(actor)) {
            eventos.marcarPendiente(id, actor.id(), ahora);
            avisar(guardado, true, actor, ahora);
        }
        return vistaAdmin(guardado);
    }

    @Override
    @Transactional
    public EventoVista cambiarPublicacion(long id, boolean publicado) {
        FilaRevision rev = revision(id);
        if (publicado && rev.revision().estado() != Revision.Estado.APROBADO) {
            throw new AprobacionRequeridaException("Este evento espera aprobación: apruébalo para publicarlo.");
        }
        Evento actual = activo(id);
        return vistaAdmin(eventos.actualizar(actual.conPublicacion(publicado, clock.instant()), actual.version()));
    }

    /**
     * TODO(pregunta-abierta): al eliminar un evento con cupos vendidos, ¿se anulan las inscripciones y se
     * reembolsa? Hoy solo se oculta (borrado lógico); las inscripciones quedan intactas.
     */
    @Override
    @Transactional
    public void eliminar(long id, UsuarioActual actor) {
        FilaRevision rev = revision(id);
        if (requiereAprobacion(actor) && rev.revision().estado() == Revision.Estado.APROBADO) {
            throw new AprobacionRequeridaException("Solo la tienda puede eliminar un evento ya aprobado.");
        }
        Evento actual = activo(id);
        eventos.actualizar(actual.eliminar(clock.instant()), actual.version());
    }

    @Override
    @Transactional
    public EventoVista aprobar(long id, long adminId) {
        agenda.bloquear();
        FilaRevision rev = revision(id);
        if (!rev.revision().porRevisar()) {
            throw new NadaQueRevisarException();
        }
        Instant ahora = clock.instant();
        Evento actual = activo(id);
        Evento aprobado;
        if (rev.propuestaJson() != null) {
            DatosEvento propuesta = json.readValue(rev.propuestaJson(), DatosEvento.class);
            aprobado = actual.actualizar(propuesta, Rol.ADMIN, ahora);
            agenda.exigirLibre(aprobado, id);
        } else {
            aprobado = actual.conPublicacion(true, ahora);   // aprobar el alta es publicarla
        }
        eventos.aprobar(id, adminId, ahora);   // antes de publicar: la base exige aprobado para publicado
        return vistaAdmin(eventos.actualizar(aprobado, actual.version()));
    }

    @Override
    @Transactional
    public EventoVista rechazar(long id, String motivo, long adminId) {
        String m = Revision.motivo(motivo);
        if (!revision(id).revision().porRevisar()) {
            throw new NadaQueRevisarException();
        }
        eventos.rechazar(id, m, adminId, clock.instant());
        return vistaAdmin(activo(id));
    }

    @Override
    @Transactional(readOnly = true)
    public long porRevisar() {
        return eventos.porRevisar();
    }

    // ---------- consultas ----------

    @Override
    @Transactional(readOnly = true)
    public EventoVista obtenerAdmin(long id) {
        return vistaAdmin(activo(id));
    }

    @Override
    @Transactional(readOnly = true)
    public Pagina<EventoVista> buscarAdmin(Filtro filtro) {
        Pagina<Evento> pagina = eventos.buscar(filtro, false);
        Map<Long, FilaRevision> revisiones = eventos.revisiones(pagina.content().stream().map(Evento::id).toList());
        return pagina.map(e -> vista(e, revisiones.get(e.id())));
    }

    @Override
    @Transactional(readOnly = true)
    public EventoVista obtenerPublico(long id) {
        return eventos.buscarPublicado(id).map(Eventos::vista).orElseThrow(() -> noExiste(id));
    }

    @Override
    @Transactional(readOnly = true)
    public Pagina<EventoVista> buscarPublicos(Filtro filtro) {
        Instant desde = filtro.desde() != null ? filtro.desde() : clock.instant();   // "próximos encuentros"
        var f = new Filtro(filtro.tipos(), desde, filtro.hasta(), filtro.page(), filtro.size());
        return eventos.buscar(f, true).map(Eventos::vista);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BloqueOcupado> ocupados(Instant desde, Instant hasta) {
        if (desde == null || hasta == null || !hasta.isAfter(desde)
                || Duration.between(desde, hasta).compareTo(MAX_RANGO_AGENDA) > 0) {
            throw new ValidacionException("hasta", "Indica desde y hasta (máximo 92 días).");
        }
        return agenda.ocupaciones(new Bloque(desde, hasta)).stream()
                .map(o -> new BloqueOcupado(o.bloque().inicio(), o.bloque().fin(), o.tipo(), !o.tipo().vendeCupos()))
                .toList();
    }

    // ---------- apoyo ----------

    /** Un DISENADOR que no es también VENDEDOR ni ADMIN (los vendedores ya publicaban eventos). */
    private static boolean requiereAprobacion(UsuarioActual actor) {
        return Revision.requiereAprobacion(actor, true);
    }

    private void avisar(Evento e, boolean nuevo, UsuarioActual actor, Instant ahora) {
        publicador.publishEvent(new EventoEnRevision(e.id(), e.datos().titulo(), e.datos().inicio(), nuevo, actor.id(),
                ahora));
    }

    private EventoVista vistaAdmin(Evento e) {
        return vista(e, eventos.revisiones(List.of(e.id())).get(e.id()));
    }

    private EventoVista vista(Evento e, FilaRevision r) {
        DatosEvento propuesta = r == null || r.propuestaJson() == null ? null
                : json.readValue(r.propuestaJson(), DatosEvento.class);
        return Eventos.vista(e, r, propuesta);
    }

    /** Bloquea la fila: dos revisiones o una revisión y una edición no se pisan. */
    private FilaRevision revision(long id) {
        return eventos.bloquearRevision(id).orElseThrow(() -> noExiste(id));
    }

    private Evento activo(long id) {
        return eventos.buscarActivo(id).orElseThrow(() -> noExiste(id));
    }

    private static RecursoNoEncontradoException noExiste(long id) {
        return new RecursoNoEncontradoException("El evento " + id + " no existe.");
    }
}
