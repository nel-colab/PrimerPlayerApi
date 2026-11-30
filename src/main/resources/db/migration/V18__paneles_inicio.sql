-- Paneles de categoría del inicio: accesos con título, ruta interna y una imagen opcional (personaje u objeto)
-- a la izquierda o a la derecha. Máximo 12: lo controla la aplicación.
CREATE TABLE panel_inicio (
  id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  titulo            VARCHAR(60)  NOT NULL,
  url               VARCHAR(300) NOT NULL,                       -- ruta interna, p. ej. /catalogo/tcg
  imagen_archivo_id UUID REFERENCES archivo(id),                 -- opcional: PNG con fondo transparente
  imagen_lado       VARCHAR(9)   NOT NULL DEFAULT 'derecha' CHECK (imagen_lado IN ('izquierda', 'derecha')),
  orden             INTEGER      NOT NULL DEFAULT 0 CHECK (orden BETWEEN 0 AND 9999),
  creado_en         TIMESTAMPTZ  NOT NULL DEFAULT now(),
  actualizado_en    TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT ck_panel_inicio_url CHECK (url LIKE '/%' AND url NOT LIKE '//%')
);

-- Los mismos accesos que el inicio mostraba fijos en el frontend (sin imagen: se suben desde el panel).
INSERT INTO panel_inicio (titulo, url, orden) VALUES
  ('TCG Pokémon', '/catalogo/tcg?franquicia=Pokémon', 10),
  ('Videojuegos', '/catalogo/venta-videojuegos',     20),
  ('Figuras',     '/catalogo/figuras',               30),
  ('Consolas',    '/catalogo/consolas',              40),
  ('Accesorios',  '/catalogo/accesorios-consolas',   50),
  ('Todo TCG',    '/catalogo/tcg',                   60);
