-- Un mismo código de barras (SKU) puede corresponder a varios productos: el fabricante usa el mismo código para
-- variantes (Battle Deck Sylveon y Battle Deck Umbreon) y para ediciones distintas de un mismo producto.
-- Lo que no puede repetirse es el par SKU + nombre en productos activos. El nombre se compara sin mayúsculas, tildes
-- ni espacios de más: «Battle Deck  Sylveón» y «battle deck sylveon» son el mismo producto.

-- Nombre normalizado para comparar (IMMUTABLE: se usa en un índice).
CREATE OR REPLACE FUNCTION f_nombre_clave(text) RETURNS text
  LANGUAGE sql IMMUTABLE PARALLEL SAFE AS $$ SELECT regexp_replace(public.f_unaccent(lower(btrim($1))), '\s+', ' ', 'g') $$;

DROP INDEX uq_producto_codigo_barras;

CREATE UNIQUE INDEX uq_producto_codigo_nombre ON producto (codigo_barras, public.f_nombre_clave(nombre))
  WHERE codigo_barras IS NOT NULL AND eliminado_en IS NULL;

-- Lectura por pistola en el mostrador y búsqueda por código (ya no es única)
CREATE INDEX ix_producto_codigo_barras ON producto (codigo_barras)
  WHERE codigo_barras IS NOT NULL AND eliminado_en IS NULL;
