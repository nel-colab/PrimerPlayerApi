package cl.primerplayer.eventos.application;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.primerplayer.eventos.api.ArriendoExceptions;
import cl.primerplayer.eventos.api.ArriendosUseCase;
import cl.primerplayer.eventos.application.port.out.AgendaRepositorio.Ocupacion;
import cl.primerplayer.eventos.application.port.out.ArriendosRepositorio;
import cl.primerplayer.eventos.domain.Bloque;
import cl.primerplayer.identidad.api.ConsultarUsuarioUseCase;
import cl.primerplayer.identidad.api.CorreoSinVerificarException;
import cl.primerplayer.identidad.api.ListaNegraException;
import cl.primerplayer.identidad.api.UsuarioResumen;
import cl.primerplayer.shared.api.FechasTienda;
import cl.primerplayer.shared.api.RecursoNoEncontradoException;
import cl.primerplayer.shared.api.Rol;
import cl.primerplayer.shared.api.UsuarioActual;
import cl.primerplayer.shared.api.ValidacionException;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ArriendosService implements ArriendosUseCase {

    /** Hasta cuántos días adelante se puede reservar. */
    static final int DIAS_ADELANTE = 60;
    private static final Duration TRAMO = Duration.ofMinutes(MEDIA_HORA);

    private final ArriendosRepositorio repo;
    private final Agenda agenda;
    private final EventosProperties props;
    private final ConsultarUsuarioUseCase usuarios;
    private final Clock clock;

    // ---------- público ----------

    @Override
    @Transactional(readOnly = true)
    public List<ConsolaVista> consolasPublicas() {
        return repo.consolas(true);
    }

    @Override
    @Transactional(readOnly = true)
    public Disponibilidad disponibilidad(LocalDate dia) {
        if (!abierto(dia)) {
            return new Disponibilidad(dia, false, List.of());
        }
        Bloque todoElDia = new Bloque(dia.atStartOfDay(FechasTienda.ZONA).toInstant(),
                dia.plusDays(1).atStartOfDay(FechasTienda.ZONA).toInstant());
        List<ReservaVista> reservas = repo.reservas(todoElDia.inicio(), todoElDia.fin(), null);
        List<BloqueoVista> bloqueos = repo.bloqueos(todoElDia.inicio(), todoElDia.fin(), null);
        List<Bloque> cumpleanos = cumpleanos(todoElDia);
        Instant ahora = clock.instant();

        // Una reserva parte en un minuto exacto y estrictamente después de ahora.
        Instant primerInicio = ahora.truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(1));

        List<ConsolaDelDia> consolas = repo.consolas(true).stream().map(c -> {
            List<Tramo> tramos = new ArrayList<>();
            for (Instant t : inicios(dia, c.horaDesde(), c.horaHasta())) {
                Bloque b = new Bloque(t, t.plus(TRAMO));
                boolean libre = t.isAfter(ahora) && libre(c.id(), b, reservas, bloqueos, cumpleanos);
                tramos.add(new Tramo(t, libre));
            }
            Instant abre = dia.atTime(c.horaDesde()).atZone(FechasTienda.ZONA).toInstant();
            Instant cierra = dia.atTime(c.horaHasta()).atZone(FechasTienda.ZONA).toInstant();
            List<Hueco> huecos = huecos(abre.isAfter(primerInicio) ? abre : primerInicio, cierra,
                    ocupados(c.id(), reservas, bloqueos, cumpleanos));
            return new ConsolaDelDia(c, tramos, huecos);
        }).toList();
        return new Disponibilidad(dia, true, consolas);
    }

    // ---------- cliente ----------

    @Override
    @Transactional
    public ReservaVista reservar(long clienteId, NuevaReserva n) {
        switch (usuarios.estadoParaComprar(clienteId)) {
            case LISTA_NEGRA -> throw new ListaNegraException();
            case SIN_VERIFICAR, NO_DISPONIBLE -> throw new CorreoSinVerificarException();
            case PERMITIDO -> { /* sigue */ }
        }
        UsuarioResumen cliente = usuarios.buscarActivo(clienteId).orElseThrow(CorreoSinVerificarException::new);
        return guardar(n.consolaId(), n.inicio(), n.minutos(), clienteId, cliente.nombre(), cliente.telefono(),
                clienteId, true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReservaVista> deCliente(long clienteId) {
        return repo.deCliente(clienteId);
    }

    @Override
    @Transactional
    public ReservaVista cancelarPropia(long clienteId, long reservaId) {
        ReservaVista r = repo.reserva(reservaId)
                .filter(x -> x.clienteId() != null && x.clienteId() == clienteId)   // ajena => 404
                .orElseThrow(() -> noExiste("La reserva", reservaId));
        if (!r.inicio().isAfter(clock.instant())) {
            throw new ArriendoExceptions.NoCancelable();
        }
        return cancelarSiVigente(r, clienteId);
    }

    // ---------- tienda: consolas ----------

    @Override
    @Transactional(readOnly = true)
    public List<ConsolaVista> consolas() {
        return repo.consolas(false);
    }

    @Override
    @Transactional
    public ConsolaVista crearConsola(DatosConsola d, UsuarioActual autor) {
        validar(d);
        if (repo.existeNombre(d.nombre(), null)) {
            throw new ArriendoExceptions.NombreRepetido();
        }
        boolean admin = autor.tiene(Rol.ADMIN);
        long id = repo.crearConsola(d, admin ? Aprobacion.APROBADO : Aprobacion.PENDIENTE,
                admin ? null : autor.id(), clock.instant());
        return consolaExistente(id);
    }

    @Override
    @Transactional
    public ConsolaVista editarConsola(long id, DatosConsola d, UsuarioActual autor) {
        validar(d);
        consolaExistente(id);
        if (repo.existeNombre(d.nombre(), id)) {
            throw new ArriendoExceptions.NombreRepetido();
        }
        // El ADMIN publica directo; lo que cambia un VENDEDOR vuelve a revisión (se oculta hasta aprobarse).
        boolean admin = autor.tiene(Rol.ADMIN);
        repo.editarConsola(id, d, admin ? Aprobacion.APROBADO : Aprobacion.PENDIENTE, admin ? null : autor.id(),
                clock.instant());
        return consolaExistente(id);
    }

    @Override
    @Transactional
    public void eliminarConsola(long id) {
        if (!repo.eliminarConsola(id, clock.instant())) {
            throw noExiste("La consola", id);
        }
    }

    @Override
    @Transactional
    public ConsolaVista aprobarConsola(long id, long adminId) {
        return revisar(id, Aprobacion.APROBADO, null, adminId);
    }

    @Override
    @Transactional
    public ConsolaVista rechazarConsola(long id, String motivo, long adminId) {
        if (motivo == null || motivo.isBlank()) {
            throw new ValidacionException("motivo", "Indica el motivo del rechazo.");
        }
        return revisar(id, Aprobacion.RECHAZADO, motivo.strip(), adminId);
    }

    private ConsolaVista revisar(long id, Aprobacion resultado, String motivo, long adminId) {
        consolaExistente(id);
        if (!repo.revisarConsola(id, resultado, motivo, adminId, clock.instant())) {
            throw new ArriendoExceptions.ConsolaNoPendiente();
        }
        return consolaExistente(id);
    }

    // ---------- tienda: día, mostrador y bloqueos ----------

    @Override
    @Transactional(readOnly = true)
    public Dia dia(LocalDate dia) {
        Instant desde = dia.atStartOfDay(FechasTienda.ZONA).toInstant();
        Instant hasta = dia.plusDays(1).atStartOfDay(FechasTienda.ZONA).toInstant();
        return new Dia(dia, repo.reservas(desde, hasta, null), repo.bloqueos(desde, hasta, null));
    }

    @Override
    @Transactional(readOnly = true)
    public Calendario calendario(LocalDate desde, LocalDate hasta) {
        if (hasta.isBefore(desde) || ChronoUnit.DAYS.between(desde, hasta) >= DIAS_CALENDARIO) {
            throw new ValidacionException("hasta",
                    "El rango va de 1 a " + DIAS_CALENDARIO + " días y 'hasta' no puede ser anterior a 'desde'.");
        }
        Instant i = desde.atStartOfDay(FechasTienda.ZONA).toInstant();
        Instant f = hasta.plusDays(1).atStartOfDay(FechasTienda.ZONA).toInstant();
        List<LocalDate> cerrados = desde.datesUntil(hasta.plusDays(1)).filter(d -> !abierto(d)).toList();
        return new Calendario(desde, hasta, cerrados, repo.consolas(false), repo.reservas(i, f, null),
                repo.bloqueos(i, f, null), repo.eventos(i, f, props.duracionEstimada()));
    }

    @Override
    @Transactional
    public ReservaVista reservarEnMostrador(NuevaReservaMostrador n, long vendedorId) {
        if (n.nombre() == null || n.nombre().isBlank()) {
            throw new ValidacionException("nombre", "Indica el nombre de quien arrienda.");
        }
        String telefono = n.telefono() == null || n.telefono().isBlank() ? null : n.telefono().strip();
        return guardar(n.consolaId(), n.inicio(), n.minutos(), null, n.nombre().strip(), telefono, vendedorId, false);
    }

    @Override
    @Transactional
    public ReservaVista cancelar(long reservaId, long usuarioId) {
        ReservaVista r = repo.reserva(reservaId).orElseThrow(() -> noExiste("La reserva", reservaId));
        return cancelarSiVigente(r, usuarioId);
    }

    @Override
    @Transactional
    public BloqueoVista bloquear(NuevoBloqueo n, long usuarioId) {
        if (n.inicio() == null || n.fin() == null || !n.fin().isAfter(n.inicio())) {
            throw new ValidacionException("fin", "El término debe ser posterior al inicio.");
        }
        if (n.motivo() == null || n.motivo().isBlank()) {
            throw new ValidacionException("motivo", "Indica el motivo del bloqueo.");
        }
        if (n.consolaId() != null) {
            consolaExistente(n.consolaId());
        }
        NuevoBloqueo limpio = new NuevoBloqueo(n.consolaId(), n.inicio(), n.fin(), n.motivo().strip());
        long id = repo.guardarBloqueo(limpio, usuarioId);
        return new BloqueoVista(id, limpio.consolaId(), limpio.inicio(), limpio.fin(), limpio.motivo());
    }

    @Override
    @Transactional
    public void quitarBloqueo(long id) {
        if (!repo.quitarBloqueo(id)) {
            throw noExiste("El bloqueo", id);
        }
    }

    // ---------- reglas ----------

    private ReservaVista guardar(long consolaId, Instant inicio, int minutos, Long clienteId, String nombre,
                                 String telefono, long creadoPor, boolean soloPublica) {
        if (minutos != MEDIA_HORA && minutos != UNA_HORA) {
            throw new ValidacionException("minutos", "La duración es de 30 o 60 minutos.");
        }
        if (inicio == null) {
            throw new ValidacionException("inicio", "Indica la hora de inicio.");
        }
        agenda.bloquear();   // serializa con otras reservas, bloqueos y cumpleaños
        ConsolaVista c = repo.consola(consolaId)
                .filter(x -> !soloPublica || (x.activa() && x.aprobacion() == Aprobacion.APROBADO))
                .orElseThrow(() -> noExiste("La consola", consolaId));
        Instant ahora = clock.instant();
        ZonedDateTime local = inicio.atZone(FechasTienda.ZONA);
        LocalDate dia = local.toLocalDate();
        Bloque bloque = new Bloque(inicio, inicio.plus(Duration.ofMinutes(minutos)));

        if (!abierto(dia)) {
            throw new ValidacionException("inicio", "La tienda abre de martes a domingo.");
        }
        if (!inicio.isAfter(ahora)) {
            throw new ValidacionException("inicio", "Ese horario ya pasó.");
        }
        if (dia.isAfter(LocalDate.now(clock.withZone(FechasTienda.ZONA)).plusDays(DIAS_ADELANTE))) {
            throw new ValidacionException("inicio", "Se puede reservar hasta " + DIAS_ADELANTE + " días adelante.");
        }
        LocalTime desde = local.toLocalTime();
        LocalTime hasta = bloque.fin().atZone(FechasTienda.ZONA).toLocalTime();
        // Cualquier minuto exacto (sin segundos), siempre que la reserva completa quede dentro del horario.
        boolean enHorario = desde.equals(desde.truncatedTo(ChronoUnit.MINUTES))
                && !desde.isBefore(c.horaDesde()) && !hasta.isAfter(c.horaHasta()) && hasta.isAfter(desde);
        if (!enHorario) {
            throw new ValidacionException("inicio", "Elige un inicio (en minutos exactos) para que la reserva quede "
                    + "dentro del horario de la consola (" + c.horaDesde() + " a " + c.horaHasta() + ").");
        }
        boolean libre = libre(consolaId, bloque, repo.reservas(bloque.inicio(), bloque.fin(), consolaId),
                repo.bloqueos(bloque.inicio(), bloque.fin(), consolaId), cumpleanos(bloque));
        if (!libre) {
            throw new ArriendoExceptions.HorarioOcupado();
        }
        long precio = minutos == MEDIA_HORA ? c.precioMediaHora() : c.precioHora();
        long id = repo.guardarReserva(consolaId, clienteId, nombre, telefono, bloque.inicio(), bloque.fin(), precio,
                creadoPor);
        return repo.reserva(id).orElseThrow();
    }

    private ReservaVista cancelarSiVigente(ReservaVista r, long usuarioId) {
        if (!repo.cancelarReserva(r.id(), usuarioId, clock.instant())) {
            throw new ArriendoExceptions.NoCancelable();
        }
        return repo.reserva(r.id()).orElseThrow();
    }

    static boolean abierto(LocalDate dia) {
        return !DayOfWeek.MONDAY.equals(dia.getDayOfWeek());
    }

    /** Inicios de cada media hora del horario {@code [desde, hasta)} de ese día. */
    static List<Instant> inicios(LocalDate dia, LocalTime desde, LocalTime hasta) {
        List<Instant> r = new ArrayList<>();
        for (LocalDateTime t = dia.atTime(desde); t.toLocalTime().isBefore(hasta) && t.toLocalDate().equals(dia);
             t = t.plus(TRAMO)) {
            r.add(t.atZone(FechasTienda.ZONA).toInstant());
        }
        return r;
    }

    /** Lo que ocupa a esa consola: sus reservas, los bloqueos suyos o de todas, y los cumpleaños. */
    private static List<Bloque> ocupados(long consolaId, List<ReservaVista> reservas, List<BloqueoVista> bloqueos,
                                         List<Bloque> cumpleanos) {
        List<Bloque> r = new ArrayList<>(cumpleanos);
        reservas.stream().filter(x -> x.consolaId() == consolaId).forEach(x -> r.add(new Bloque(x.inicio(), x.fin())));
        bloqueos.stream().filter(x -> x.consolaId() == null || x.consolaId() == consolaId)
                .forEach(x -> r.add(new Bloque(x.inicio(), x.fin())));
        return r;
    }

    /**
     * Rangos libres de {@code [desde, hasta)} descontando {@code ocupados}; solo los de al menos 30 min, donde cabe
     * la reserva más corta.
     */
    static List<Hueco> huecos(Instant desde, Instant hasta, List<Bloque> ocupados) {
        List<Hueco> r = new ArrayList<>();
        Instant cursor = desde;
        for (Bloque b : ocupados.stream().sorted(Comparator.comparing(Bloque::inicio)).toList()) {
            if (b.inicio().isAfter(cursor)) {
                agregarHueco(r, cursor, b.inicio().isBefore(hasta) ? b.inicio() : hasta);
            }
            if (b.fin().isAfter(cursor)) {
                cursor = b.fin();
            }
        }
        agregarHueco(r, cursor, hasta);
        return r;
    }

    private static void agregarHueco(List<Hueco> huecos, Instant inicio, Instant fin) {
        if (!Duration.between(inicio, fin).minus(TRAMO).isNegative()) {
            huecos.add(new Hueco(inicio, fin));
        }
    }

    private static boolean libre(long consolaId, Bloque b, List<ReservaVista> reservas, List<BloqueoVista> bloqueos,
                                 List<Bloque> cumpleanos) {
        boolean reservada = reservas.stream()
                .anyMatch(r -> r.consolaId() == consolaId && b.seTraslapaCon(new Bloque(r.inicio(), r.fin())));
        boolean bloqueada = bloqueos.stream()
                .anyMatch(x -> (x.consolaId() == null || x.consolaId() == consolaId)
                        && b.seTraslapaCon(new Bloque(x.inicio(), x.fin())));
        boolean tiendaCerrada = cumpleanos.stream().anyMatch(b::seTraslapaCon);
        return !reservada && !bloqueada && !tiendaCerrada;
    }

    /** Durante un cumpleaños la tienda está cerrada al público: no hay arriendos. */
    private List<Bloque> cumpleanos(Bloque rango) {
        return agenda.ocupaciones(rango).stream().filter(o -> !o.tipo().vendeCupos()).map(Ocupacion::bloque).toList();
    }

    private static void validar(DatosConsola d) {
        if (d.nombre() == null || d.nombre().isBlank()) {
            throw new ValidacionException("nombre", "Indica el nombre de la consola.");
        }
        if (d.precioMediaHora() <= 0 || d.precioHora() <= 0) {
            throw new ValidacionException("precioMediaHora", "Los precios deben ser mayores que cero.");
        }
        if (d.horaDesde() == null || d.horaHasta() == null || !d.horaHasta().isAfter(d.horaDesde())
                || !enMediaHora(d.horaDesde()) || !enMediaHora(d.horaHasta())) {
            throw new ValidacionException("horaHasta",
                    "El horario va en medias horas (p. ej. 14:00 a 20:30) y debe terminar después de empezar.");
        }
    }

    private static boolean enMediaHora(LocalTime t) {
        return t.getMinute() % MEDIA_HORA == 0 && t.getSecond() == 0 && t.getNano() == 0;
    }

    private ConsolaVista consolaExistente(long id) {
        return repo.consola(id).orElseThrow(() -> noExiste("La consola", id));
    }

    private static RecursoNoEncontradoException noExiste(String que, long id) {
        return new RecursoNoEncontradoException(que + " " + id + " no existe.");
    }
}
