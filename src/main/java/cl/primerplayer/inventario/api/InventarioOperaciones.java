package cl.primerplayer.inventario.api;

import java.util.List;

/**
 * Puerto de entrada para los módulos que venden ({@code checkout}, {@code pos}). Ambos métodos exigen una
 * transacción abierta por quien orquesta (propagation MANDATORY): stock, pedido y pago se confirman juntos.
 * El stock vive en la variante del producto; sin variante indicada se usa la única que tenga.
 */
public interface InventarioOperaciones {

    /**
     * Descuenta stock de forma atómica ({@code UPDATE ... WHERE stock >= :q}), en orden de {@code productoId}
     * para evitar interbloqueos, y registra cada salida en el kardex.
     *
     * @param referencia código del pedido (ej. {@code PP-2026-000123})
     * @throws StockInsuficienteException {@code out-of-stock} / {@code stock-limit}, con la línea en {@code errors[]}
     * @throws VarianteRequeridaException {@code variant-required} si el producto tiene varias y no se indicó cuál
     * @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si un producto o variante no existe
     */
    void descontar(List<LineaStock> lineas, TipoMovimiento tipo, String referencia);

    /** Devuelve stock (anulación, pago rechazado, reserva expirada). Aplica aunque el producto esté eliminado. */
    void reponer(List<LineaStock> lineas, TipoMovimiento tipo, String referencia);

    /** @param varianteId {@code null} = la única variante del producto */
    record LineaStock(long productoId, Long varianteId, int cantidad) {
        public LineaStock {
            if (cantidad < 1) throw new IllegalArgumentException("cantidad debe ser >= 1");
        }

        public LineaStock(long productoId, int cantidad) {
            this(productoId, null, cantidad);
        }
    }
}
