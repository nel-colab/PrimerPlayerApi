package cl.primerplayer.eventos.application.port.out;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import cl.primerplayer.eventos.api.ArriendosUseCase.Aprobacion;
import cl.primerplayer.eventos.api.ArriendosUseCase.BloqueoVista;
import cl.primerplayer.eventos.api.ArriendosUseCase.ConsolaVista;
import cl.primerplayer.eventos.api.ArriendosUseCase.DatosConsola;
import cl.primerplayer.eventos.api.ArriendosUseCase.EstadoReserva;
import cl.primerplayer.eventos.api.ArriendosUseCase.EventoAgendado;
import cl.primerplayer.eventos.api.ArriendosUseCase.NuevoBloqueo;
import cl.primerplayer.eventos.api.ArriendosUseCase.ReservaVista;

/** Puerto de salida del arriendo de consolas. */
public interface ArriendosRepositorio {

    List<ConsolaVista> consolas(boolean soloPublicas);

    Optional<ConsolaVista> consola(long id);

    long crearConsola(DatosConsola d, Aprobacion aprobacion, Long solicitadoPor, Instant ahora);

    /** @return false si no existe (o está eliminada) */
    boolean editarConsola(long id, DatosConsola d, Aprobacion aprobacion, Long solicitadoPor, Instant ahora);

    boolean eliminarConsola(long id, Instant ahora);

    /** Solo si está PENDIENTE. @return false si no lo estaba */
    boolean revisarConsola(long id, Aprobacion resultado, String motivo, long adminId, Instant ahora);

    boolean existeNombre(String nombre, Long excluirId);

    /** Reservas vigentes (pendientes de pago o reservadas) que se traslapan con {@code [desde, hasta)}; {@code consolaId} null = todas. */
    List<ReservaVista> reservas(Instant desde, Instant hasta, Long consolaId);

    List<ReservaVista> deCliente(long clienteId);

    Optional<ReservaVista> reserva(long id);

    /** @throws cl.primerplayer.eventos.api.ArriendoExceptions.HorarioOcupado si otra reserva tomó el horario */
    long guardarReserva(long consolaId, Long clienteId, String nombre, String telefono, Instant inicio, Instant fin,
                        long precio, long creadoPor, EstadoReserva estado, long pedidoId);

    /** PENDIENTE_PAGO → RESERVADA en las reservas del pedido. */
    void confirmarDePedido(long pedidoId);

    /** Cancela las reservas vigentes del pedido. */
    void cancelarDePedido(long pedidoId, Instant ahora);

    /** Cancela la reserva RESERVADA del pedido con esa consola e inicio. @return false si no había una vigente */
    boolean cancelarDePedido(long pedidoId, long consolaId, Instant inicio, Instant ahora);

    /** Solo si sigue RESERVADA. @return false si no lo estaba */
    boolean cancelarReserva(long id, long usuarioId, Instant ahora);

    /** Bloqueos que se traslapan con {@code [desde, hasta)}; {@code consolaId} null = todos. */
    List<BloqueoVista> bloqueos(Instant desde, Instant hasta, Long consolaId);

    long guardarBloqueo(NuevoBloqueo n, long usuarioId);

    boolean quitarBloqueo(long id);

    // ---------- calendario ----------

    /** Eventos vigentes (publicados o no) que se traslapan con {@code [desde, hasta)}. */
    List<EventoAgendado> eventos(Instant desde, Instant hasta, Duration duracionEstimada);
}
