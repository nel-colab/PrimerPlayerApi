package cl.primerplayer.inventario.application.port.out;

import java.util.List;
import java.util.Optional;

/**
 * Puerto de salida: escritura atómica del stock de las variantes ({@code producto_variante.stock}); el total del
 * producto lo mantiene la base. Ninguna implementación puede leer, calcular en Java y guardar: cada escritura es un
 * único {@code UPDATE ... RETURNING stock}. Requieren transacción.
 */
public interface StockRepositorio {

    /** {@code stock - cantidad} si la variante y su producto están activos y alcanza; vacío si no. */
    Optional<Integer> descontar(long varianteId, int cantidad);

    /** {@code stock + delta} (delta con signo) si la variante está activa y el resultado no es negativo. */
    Optional<Integer> ajustar(long varianteId, int delta);

    /** Reemplaza el stock con bloqueo de fila y devuelve ambos valores para registrar el kardex. */
    Optional<CambioStock> reemplazar(long varianteId, int stock);

    /** {@code stock + cantidad} aunque el producto o la variante estén eliminados (devoluciones). */
    Optional<Integer> reponer(long varianteId, int cantidad);

    /** Stock de una variante activa (para explicar un error). Vacío si no existe o está eliminada. */
    Optional<Integer> stockVariante(long varianteId);

    /** Total del producto (suma de sus variantes activas). */
    Optional<Integer> totalProducto(long productoId);

    /** Variantes activas de un producto activo, por orden. */
    List<Long> variantesActivas(long productoId);

    /** Todas las variantes del producto (también eliminadas), primero las activas, por orden. */
    List<Long> variantesTodas(long productoId);

    record CambioStock(int anterior, int actual) {}
}
