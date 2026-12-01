-- Aprobación de lo que propone un DISENADOR en banners, paneles del inicio y eventos (igual que productos y
-- descuentos): no se publica hasta que un ADMIN lo aprueba. Lo existente lo creó la tienda: queda APROBADO (DEFAULT).
--   * Alta propuesta: aprobacion = PENDIENTE (no se muestra en la web); al aprobar pasa a APROBADO, al rechazar a
--     RECHAZADO (con motivo).
--   * Edición propuesta sobre uno APROBADO: propuesta = JSON con los datos nuevos; sigue rigiendo lo aprobado hasta
--     que el ADMIN la aprueba (se copian) o la rechaza (se descarta, con motivo).

ALTER TABLE banner
  ADD COLUMN aprobacion VARCHAR(9) NOT NULL DEFAULT 'APROBADO'
    CHECK (aprobacion IN ('PENDIENTE','APROBADO','RECHAZADO')),
  ADD COLUMN propuesta      JSONB,
  ADD COLUMN solicitado_por BIGINT REFERENCES usuario(id),
  ADD COLUMN solicitado_en  TIMESTAMPTZ,
  ADD COLUMN revisado_por   BIGINT REFERENCES usuario(id),
  ADD COLUMN revisado_en    TIMESTAMPTZ,
  ADD COLUMN motivo_rechazo VARCHAR(500),
  ADD CONSTRAINT ck_banner_propuesta CHECK (propuesta IS NULL OR aprobacion = 'APROBADO'),
  ADD CONSTRAINT ck_banner_rechazo   CHECK (aprobacion <> 'RECHAZADO' OR motivo_rechazo IS NOT NULL),
  ADD CONSTRAINT ck_banner_solicitud CHECK ((aprobacion <> 'PENDIENTE' AND propuesta IS NULL) OR solicitado_por IS NOT NULL);

ALTER TABLE panel_inicio
  ADD COLUMN aprobacion VARCHAR(9) NOT NULL DEFAULT 'APROBADO'
    CHECK (aprobacion IN ('PENDIENTE','APROBADO','RECHAZADO')),
  ADD COLUMN propuesta      JSONB,
  ADD COLUMN solicitado_por BIGINT REFERENCES usuario(id),
  ADD COLUMN solicitado_en  TIMESTAMPTZ,
  ADD COLUMN revisado_por   BIGINT REFERENCES usuario(id),
  ADD COLUMN revisado_en    TIMESTAMPTZ,
  ADD COLUMN motivo_rechazo VARCHAR(500),
  ADD CONSTRAINT ck_panel_propuesta CHECK (propuesta IS NULL OR aprobacion = 'APROBADO'),
  ADD CONSTRAINT ck_panel_rechazo   CHECK (aprobacion <> 'RECHAZADO' OR motivo_rechazo IS NOT NULL),
  ADD CONSTRAINT ck_panel_solicitud CHECK ((aprobacion <> 'PENDIENTE' AND propuesta IS NULL) OR solicitado_por IS NOT NULL);

ALTER TABLE evento
  ADD COLUMN aprobacion VARCHAR(9) NOT NULL DEFAULT 'APROBADO'
    CHECK (aprobacion IN ('PENDIENTE','APROBADO','RECHAZADO')),
  ADD COLUMN propuesta      JSONB,
  ADD COLUMN solicitado_por BIGINT REFERENCES usuario(id),
  ADD COLUMN solicitado_en  TIMESTAMPTZ,
  ADD COLUMN revisado_por   BIGINT REFERENCES usuario(id),
  ADD COLUMN revisado_en    TIMESTAMPTZ,
  ADD COLUMN motivo_rechazo VARCHAR(500),
  ADD CONSTRAINT ck_evento_propuesta CHECK (propuesta IS NULL OR aprobacion = 'APROBADO'),
  ADD CONSTRAINT ck_evento_rechazo   CHECK (aprobacion <> 'RECHAZADO' OR motivo_rechazo IS NOT NULL),
  ADD CONSTRAINT ck_evento_solicitud CHECK ((aprobacion <> 'PENDIENTE' AND propuesta IS NULL) OR solicitado_por IS NOT NULL),
  -- Red final: un evento que nunca se aprobó no puede estar publicado (la web solo muestra publicados)
  ADD CONSTRAINT ck_evento_publicado_aprobado CHECK (aprobacion = 'APROBADO' OR NOT publicado);

-- Bandeja del ADMIN: lo que espera revisión
CREATE INDEX ix_banner_por_revisar ON banner (solicitado_en) WHERE aprobacion = 'PENDIENTE' OR propuesta IS NOT NULL;
CREATE INDEX ix_panel_por_revisar  ON panel_inicio (solicitado_en) WHERE aprobacion = 'PENDIENTE' OR propuesta IS NOT NULL;
CREATE INDEX ix_evento_por_revisar ON evento (solicitado_en)
  WHERE eliminado_en IS NULL AND (aprobacion = 'PENDIENTE' OR propuesta IS NOT NULL);
