package cl.primerplayer.eventos.api;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import cl.primerplayer.shared.api.UsuarioActual;

/**
 * Arriendo de consolas por 30 min o 1 h, partiendo en cualquier minuto. La tienda abre de martes a domingo; cada
 * consola tiene su horario. La hora se cobra antes de quedar reservada: en la web va al carrito y en el mostrador a la
 * venta ({@link ArriendosOperaciones}).
 * Una consola que crea o edita un VENDEDOR queda PENDIENTE hasta que un ADMIN la aprueba.
 */
public interface ArriendosUseCase {

    /** Duraciones permitidas, en minutos. */
    int MEDIA_HORA = 30;
    int UNA_HORA = 60;

    // ---------- público ----------

    /** Consolas aprobadas y activas. */
    List<ConsolaVista> consolasPublicas();

    /** Medias horas y huecos libres del día por consola aprobada y activa; día cerrado (lunes) = lista vacía. */
    Disponibilidad disponibilidad(LocalDate dia);

    // ---------- cliente ----------

    List<ReservaVista> deCliente(long clienteId);

    // ---------- tienda ----------

    List<ConsolaVista> consolas();

    ConsolaVista crearConsola(DatosConsola d, UsuarioActual autor);

    ConsolaVista editarConsola(long id, DatosConsola d, UsuarioActual autor);

    void eliminarConsola(long id);

    ConsolaVista aprobarConsola(long id, long adminId);

    ConsolaVista rechazarConsola(long id, String motivo, long adminId);

    /** Reservas vigentes del día y bloqueos, para la vista del personal. */
    Dia dia(LocalDate dia);

    /**
     * Cancela una reserva sin cobro (anterior al pago obligatorio) y libera el horario.
     *
     * @throws ArriendoExceptions.ReservaPagada si se pagó: se devuelve con un reembolso de su venta o pedido
     */
    ReservaVista cancelar(long reservaId, long usuarioId);

    BloqueoVista bloquear(NuevoBloqueo n, long usuarioId);

    void quitarBloqueo(long id);

    // ---------- tipos ----------

    enum Aprobacion { PENDIENTE, APROBADO, RECHAZADO }

    /** {@code PENDIENTE_PAGO}: en un pedido web que aún no se paga (ya ocupa el horario). */
    enum EstadoReserva { PENDIENTE_PAGO, RESERVADA, CANCELADA }

    record DatosConsola(String nombre, String descripcion, long precioMediaHora, long precioHora,
                        LocalTime horaDesde, LocalTime horaHasta, boolean activa) {}

    record ConsolaVista(long id, String nombre, String descripcion, long precioMediaHora, long precioHora,
                        LocalTime horaDesde, LocalTime horaHasta, boolean activa, Aprobacion aprobacion,
                        String motivoRechazo) {}

    /** @param pedidoId pedido o venta que la pagó; {@code null} en las reservas anteriores al cobro */
    record ReservaVista(long id, long consolaId, String consola, Long clienteId, String nombre, String telefono,
                        Instant inicio, Instant fin, long precio, EstadoReserva estado, Long pedidoId) {}

    record NuevoBloqueo(Long consolaId, Instant inicio, Instant fin, String motivo) {}

    record BloqueoVista(long id, Long consolaId, Instant inicio, Instant fin, String motivo) {}

    /** {@code libre = false}: reservada, bloqueada, cumpleaños o ya pasó. */
    record Tramo(Instant inicio, boolean libre) {}

    /** Rango libre {@code [inicio, fin)} de al menos 30 min: cabe una reserva que parta en cualquier minuto. */
    record Hueco(Instant inicio, Instant fin) {}

    record ConsolaDelDia(ConsolaVista consola, List<Tramo> tramos, List<Hueco> huecos) {}

    record Disponibilidad(LocalDate dia, boolean abierto, List<ConsolaDelDia> consolas) {}

    record Dia(LocalDate dia, List<ReservaVista> reservas, List<BloqueoVista> bloqueos) {}

    // ---------- calendario de la tienda ----------

    /** Máximo de días que abarca una consulta del calendario. */
    int DIAS_CALENDARIO = 31;

    /**
     * Reservas, bloqueos y eventos (incluidos los cumpleaños ya aprobados) de {@code [desde, hasta]}, en días de Chile.
     */
    Calendario calendario(LocalDate desde, LocalDate hasta);

    /** Evento vigente de la agenda (publicado o no); sin hora de término ocupa la duración estimada. */
    record EventoAgendado(long id, String titulo, TipoEvento tipo, Instant inicio, Instant fin, boolean publicado) {}

    record Calendario(LocalDate desde, LocalDate hasta, List<LocalDate> cerrados, List<ConsolaVista> consolas,
                      List<ReservaVista> reservas, List<BloqueoVista> bloqueos, List<EventoAgendado> eventos) {}
}
