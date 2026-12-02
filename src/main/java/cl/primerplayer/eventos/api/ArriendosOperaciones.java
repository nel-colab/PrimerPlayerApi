package cl.primerplayer.eventos.api;

import java.time.Instant;
import java.util.List;

/**
 * Puerto de entrada para quien cobra los arriendos ({@code ventas}: carrito web y venta de mostrador): reservas de
 * consola ligadas a un pedido. Los comandos exigen una transacción abierta por quien orquesta (propagation
 * MANDATORY): reserva, stock, cupos y pedido se confirman o se deshacen juntos.
 */
public interface ArriendosOperaciones {

    /**
     * Nombre y precio de una hora, sin reservar nada. Nunca lanza errores de negocio: si la hora no se puede tomar
     * lo dice {@link Cotizacion#error()} ({@code item-unavailable}, {@code rental-invalid} o
     * {@code rental-slot-taken}).
     */
    Cotizacion cotizar(long consolaId, Instant inicio, int minutos);

    /**
     * Crea una reserva por línea a nombre del pedido: {@code PENDIENTE_PAGO} (web, ocupa el horario mientras se
     * paga) o {@code RESERVADA} (mostrador, ya cobrada). Vuelve a validar cada hora con la agenda bloqueada.
     *
     * @param clienteId {@code null} = venta de mostrador (la reserva va a nombre de quien juega)
     * @param creadoPor quien la registra: el cliente en la web, el vendedor en el mostrador
     * @throws ArriendoExceptions.HorarioOcupado con {@code errors[].line} = índice en {@code lineas}
     */
    void reservar(long pedidoId, Long clienteId, long creadoPor, List<LineaArriendo> lineas, boolean pagadas);

    /** Pago confirmado: las reservas {@code PENDIENTE_PAGO} del pedido pasan a {@code RESERVADA}. */
    void confirmar(long pedidoId);

    /** Pedido sin pago o venta anulada: las reservas vigentes del pedido se cancelan y el horario queda libre. */
    void liberar(long pedidoId);

    /**
     * Reembolso de la hora {@code consolaId} + {@code inicio} del pedido: la reserva se cancela y el horario queda libre.
     *
     * @throws ArriendoExceptions.NoCancelable si ya empezó o ya estaba cancelada
     */
    void devolver(long pedidoId, long consolaId, Instant inicio);

    /** @param error {@code null} si la hora se puede tomar */
    record Cotizacion(String nombre, long precio, String error) {}

    /**
     * @param nombre   quien juega (obligatorio en mostrador; en la web, el nombre del cliente)
     * @param telefono opcional
     */
    record LineaArriendo(long consolaId, Instant inicio, int minutos, String nombre, String telefono) {}
}
