package cl.primerplayer.inventario.infrastructure.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * UPDATE atómicos sobre {@code producto_variante.stock} (el total de {@code producto.stock} lo mantiene un trigger).
 * Sin {@code @Modifying}: con RETURNING se ejecutan como consulta y devuelven el stock resultante; vacío = 0 filas
 * afectadas. Deben llamarse dentro de una transacción. El {@code CHECK (stock >= 0)} de la base es la red final.
 */
interface StockJpaRepository extends Repository<ProductoStockEntity, Long> {

    @Query(value = """
        UPDATE producto_variante v SET stock = v.stock - :cantidad, actualizado_en = now()
        FROM producto p
        WHERE v.id = :id AND p.id = v.producto_id AND p.eliminado_en IS NULL AND v.eliminado_en IS NULL
          AND v.stock >= :cantidad
        RETURNING v.stock
        """, nativeQuery = true)
    Optional<Integer> descontar(long id, int cantidad);

    @Query(value = """
        UPDATE producto_variante v SET stock = v.stock + :delta, actualizado_en = now()
        FROM producto p
        WHERE v.id = :id AND p.id = v.producto_id AND p.eliminado_en IS NULL AND v.eliminado_en IS NULL
          AND v.stock + :delta >= 0
        RETURNING v.stock
        """, nativeQuery = true)
    Optional<Integer> ajustar(long id, int delta);

    @Query(value = """
        WITH fila AS (
            SELECT v.id, v.stock FROM producto_variante v JOIN producto p ON p.id = v.producto_id
            WHERE v.id = :id AND p.eliminado_en IS NULL AND v.eliminado_en IS NULL
            FOR UPDATE OF v
        ),
        actualizado AS (
            UPDATE producto_variante v SET stock = :nuevoStock, actualizado_en = now()
            FROM fila f
            WHERE v.id = f.id
            RETURNING f.stock AS anterior, v.stock AS actual
        )
        SELECT anterior, actual FROM actualizado
        """, nativeQuery = true)
    Optional<CambioStockFila> reemplazar(long id, int nuevoStock);

    @Query(value = """
        UPDATE producto_variante SET stock = stock + :cantidad, actualizado_en = now()
        WHERE id = :id
        RETURNING stock
        """, nativeQuery = true)
    Optional<Integer> reponer(long id, int cantidad);

    @Query(value = """
        SELECT v.stock FROM producto_variante v JOIN producto p ON p.id = v.producto_id
        WHERE v.id = :id AND p.eliminado_en IS NULL AND v.eliminado_en IS NULL
        """, nativeQuery = true)
    Optional<Integer> stockVariante(long id);

    @Query(value = "SELECT stock FROM producto WHERE id = :id", nativeQuery = true)
    Optional<Integer> totalProducto(long id);

    @Query(value = """
        SELECT v.id FROM producto_variante v JOIN producto p ON p.id = v.producto_id
        WHERE v.producto_id = :productoId AND p.eliminado_en IS NULL AND v.eliminado_en IS NULL
        ORDER BY v.orden, v.id
        """, nativeQuery = true)
    List<Long> variantesActivas(long productoId);

    @Query(value = """
        SELECT id FROM producto_variante WHERE producto_id = :productoId
        ORDER BY (eliminado_en IS NOT NULL), orden, id
        """, nativeQuery = true)
    List<Long> variantesTodas(long productoId);

    interface CambioStockFila {
        int getAnterior();
        int getActual();
    }
}
