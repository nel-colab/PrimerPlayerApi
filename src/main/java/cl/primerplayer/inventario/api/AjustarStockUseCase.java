package cl.primerplayer.inventario.api;

/** Puerto de entrada: ajuste manual de stock desde el mantenedor (VENDEDOR o ADMIN), por variante. */
public interface AjustarStockUseCase {

    /**
     * Suma {@code delta} (positivo o negativo) de forma atómica. Exige motivo y queda en el kardex como AJUSTE.
     *
     * @throws StockInsuficienteException si el resultado sería negativo
     * @throws VarianteRequeridaException si el producto tiene varias variantes y no se indicó cuál
     * @throws cl.primerplayer.shared.api.RecursoNoEncontradoException si el producto no existe o está eliminado
     */
    StockActual ajustar(AjusteStock ajuste);

    /**
     * Reemplazo absoluto con bloqueo atómico, reservado para operaciones de importación.
     * La operación requiere que el caso de uso orquestador abra la transacción.
     */
    StockActual reemplazar(ReemplazoStock reemplazo);

    /** @param varianteId {@code null} = la única variante del producto */
    record AjusteStock(long productoId, Long varianteId, int delta, String motivo, long usuarioId) {
        public AjusteStock(long productoId, int delta, String motivo, long usuarioId) {
            this(productoId, null, delta, motivo, usuarioId);
        }
    }

    /** @param varianteId {@code null} = la única variante del producto */
    record ReemplazoStock(long productoId, Long varianteId, int stock, String motivo, long usuarioId) {
        public ReemplazoStock(long productoId, int stock, String motivo, long usuarioId) {
            this(productoId, null, stock, motivo, usuarioId);
        }
    }

    /**
     * @param stock         total del producto (suma de sus variantes)
     * @param varianteId    variante ajustada
     * @param stockVariante stock de esa variante
     */
    record StockActual(long productoId, int stock, long varianteId, int stockVariante) {}
}
