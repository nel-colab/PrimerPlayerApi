-- Reembolsos y cambios presenciales (solo en la tienda, desde el POS).
--
-- Un reembolso devuelve unidades de una venta (de mostrador o web ya entregada) dentro de 30 días. Lo devuelto vale
-- su precio original (snapshot de pedido_item). Ese valor se reparte entre:
--   * monto_cambio: lo que paga parte de la venta de cambio (productos nuevos, venta de mostrador aparte), y
--   * monto_reembolsado: el dinero que se le devuelve al cliente por el medio que elige el vendedor.
-- La venta original no cambia de estado: caja y reportes restan los reembolsos el día en que ocurren.

-- Unidades ya devueltas por ítem. El UPDATE condicional (cantidad_reembolsada + q <= cantidad) impide devolver más
-- de lo vendido aunque dos vendedores registren a la vez; el CHECK es la red final.
ALTER TABLE pedido_item ADD COLUMN cantidad_reembolsada INTEGER NOT NULL DEFAULT 0;
ALTER TABLE pedido_item ADD CONSTRAINT ck_item_cantidad_reembolsada
  CHECK (cantidad_reembolsada >= 0 AND cantidad_reembolsada <= cantidad);

CREATE SEQUENCE reembolso_codigo_seq;      -- RB-<año>-<6 dígitos>
CREATE SEQUENCE nota_credito_codigo_seq;   -- NC-<año>-<6 dígitos>

CREATE TABLE reembolso (
  id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  codigo               VARCHAR(20)  NOT NULL UNIQUE,
  pedido_id            BIGINT       NOT NULL REFERENCES pedido(id),
  tipo                 VARCHAR(10)  NOT NULL CHECK (tipo IN ('DEVOLUCION','CAMBIO')),
  motivo               VARCHAR(500) NOT NULL CHECK (length(btrim(motivo)) >= 3),
  monto_items          BIGINT       NOT NULL CHECK (monto_items >= 0),        -- valor de lo devuelto
  monto_cambio         BIGINT       NOT NULL DEFAULT 0 CHECK (monto_cambio >= 0),
  monto_reembolsado    BIGINT       NOT NULL CHECK (monto_reembolsado >= 0),
  medio                VARCHAR(16)  CHECK (medio IN ('efectivo','transferencia','debito','credito','prepago',
                                                     'nota-credito')),
  referencia           VARCHAR(60),                                           -- n° de operación, voucher, etc.
  nota_credito_codigo  VARCHAR(20)  UNIQUE,
  venta_cambio_id      BIGINT       UNIQUE REFERENCES pedido(id),
  usuario_id           BIGINT       NOT NULL REFERENCES usuario(id),
  idempotency_key      UUID         NOT NULL UNIQUE,
  idempotency_hash     CHAR(64)     NOT NULL,
  creado_en            TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT ck_reembolso_reparto  CHECK (monto_items = monto_cambio + monto_reembolsado),
  CONSTRAINT ck_reembolso_medio    CHECK ((monto_reembolsado > 0) = (medio IS NOT NULL)),
  CONSTRAINT ck_reembolso_cambio   CHECK ((tipo = 'CAMBIO') = (venta_cambio_id IS NOT NULL)),
  CONSTRAINT ck_reembolso_devolucion CHECK (tipo = 'CAMBIO' OR monto_cambio = 0),
  CONSTRAINT ck_reembolso_nota     CHECK ((medio = 'nota-credito') = (nota_credito_codigo IS NOT NULL))
);
CREATE INDEX ix_reembolso_pedido ON reembolso (pedido_id);
CREATE INDEX ix_reembolso_dia    ON reembolso (creado_en);   -- caja y reportes suman por día

CREATE TABLE reembolso_item (
  id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  reembolso_id    BIGINT      NOT NULL REFERENCES reembolso(id),
  pedido_item_id  BIGINT      NOT NULL REFERENCES pedido_item(id),
  cantidad        INTEGER     NOT NULL CHECK (cantidad > 0),
  monto           BIGINT      NOT NULL CHECK (monto >= 0),          -- cantidad × precio unitario original
  -- BUENO repone stock; DANADO no (merma). Los cupos de eventos no tienen estado: siempre se liberan.
  estado          VARCHAR(6)  CHECK (estado IN ('BUENO','DANADO')),
  UNIQUE (reembolso_id, pedido_item_id)
);
CREATE INDEX ix_reembolso_item_reembolso ON reembolso_item (reembolso_id);

-- Kardex: entrada por devolución en buen estado.
ALTER TABLE movimiento_stock DROP CONSTRAINT movimiento_stock_tipo_check;
ALTER TABLE movimiento_stock ADD CONSTRAINT movimiento_stock_tipo_check CHECK (tipo IN
  ('VENTA_WEB','VENTA_MOSTRADOR','AJUSTE','ANULACION','RESERVA_EXPIRADA','INGRESO','DEVOLUCION'));

-- Pago "cambio": la parte de la venta de cambio cubierta con lo devuelto. Solo lo registra el servidor.
ALTER TABLE pago DROP CONSTRAINT pago_metodo_check;
ALTER TABLE pago ADD CONSTRAINT pago_metodo_check CHECK (metodo IN ('efectivo','debito','credito','prepago',
  'transferencia','cartas-tcg','nota-credito','tarjeta-credito','webpay','cambio'));

-- El cierre guarda también los reembolsos del día (los cierres anteriores quedan en 0).
ALTER TABLE cierre_caja ADD COLUMN total_reembolsos  BIGINT  NOT NULL DEFAULT 0 CHECK (total_reembolsos >= 0);
ALTER TABLE cierre_caja ADD COLUMN numero_reembolsos INTEGER NOT NULL DEFAULT 0 CHECK (numero_reembolsos >= 0);
ALTER TABLE cierre_caja ADD COLUMN reembolsos        JSONB   NOT NULL DEFAULT '{}';   -- {"efectivo": 5000, ...}
