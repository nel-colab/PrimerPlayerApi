-- Variantes de producto: un mismo producto con varios colores, modelos o ediciones (sleeves de distintos colores,
-- Battle Deck Sylveon / Umbreon), cada uno con su stock.
--   * producto.etiqueta_variante: la palabra que elige la vendedora ("Color", "Pokémon", "Edición"…); NULL = el
--     producto no tiene variedad y su única variante no tiene nombre (no se muestra).
--   * Todo producto tiene al menos una variante; el stock vive en producto_variante.
--   * producto.stock queda como total (suma de las variantes activas), mantenido por trigger con deltas: dos ventas
--     simultáneas de variantes distintas nunca dejan un total desactualizado (stock + delta re-lee la fila bloqueada).
--   * movimiento_stock y pedido_item guardan la variante (las filas antiguas quedan con la variante única).

ALTER TABLE producto ADD COLUMN etiqueta_variante VARCHAR(30);

CREATE TABLE producto_variante (
  id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  producto_id    BIGINT       NOT NULL REFERENCES producto(id),
  nombre         VARCHAR(80),                                   -- NULL = variante única sin nombre
  codigo_barras  VARCHAR(14)  CHECK (codigo_barras ~ '^([0-9]{8}|[0-9]{12}|[0-9]{13})$'),
  stock          INTEGER      NOT NULL DEFAULT 0 CHECK (stock >= 0),
  orden          SMALLINT     NOT NULL DEFAULT 0,
  creado_en      TIMESTAMPTZ  NOT NULL DEFAULT now(),
  actualizado_en TIMESTAMPTZ  NOT NULL DEFAULT now(),
  eliminado_en   TIMESTAMPTZ,
  CONSTRAINT ck_variante_nombre CHECK (nombre IS NULL OR length(btrim(nombre)) > 0)
);
CREATE INDEX ix_variante_producto ON producto_variante (producto_id, orden, id) WHERE eliminado_en IS NULL;
-- Dentro de un producto, dos variantes activas no se llaman igual (sin distinguir mayúsculas, tildes ni espacios)
CREATE UNIQUE INDEX uq_variante_nombre ON producto_variante (producto_id, public.f_nombre_clave(nombre))
  WHERE eliminado_en IS NULL AND nombre IS NOT NULL;
-- A lo más una variante sin nombre por producto
CREATE UNIQUE INDEX uq_variante_unica ON producto_variante (producto_id) WHERE eliminado_en IS NULL AND nombre IS NULL;
-- El código de barras propio de una variante identifica a una sola variante activa
CREATE UNIQUE INDEX uq_variante_codigo ON producto_variante (codigo_barras)
  WHERE codigo_barras IS NOT NULL AND eliminado_en IS NULL;

-- Cada producto existente pasa a tener su variante única con el stock que tenía
INSERT INTO producto_variante (producto_id, stock, creado_en, eliminado_en)
SELECT id, stock, creado_en, eliminado_en FROM producto;

-- producto.stock = suma de las variantes activas, por deltas
CREATE FUNCTION f_variante_stock_total() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
  antes   INTEGER := 0;
  despues INTEGER := 0;
BEGIN
  IF TG_OP <> 'INSERT' AND OLD.eliminado_en IS NULL THEN antes := OLD.stock; END IF;
  IF TG_OP <> 'DELETE' AND NEW.eliminado_en IS NULL THEN despues := NEW.stock; END IF;
  IF TG_OP = 'UPDATE' AND NEW.producto_id <> OLD.producto_id THEN
    RAISE EXCEPTION 'Una variante no cambia de producto';
  END IF;
  IF despues <> antes THEN
    UPDATE producto SET stock = stock + (despues - antes)
    WHERE id = CASE WHEN TG_OP = 'DELETE' THEN OLD.producto_id ELSE NEW.producto_id END;
  END IF;
  RETURN NULL;
END $$;

CREATE TRIGGER tg_variante_stock_total AFTER INSERT OR UPDATE OF stock, eliminado_en, producto_id OR DELETE
  ON producto_variante FOR EACH ROW EXECUTE FUNCTION f_variante_stock_total();

-- Todo producto nace con su variante única (también los insertados por scripts con un stock inicial): la variante
-- toma ese stock y se descuenta del total para no contarlo dos veces.
CREATE FUNCTION f_producto_variante_inicial() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  INSERT INTO producto_variante (producto_id, stock, creado_en) VALUES (NEW.id, NEW.stock, NEW.creado_en);
  IF NEW.stock <> 0 THEN
    UPDATE producto SET stock = stock - NEW.stock WHERE id = NEW.id;
  END IF;
  RETURN NULL;
END $$;

CREATE TRIGGER tg_producto_variante_inicial AFTER INSERT ON producto
  FOR EACH ROW EXECUTE FUNCTION f_producto_variante_inicial();

-- Kardex y pedidos por variante (las filas existentes apuntan a la variante única de su producto)
ALTER TABLE movimiento_stock ADD COLUMN variante_id BIGINT REFERENCES producto_variante(id);
UPDATE movimiento_stock m SET variante_id = v.id FROM producto_variante v WHERE v.producto_id = m.producto_id;
CREATE INDEX ix_mov_variante ON movimiento_stock (variante_id) WHERE variante_id IS NOT NULL;

ALTER TABLE pedido_item ADD COLUMN variante_id BIGINT REFERENCES producto_variante(id);
UPDATE pedido_item i SET variante_id = v.id FROM producto_variante v WHERE v.producto_id = i.producto_id;
ALTER TABLE pedido_item ADD CONSTRAINT ck_item_variante CHECK (variante_id IS NULL OR tipo = 'product');
