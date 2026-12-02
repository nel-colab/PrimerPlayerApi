-- Tipos de producto y editoriales administrables (Configuración de inventario, solo ADMIN).
--   * Un tipo pertenece a una categoría y, opcionalmente, a una franquicia (ETB, UPC → Pokémon; Cajas EB → One Piece)
--     o a una editorial (juegos de mesa). Sin franquicia ni editorial vale para toda la categoría (Sobres, Party).
--   * El producto sigue guardando el tipo en producto.tipo (texto): los filtros, el menú y los enlaces
--     (?tipo=sobres) no cambian. tipo_producto.valor es ese texto y no cambia; nombre es lo que se muestra y se edita.
--   * La editorial de un juego de mesa sigue en producto.marca; la tabla editorial es la lista que se ofrece al cargar.

CREATE TABLE editorial (
  id      SMALLINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  nombre  VARCHAR(60) NOT NULL
);
CREATE UNIQUE INDEX uq_editorial_nombre ON editorial (lower(nombre));

CREATE TABLE tipo_producto (
  id             SMALLINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  categoria_id   SMALLINT    NOT NULL REFERENCES categoria(id),
  franquicia_id  SMALLINT    REFERENCES franquicia(id),
  editorial_id   SMALLINT    REFERENCES editorial(id),
  valor          VARCHAR(40) NOT NULL,
  nombre         VARCHAR(40) NOT NULL,
  orden          SMALLINT    NOT NULL DEFAULT 0 CHECK (orden BETWEEN 0 AND 9999),
  CONSTRAINT ck_tipo_un_ambito CHECK (franquicia_id IS NULL OR editorial_id IS NULL)
);
-- El producto solo guarda el valor: dentro de una categoría cada valor (y cada nombre visible) es único.
CREATE UNIQUE INDEX uq_tipo_valor  ON tipo_producto (categoria_id, lower(valor));
CREATE UNIQUE INDEX uq_tipo_nombre ON tipo_producto (categoria_id, lower(nombre));
-- Saber si una franquicia o editorial está en uso por algún tipo
CREATE INDEX ix_tipo_franquicia ON tipo_producto (franquicia_id) WHERE franquicia_id IS NOT NULL;
CREATE INDEX ix_tipo_editorial  ON tipo_producto (editorial_id)  WHERE editorial_id IS NOT NULL;

-- ---------- Semilla: las listas que tenía el front y lo que ya usan los productos ----------

INSERT INTO tipo_producto (categoria_id, valor, nombre, orden)
SELECT c.id, t.valor, t.nombre, t.orden
FROM (VALUES
  ('tcg', 'sobres', 'Sobres', 10),
  ('tcg', 'mazos', 'Mazos', 20),
  ('tcg', 'cajas', 'Cajas y ETB', 30),
  ('tcg', 'latas', 'Latas y Tins', 40),
  ('tcg', 'portafolios', 'Portafolios y carpetas', 50),
  ('tcg', 'accesorios', 'Protectores y accesorios', 60),
  ('tcg', 'singles', 'Cartas sueltas', 70),
  ('consolas', 'Venta', 'Venta de consolas', 10),
  ('consolas', 'Usadas', 'Consolas usadas', 20),
  ('consolas', 'Arriendo', 'Arriendo', 30),
  ('accesorios-consolas', 'Controles', 'Controles', 10),
  ('accesorios-consolas', 'Audífonos', 'Audífonos', 20),
  ('accesorios-consolas', 'Fundas y protección', 'Fundas y protección', 30),
  ('accesorios-consolas', 'Cargadores y cables', 'Cargadores y cables', 40),
  ('juegos-de-mesa', 'Estrategia', 'Estrategia', 10),
  ('juegos-de-mesa', 'Familiar', 'Familiar', 20),
  ('juegos-de-mesa', 'Party', 'Party', 30),
  ('juegos-de-mesa', 'Cooperativo', 'Cooperativo', 40),
  ('juegos-de-mesa', 'Expansión', 'Expansión', 50)
) AS t (slug, valor, nombre, orden)
JOIN categoria c ON c.slug = t.slug
ON CONFLICT DO NOTHING;

-- Cualquier otro tipo que ya tenga un producto (o una revisión pendiente) queda como tipo general de su categoría.
INSERT INTO tipo_producto (categoria_id, valor, nombre, orden)
SELECT DISTINCT ON (u.categoria_id, lower(u.tipo)) u.categoria_id, u.tipo, u.tipo, 900
FROM (
  SELECT p.categoria_id, btrim(p.tipo) AS tipo FROM producto p
  WHERE btrim(coalesce(p.tipo, '')) <> '' AND length(btrim(p.tipo)) <= 40
  UNION ALL
  SELECT c.id, btrim(r.datos_propuestos ->> 'tipo')
  FROM producto_revision r JOIN categoria c ON c.slug = r.datos_propuestos ->> 'categoria'
  WHERE r.estado = 'PENDIENTE' AND btrim(coalesce(r.datos_propuestos ->> 'tipo', '')) <> ''
    AND length(btrim(r.datos_propuestos ->> 'tipo')) <= 40
) u
ORDER BY u.categoria_id, lower(u.tipo), u.tipo
ON CONFLICT DO NOTHING;

-- Editoriales: las marcas que ya tienen los juegos de mesa.
INSERT INTO editorial (nombre)
SELECT DISTINCT ON (lower(btrim(p.marca))) btrim(p.marca)
FROM producto p JOIN categoria c ON c.id = p.categoria_id
WHERE c.slug = 'juegos-de-mesa' AND btrim(coalesce(p.marca, '')) <> '' AND length(btrim(p.marca)) <= 60
ORDER BY lower(btrim(p.marca)), btrim(p.marca)
ON CONFLICT DO NOTHING;
