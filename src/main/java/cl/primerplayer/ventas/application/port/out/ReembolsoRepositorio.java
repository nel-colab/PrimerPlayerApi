package cl.primerplayer.ventas.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import cl.primerplayer.ventas.api.ReembolsosUseCase.ReembolsoVista;

/** Puerto de salida: tablas {@code reembolso}, {@code reembolso_item} y la columna {@code pedido_item.cantidad_reembolsada}. */
public interface ReembolsoRepositorio {

    /** Serializa los envíos con la misma clave hasta el fin de la transacción. */
    void bloquearClave(UUID idempotencyKey);

    Optional<ReembolsoIdempotente> porIdempotencia(UUID idempotencyKey);

    /** Ítems de la venta con lo ya devuelto, en orden de inserción. */
    List<ItemVenta> itemsDe(long pedidoId);

    /**
     * {@code cantidad_reembolsada += cantidad} solo si no supera lo vendido (UPDATE condicional atómico).
     *
     * @return {@code false} si no alcanzan las unidades (otro reembolso se adelantó)
     */
    boolean sumarReembolsada(long pedidoItemId, int cantidad);

    /** {@code RB-<año>-<6 dígitos>}. */
    String siguienteCodigo(int anio);

    /** {@code NC-<año>-<6 dígitos>}. */
    String siguienteNotaCredito(int anio);

    /** @return id del reembolso */
    long insertar(NuevaFila fila);

    /** Sin el nombre del usuario (lo resuelve el servicio con identidad). */
    Optional<ReembolsoVista> porCodigo(String codigo);

    Optional<ReembolsoVista> porId(long id);

    List<ReembolsoVista> delPedido(long pedidoId);

    List<ReembolsoVista> entre(Instant desde, Instant hasta);

    /** La venta tiene unidades devueltas o es la venta de cambio de un reembolso (entonces no se anula). */
    boolean participaEnReembolso(long pedidoId);

    record ReembolsoIdempotente(long id, String codigo, String hash) {}

    /** @param varianteId variante vendida ({@code null} en eventos) */
    record ItemVenta(long pedidoItemId, String tipo, long itemId, String nombre, int cantidad, int reembolsada,
                     long precioUnitario, Long varianteId) {

        public int disponible() {
            return cantidad - reembolsada;
        }

        public boolean esProducto() {
            return "product".equals(tipo);
        }
    }

    record NuevaFila(String codigo, long pedidoId, String tipo, String motivo, long montoItems, long montoCambio,
                     long montoReembolsado, String medio, String referencia, String notaCreditoCodigo,
                     Long ventaCambioId, long usuarioId, UUID idempotencyKey, String hash, Instant creadoEn,
                     List<ItemNuevo> items) {}

    /** @param estado {@code BUENO}, {@code DANADO} o {@code null} (eventos) */
    record ItemNuevo(long pedidoItemId, int cantidad, long monto, String estado) {}
}
