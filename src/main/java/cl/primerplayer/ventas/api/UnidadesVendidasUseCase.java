package cl.primerplayer.ventas.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Unidades pagadas de un producto, con lo devuelto después (la usa {@code concursos} para dar los boletos). */
public interface UnidadesVendidasUseCase {

    /** Ventas pagadas en {@code [desde, hasta)}, en orden de pago. Incluye las anuladas, con {@code vigentes = 0}. */
    List<UnidadesVendidas> delProducto(long productoId, Instant desde, Instant hasta);

    /** Venta de mostrador por código (para identificar al comprador). Vacío si no existe o es un pedido web. */
    Optional<Long> ventaMostrador(String codigo);

    /**
     * @param cantidad unidades vendidas en esa línea
     * @param vigentes las que no se han devuelto (0 si la venta se anuló)
     */
    record UnidadesVendidas(long pedidoItemId, long pedidoId, String codigoPedido, CanalPedido canal, long clienteId,
                            Instant pagadoEn, int cantidad, int vigentes) {}
}
