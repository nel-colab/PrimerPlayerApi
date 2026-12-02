package cl.primerplayer.eventos.api;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import cl.primerplayer.shared.api.UsuarioActual;

/**
 * Arriendo de consolas por 30 min o 1 h. La tienda abre de martes a domingo; cada consola tiene su horario.
 * Una consola que crea o edita un VENDEDOR queda PENDIENTE hasta que un ADMIN la aprueba.
 */
public interface ArriendosUseCase {

    /** Duraciones permitidas, en minutos. */
    int MEDIA_HORA = 30;
    int UNA_HORA = 60;

    // ---------- público ----------

    /** Consolas aprobadas y activas. */
    List<ConsolaVista> consolasPublicas();

    /** Medias horas del día por consola aprobada y activa; día cerrado (lunes) = lista vacía. */
    Disponibilidad disponibilidad(LocalDate dia);

    // ---------- cliente ----------

    ReservaVista reservar(long clienteId, NuevaReserva n);

    List<ReservaVista> deCliente(long clienteId);

    ReservaVista cancelarPropia(long clienteId, long reservaId);

    // ---------- tienda ----------

    List<ConsolaVista> consolas();

    ConsolaVista crearConsola(DatosConsola d, UsuarioActual autor);

    ConsolaVista editarConsola(long id, DatosConsola d, UsuarioActual autor);

    void eliminarConsola(long id);

    ConsolaVista aprobarConsola(long id, long adminId);

    ConsolaVista rechazarConsola(long id, String motivo, long adminId);

    /** Reservas vigentes del día y bloqueos, para la vista del personal. */
    Dia dia(LocalDate dia);

    /** Reserva tomada en el mostrador (sin cuenta de cliente). */
    ReservaVista reservarEnMostrador(NuevaReservaMostrador n, long vendedorId);

    ReservaVista cancelar(long reservaId, long usuarioId);

    BloqueoVista bloquear(NuevoBloqueo n, long usuarioId);

    void quitarBloqueo(long id);

    // ---------- tipos ----------

    enum Aprobacion { PENDIENTE, APROBADO, RECHAZADO }

    enum EstadoReserva { RESERVADA, CANCELADA }

    record DatosConsola(String nombre, String descripcion, long precioMediaHora, long precioHora,
                        LocalTime horaDesde, LocalTime horaHasta, boolean activa) {}

    record ConsolaVista(long id, String nombre, String descripcion, long precioMediaHora, long precioHora,
                        LocalTime horaDesde, LocalTime horaHasta, boolean activa, Aprobacion aprobacion,
                        String motivoRechazo) {}

    record NuevaReserva(long consolaId, Instant inicio, int minutos) {}

    record NuevaReservaMostrador(long consolaId, Instant inicio, int minutos, String nombre, String telefono) {}

    record ReservaVista(long id, long consolaId, String consola, Long clienteId, String nombre, String telefono,
                        Instant inicio, Instant fin, long precio, EstadoReserva estado) {}

    record NuevoBloqueo(Long consolaId, Instant inicio, Instant fin, String motivo) {}

    record BloqueoVista(long id, Long consolaId, Instant inicio, Instant fin, String motivo) {}

    /** {@code libre = false}: reservada, bloqueada, cumpleaños o ya pasó. */
    record Tramo(Instant inicio, boolean libre) {}

    record ConsolaDelDia(ConsolaVista consola, List<Tramo> tramos) {}

    record Disponibilidad(LocalDate dia, boolean abierto, List<ConsolaDelDia> consolas) {}

    record Dia(LocalDate dia, List<ReservaVista> reservas, List<BloqueoVista> bloqueos) {}
}
