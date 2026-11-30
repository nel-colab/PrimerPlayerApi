-- Aprobación de descuentos (igual que los productos): lo que propone un VENDEDOR no cambia precios hasta que un ADMIN
-- lo aprueba. Los descuentos existentes los creó un ADMIN: quedan APROBADO (DEFAULT).
--   * Descuento nuevo propuesto: aprobacion = PENDIENTE (no rige); al aprobar pasa a APROBADO, al rechazar a RECHAZADO.
--   * Cambio de % propuesto sobre uno aprobado: porcentaje_propuesto (sigue rigiendo porcentaje); al aprobar se copia.
ALTER TABLE descuento_producto
  ADD COLUMN aprobacion VARCHAR(9) NOT NULL DEFAULT 'APROBADO'
    CHECK (aprobacion IN ('PENDIENTE','APROBADO','RECHAZADO')),
  ADD COLUMN porcentaje_propuesto SMALLINT CHECK (porcentaje_propuesto BETWEEN 1 AND 90),
  ADD COLUMN solicitado_por BIGINT REFERENCES usuario(id),
  ADD COLUMN solicitado_en  TIMESTAMPTZ,
  ADD COLUMN revisado_por   BIGINT REFERENCES usuario(id),
  ADD COLUMN revisado_en    TIMESTAMPTZ,
  ADD COLUMN motivo_rechazo VARCHAR(500);

ALTER TABLE descuento_producto
  -- Un cambio de % solo se propone sobre un descuento ya aprobado
  ADD CONSTRAINT ck_descuento_propuesto CHECK (porcentaje_propuesto IS NULL OR aprobacion = 'APROBADO'),
  ADD CONSTRAINT ck_descuento_rechazo CHECK (aprobacion <> 'RECHAZADO' OR motivo_rechazo IS NOT NULL),
  -- Toda propuesta pendiente dice quién la hizo
  ADD CONSTRAINT ck_descuento_solicitud CHECK (
    (aprobacion <> 'PENDIENTE' AND porcentaje_propuesto IS NULL) OR solicitado_por IS NOT NULL);

-- Bandeja del ADMIN: propuestas pendientes
CREATE INDEX ix_descuento_pendiente ON descuento_producto (solicitado_en)
  WHERE eliminado_en IS NULL AND (aprobacion = 'PENDIENTE' OR porcentaje_propuesto IS NOT NULL);
