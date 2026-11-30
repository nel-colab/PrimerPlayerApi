-- Descuentos por producto en porcentaje, con inicio y término. Solo los crea un ADMIN.
-- Mientras está vigente, el catálogo entrega el precio rebajado (redondeado hacia abajo a la decena) y es el que
-- cobran la tienda web y el mostrador. Un producto no puede tener dos descuentos que se crucen en el tiempo
-- (lo valida el servicio con la fila del producto bloqueada).
CREATE TABLE descuento_producto (
  id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  producto_id   BIGINT      NOT NULL REFERENCES producto(id),
  porcentaje    SMALLINT    NOT NULL CHECK (porcentaje BETWEEN 1 AND 90),
  inicio        TIMESTAMPTZ NOT NULL,
  termino       TIMESTAMPTZ NOT NULL,
  creado_por    BIGINT      NOT NULL REFERENCES usuario(id),
  creado_en     TIMESTAMPTZ NOT NULL DEFAULT now(),
  eliminado_en  TIMESTAMPTZ,                      -- descuento programado que se quitó antes de empezar
  CONSTRAINT ck_descuento_rango CHECK (termino > inicio)
);
-- Vigentes por producto (precio del catálogo y del carrito)
CREATE INDEX ix_descuento_producto ON descuento_producto (producto_id, termino) WHERE eliminado_en IS NULL;
-- Ofertas vigentes de la home (franja con temporizador)
CREATE INDEX ix_descuento_termino ON descuento_producto (termino) WHERE eliminado_en IS NULL;
