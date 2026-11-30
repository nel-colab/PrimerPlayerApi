package cl.primerplayer.pos.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import cl.primerplayer.pagos.api.PagosMostrador.PagoMostrador;
import cl.primerplayer.ventas.api.PedidoVista;
import cl.primerplayer.ventas.api.ReembolsosUseCase.ReembolsoVista;
import cl.primerplayer.ventas.api.ReembolsosUseCase.VentaReembolsable;
import cl.primerplayer.ventas.api.VentaWebUseCase.LineaCarrito;
import cl.primerplayer.ventas.api.VentaWebUseCase.ValidacionCarrito;

/** Puerto de entrada del mostrador. */
public interface PosUseCase {

    /** Revisa la venta antes de cobrar (precios, stock, cupos). Sin límite por cliente. */
    ValidacionCarrito validar(List<LineaCarrito> lineas);

    /**
     * Registra la venta y sus pagos en una transacción. Misma {@code Idempotency-Key} + mismo cuerpo → la misma venta.
     *
     * @throws cl.primerplayer.ventas.api.CarritoInvalidoException errores por línea
     * @throws cl.primerplayer.pagos.api.PagoInvalidoException errores de pago (422)
     * @throws cl.primerplayer.ventas.api.IdempotenciaConflictoException misma clave con otra venta
     */
    PedidoVista vender(long vendedorId, List<LineaCarrito> lineas, List<PagoMostrador> pagos,
                       boolean confirmarVueltoDistinto, UUID idempotencyKey);

    /** Anula una venta de mostrador: repone stock y cupos (solo ADMIN, controlado en la web). */
    PedidoVista anular(String codigo);

    /** Venta con lo que aún se puede devolver (para la ventanita de reembolso). */
    VentaReembolsable reembolsable(String codigoVenta);

    /**
     * Registra un reembolso o cambio en una transacción: unidades devueltas, stock y cupos, venta de cambio y sus
     * pagos. Misma {@code Idempotency-Key} + mismo cuerpo → el mismo reembolso.
     *
     * @throws cl.primerplayer.ventas.api.ReembolsoInvalidoException reglas del reembolso
     * @throws cl.primerplayer.ventas.api.CarritoInvalidoException errores de los productos del cambio
     * @throws cl.primerplayer.pagos.api.PagoInvalidoException errores del cobro extra
     * @throws cl.primerplayer.ventas.api.IdempotenciaConflictoException misma clave con otro reembolso
     */
    ReembolsoVista reembolsar(long vendedorId, SolicitudReembolso solicitud, UUID idempotencyKey);

    /** @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si no existe */
    ReembolsoVista reembolso(String codigo);

    /** Reembolsos del día (Chile), en orden cronológico. */
    List<ReembolsoVista> reembolsosDelDia(LocalDate fecha);
}
