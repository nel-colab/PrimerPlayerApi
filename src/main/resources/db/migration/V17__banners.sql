-- Banners del inicio (publicidad, promociones, anuncios). Máximo 7 en total: lo controla la aplicación.
-- Se muestran en el carrusel solo mientras inicio <= ahora < termino.
CREATE TABLE banner (
  id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  titulo            VARCHAR(80)  NOT NULL,                       -- nombre interno y texto alternativo de la imagen
  imagen_archivo_id UUID         NOT NULL REFERENCES archivo(id),
  url               VARCHAR(300),                                -- ruta interna opcional, p. ej. /catalogo/tcg
  inicio            TIMESTAMPTZ  NOT NULL,
  termino           TIMESTAMPTZ  NOT NULL,
  orden             INTEGER      NOT NULL DEFAULT 0 CHECK (orden BETWEEN 0 AND 9999),
  creado_en         TIMESTAMPTZ  NOT NULL DEFAULT now(),
  actualizado_en    TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT ck_banner_vigencia CHECK (termino > inicio),
  CONSTRAINT ck_banner_url CHECK (url IS NULL OR (url LIKE '/%' AND url NOT LIKE '//%'))
);

CREATE INDEX ix_banner_vigencia ON banner (inicio, termino);
