-- Arriendo de consolas con cobro: la hora se paga antes de quedar reservada.
--   * Web: va al carrito; al crear el pedido la reserva queda PENDIENTE_PAGO (ocupa el horario mientras el cliente
--     paga en Webpay) y pasa a RESERVADA con el pago, o a CANCELADA si el pedido se rechaza, anula o vence.
--   * Mostrador: es una línea de la venta en mostrador; la reserva nace RESERVADA junto con la venta.
--   * La reserva guarda el pedido que la pagó; el ítem del pedido guarda la consola y el inicio (snapshot) para
--     poder devolverla con un reembolso.

-- ---------- reserva_consola ----------
ALTER TABLE reserva_consola DROP CONSTRAINT reserva_consola_estado_check;
ALTER TABLE reserva_consola ALTER COLUMN estado TYPE VARCHAR(14);
ALTER TABLE reserva_consola ADD CONSTRAINT ck_reserva_estado
  CHECK (estado IN ('PENDIENTE_PAGO', 'RESERVADA', 'CANCELADA'));

ALTER TABLE reserva_consola ADD COLUMN pedido_id BIGINT REFERENCES pedido(id);
-- Confirmar, liberar o devolver las reservas de un pedido
CREATE INDEX ix_reserva_pedido ON reserva_consola (pedido_id) WHERE pedido_id IS NOT NULL;

-- Una reserva pendiente de pago también ocupa el horario
ALTER TABLE reserva_consola DROP CONSTRAINT ex_reserva_consola_traslape;
ALTER TABLE reserva_consola ADD CONSTRAINT ex_reserva_consola_traslape
  EXCLUDE USING gist (consola_id WITH =, tstzrange(inicio, fin) WITH &&) WHERE (estado <> 'CANCELADA');
DROP INDEX ix_reserva_inicio;
CREATE INDEX ix_reserva_inicio ON reserva_consola (inicio) WHERE estado <> 'CANCELADA';

-- ---------- pedido_item: tercer tipo "rental" ----------
ALTER TABLE pedido_item ADD COLUMN consola_id BIGINT REFERENCES consola_arriendo(id);
ALTER TABLE pedido_item ADD COLUMN reserva_inicio TIMESTAMPTZ;

ALTER TABLE pedido_item DROP CONSTRAINT pedido_item_tipo_check;
ALTER TABLE pedido_item ADD CONSTRAINT ck_item_tipo CHECK (tipo IN ('product', 'event', 'rental'));

ALTER TABLE pedido_item DROP CONSTRAINT pedido_item_check;
ALTER TABLE pedido_item ADD CONSTRAINT ck_item_referencia CHECK (
     (tipo = 'product' AND producto_id IS NOT NULL AND evento_id IS NULL AND consola_id IS NULL)
  OR (tipo = 'event'   AND evento_id   IS NOT NULL AND producto_id IS NULL AND consola_id IS NULL)
  OR (tipo = 'rental'  AND consola_id  IS NOT NULL AND reserva_inicio IS NOT NULL
                       AND producto_id IS NULL AND evento_id IS NULL AND cantidad = 1));
