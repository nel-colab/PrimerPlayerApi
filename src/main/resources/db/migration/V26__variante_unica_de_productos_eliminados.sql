-- V25 copió la eliminación de los productos ya eliminados a su variante única. La eliminación es del producto: su
-- variante queda activa para que el total siga cuadrando (p. ej. al devolver una venta antigua de ese producto).
-- Primero se descuenta del total lo que el trigger volverá a sumar al reactivar la variante.
WITH unicas AS (
  SELECT v.id, v.producto_id, v.stock
  FROM producto_variante v JOIN producto p ON p.id = v.producto_id
  WHERE p.eliminado_en IS NOT NULL AND v.eliminado_en IS NOT NULL AND v.nombre IS NULL
    AND NOT EXISTS (SELECT 1 FROM producto_variante o WHERE o.producto_id = v.producto_id AND o.eliminado_en IS NULL)
)
UPDATE producto p SET stock = p.stock - u.stock FROM unicas u WHERE p.id = u.producto_id;

UPDATE producto_variante v SET eliminado_en = NULL
FROM producto p
WHERE p.id = v.producto_id AND p.eliminado_en IS NOT NULL AND v.eliminado_en IS NOT NULL AND v.nombre IS NULL
  AND NOT EXISTS (SELECT 1 FROM producto_variante o WHERE o.producto_id = v.producto_id AND o.eliminado_en IS NULL);
