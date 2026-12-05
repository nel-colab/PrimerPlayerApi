-- Fotos de producto: hasta 10 por producto (antes 5) y una foto opcional por variante.
--   * La foto de una variante se muestra como imagen principal cuando el cliente elige esa variante.
--   * Igual que las fotos del producto: un archivo subido (archivo_id) o una URL https externa, nunca ambas.

ALTER TABLE producto_imagen DROP CONSTRAINT producto_imagen_posicion_check;
ALTER TABLE producto_imagen ADD CONSTRAINT ck_imagen_posicion CHECK (posicion BETWEEN 0 AND 9);   -- máx. 10

ALTER TABLE producto_variante ADD COLUMN imagen_archivo_id UUID REFERENCES archivo(id);
ALTER TABLE producto_variante ADD COLUMN imagen_url VARCHAR(500) CHECK (imagen_url ~ '^https://');
ALTER TABLE producto_variante ADD CONSTRAINT ck_variante_una_imagen
  CHECK (imagen_archivo_id IS NULL OR imagen_url IS NULL);
