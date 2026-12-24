-- Concursos: sorteo promocional asociado a un producto (un sticker de la tienda). Cada unidad pagada = un boleto.
--
-- La base es la que garantiza que nadie altere un concurso, ni con SQL directo desde la cuenta de la aplicación:
--   * publicado, las reglas ya no cambian y los estados solo avanzan;
--   * los boletos son un registro que solo crece (cada fila lleva la huella SHA-256 de la anterior);
--   * la huella de la lista final la vuelve a calcular la propia base;
--   * el resultado se escribe una sola vez.
-- No existe ninguna columna de probabilidad ni de peso: todos los boletos valen lo mismo.

CREATE SEQUENCE concurso_codigo_seq;   -- PPC-<año>-<3 dígitos>

CREATE TABLE concurso (
  id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  codigo             VARCHAR(20)  NOT NULL UNIQUE,
  titulo             VARCHAR(120) NOT NULL,
  descripcion        TEXT         NOT NULL DEFAULT '',
  premio             VARCHAR(200) NOT NULL,
  premio_valor       BIGINT       NOT NULL CHECK (premio_valor > 0),
  premio_imagen_url  VARCHAR(500) CHECK (premio_imagen_url ~ '^https?://'),
  producto_id        BIGINT       NOT NULL REFERENCES producto(id),
  producto_nombre    VARCHAR(200) NOT NULL,             -- snapshot al guardar y al publicar
  producto_precio    BIGINT       NOT NULL CHECK (producto_precio > 0),
  bases              TEXT         NOT NULL,
  ganadores          INTEGER      NOT NULL CHECK (ganadores BETWEEN 1 AND 20),
  inicia_en          TIMESTAMPTZ  NOT NULL,
  cierra_en          TIMESTAMPTZ  NOT NULL,
  sorteo_en          TIMESTAMPTZ  NOT NULL,
  tematica           VARCHAR(8)   NOT NULL             -- animación; solo cambia el dibujo
                     CHECK (tematica IN ('PATOS','MAZMORRA','KARTS','TORRE')),
  estado             VARCHAR(9)   NOT NULL DEFAULT 'BORRADOR'
                     CHECK (estado IN ('BORRADOR','PUBLICADO','CERRADO','SORTEADO','CANCELADO')),
  creado_por         BIGINT       NOT NULL REFERENCES usuario(id),
  creado_en          TIMESTAMPTZ  NOT NULL DEFAULT now(),
  actualizado_en     TIMESTAMPTZ  NOT NULL DEFAULT now(),
  -- al publicar
  publicado_en       TIMESTAMPTZ,
  publicado_por      BIGINT REFERENCES usuario(id),
  ronda              BIGINT,                            -- ronda de drand quicknet comprometida de antemano
  reglas             TEXT,                              -- texto canónico que se firma con huella_reglas
  huella_reglas      CHAR(64),
  -- al cerrar
  cerrado_en         TIMESTAMPTZ,
  ronda_final        BIGINT,                            -- = ronda, salvo que el cierre haya llegado tarde
  total_boletos      INTEGER,
  huella_lista       CHAR(64),
  -- al sortear
  sorteado_en        TIMESTAMPTZ,
  numero_publico     CHAR(64),
  firma_publica      CHAR(96),
  cancelado_en       TIMESTAMPTZ,
  CONSTRAINT ck_concurso_fechas CHECK (inicia_en < cierra_en AND cierra_en < sorteo_en),
  CONSTRAINT ck_concurso_publicado CHECK (estado IN ('BORRADOR','CANCELADO')
      OR (publicado_en IS NOT NULL AND publicado_por IS NOT NULL AND ronda IS NOT NULL AND reglas IS NOT NULL
          AND huella_reglas IS NOT NULL)),
  CONSTRAINT ck_concurso_cerrado CHECK (estado NOT IN ('CERRADO','SORTEADO')
      OR (cerrado_en IS NOT NULL AND ronda_final IS NOT NULL AND total_boletos IS NOT NULL
          AND huella_lista IS NOT NULL)),
  CONSTRAINT ck_concurso_sorteado CHECK ((estado = 'SORTEADO') = (sorteado_en IS NOT NULL)
      AND (sorteado_en IS NULL OR (numero_publico IS NOT NULL AND firma_publica IS NOT NULL)))
);
-- Un producto participa en un solo concurso abierto: así una unidad nunca vale en dos.
CREATE UNIQUE INDEX uq_concurso_producto_abierto ON concurso (producto_id) WHERE estado = 'PUBLICADO';
CREATE INDEX ix_concurso_estado ON concurso (estado, sorteo_en);

-- Dueño de los boletos: el cliente (web) o la venta de mostrador (se identifica aparte). El código es público.
CREATE TABLE concurso_participante (
  id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  concurso_id  BIGINT      NOT NULL REFERENCES concurso(id),
  codigo       VARCHAR(10) NOT NULL,
  cliente_id   BIGINT REFERENCES usuario(id),
  pedido_id    BIGINT REFERENCES pedido(id),
  creado_en    TIMESTAMPTZ NOT NULL,
  CONSTRAINT ck_participante_dueno CHECK ((cliente_id IS NULL) <> (pedido_id IS NULL)),
  UNIQUE (concurso_id, codigo),
  UNIQUE (concurso_id, cliente_id),
  UNIQUE (concurso_id, pedido_id)
);
CREATE INDEX ix_participante_cliente ON concurso_participante (cliente_id) WHERE cliente_id IS NOT NULL;

-- Datos de contacto de una venta de mostrador: se registran una sola vez y antes del cierre. Se pueden borrar después
-- del sorteo (protección de datos), nunca cambiar.
CREATE TABLE concurso_contacto (
  participante_id  BIGINT       PRIMARY KEY REFERENCES concurso_participante(id),
  nombre           VARCHAR(120) NOT NULL,
  correo           CITEXT       NOT NULL,
  telefono         VARCHAR(20)  NOT NULL,
  rut              VARCHAR(12)  NOT NULL,
  registrado_por   BIGINT       NOT NULL REFERENCES usuario(id),
  creado_en        TIMESTAMPTZ  NOT NULL
);

-- Registro encadenado: EMISION crea un boleto; ANULACION lo quita (devolución antes del cierre).
CREATE TABLE concurso_movimiento (
  id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  concurso_id      BIGINT      NOT NULL REFERENCES concurso(id),
  secuencia        INTEGER     NOT NULL CHECK (secuencia > 0),
  tipo             VARCHAR(9)  NOT NULL CHECK (tipo IN ('EMISION','ANULACION')),
  boleto           INTEGER     NOT NULL CHECK (boleto > 0),
  participante_id  BIGINT      NOT NULL REFERENCES concurso_participante(id),
  pedido_item_id   BIGINT      NOT NULL REFERENCES pedido_item(id),
  unidad           INTEGER     NOT NULL CHECK (unidad > 0),
  momento_ms       BIGINT      NOT NULL,
  huella_anterior  CHAR(64)    NOT NULL,
  huella           CHAR(64)    NOT NULL,
  UNIQUE (concurso_id, secuencia),
  UNIQUE (concurso_id, boleto, tipo),
  UNIQUE (concurso_id, pedido_item_id, unidad, tipo)     -- una unidad vendida nunca da dos boletos
);
CREATE INDEX ix_movimiento_participante ON concurso_movimiento (participante_id);

CREATE TABLE concurso_resultado (
  concurso_id      BIGINT     NOT NULL REFERENCES concurso(id),
  puesto           INTEGER    NOT NULL CHECK (puesto > 0),
  tipo             VARCHAR(8) NOT NULL CHECK (tipo IN ('GANADOR','SUPLENTE')),
  boleto           INTEGER    NOT NULL,
  participante_id  BIGINT     NOT NULL REFERENCES concurso_participante(id),
  puntaje          CHAR(64)   NOT NULL,
  PRIMARY KEY (concurso_id, puesto),
  UNIQUE (concurso_id, boleto),
  UNIQUE (concurso_id, participante_id)
);

-- ---------- candados ----------

CREATE FUNCTION concurso_solo_avanza() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
  v_total  INTEGER;
  v_huella TEXT;
BEGIN
  IF TG_OP = 'DELETE' THEN
    IF OLD.estado <> 'BORRADOR' THEN
      RAISE EXCEPTION 'concurso %: publicado, no se puede borrar', OLD.codigo USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN OLD;
  END IF;

  IF OLD.estado = 'BORRADOR' THEN
    IF NEW.estado NOT IN ('BORRADOR','PUBLICADO') THEN
      RAISE EXCEPTION 'concurso %: transición inválida', OLD.codigo USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.estado = 'PUBLICADO'
       AND NEW.huella_reglas IS DISTINCT FROM encode(sha256(convert_to(NEW.reglas, 'UTF8')), 'hex') THEN
      RAISE EXCEPTION 'concurso %: la huella de las reglas no corresponde', OLD.codigo USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NEW;
  END IF;

  -- Publicado: todo lo anunciado queda fijo.
  IF (NEW.codigo, NEW.tematica, NEW.titulo, NEW.descripcion, NEW.premio, NEW.premio_valor, NEW.premio_imagen_url, NEW.producto_id,
      NEW.producto_nombre, NEW.producto_precio, NEW.bases, NEW.ganadores, NEW.inicia_en, NEW.cierra_en, NEW.sorteo_en,
      NEW.creado_por, NEW.creado_en, NEW.publicado_en, NEW.publicado_por, NEW.ronda, NEW.reglas, NEW.huella_reglas)
     IS DISTINCT FROM
     (OLD.codigo, OLD.tematica, OLD.titulo, OLD.descripcion, OLD.premio, OLD.premio_valor, OLD.premio_imagen_url, OLD.producto_id,
      OLD.producto_nombre, OLD.producto_precio, OLD.bases, OLD.ganadores, OLD.inicia_en, OLD.cierra_en, OLD.sorteo_en,
      OLD.creado_por, OLD.creado_en, OLD.publicado_en, OLD.publicado_por, OLD.ronda, OLD.reglas, OLD.huella_reglas) THEN
    RAISE EXCEPTION 'concurso %: publicado, sus reglas no cambian', OLD.codigo USING ERRCODE = 'restrict_violation';
  END IF;

  IF OLD.estado = 'PUBLICADO' AND NEW.estado = 'CANCELADO' THEN
    IF EXISTS (SELECT 1 FROM concurso_movimiento WHERE concurso_id = OLD.id) THEN
      RAISE EXCEPTION 'concurso %: ya tiene boletos, no se puede cancelar', OLD.codigo USING ERRCODE = 'restrict_violation';
    END IF;
  ELSIF OLD.estado = 'PUBLICADO' AND NEW.estado = 'CERRADO' THEN
    SELECT count(*), encode(sha256(convert_to(
             coalesce(string_agg(m.boleto || ';' || p.codigo, E'\n' ORDER BY m.boleto), ''), 'UTF8')), 'hex')
      INTO v_total, v_huella
      FROM concurso_movimiento m JOIN concurso_participante p ON p.id = m.participante_id
     WHERE m.concurso_id = OLD.id AND m.tipo = 'EMISION'
       AND NOT EXISTS (SELECT 1 FROM concurso_movimiento a
                        WHERE a.concurso_id = m.concurso_id AND a.boleto = m.boleto AND a.tipo = 'ANULACION');
    IF NEW.total_boletos IS DISTINCT FROM v_total OR NEW.huella_lista IS DISTINCT FROM v_huella THEN
      RAISE EXCEPTION 'concurso %: la lista no corresponde a los boletos', OLD.codigo USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.cerrado_en < OLD.cierra_en THEN
      RAISE EXCEPTION 'concurso %: no se cierra antes de su hora', OLD.codigo USING ERRCODE = 'restrict_violation';
    END IF;
    -- La ronda anunciada solo se reemplaza si la lista se congeló cuando esa ronda ya era (o iba a ser) conocida.
    IF NEW.ronda_final IS DISTINCT FROM OLD.ronda AND NEW.cerrado_en < OLD.sorteo_en - interval '1 minute' THEN
      RAISE EXCEPTION 'concurso %: la ronda anunciada no cambia', OLD.codigo USING ERRCODE = 'restrict_violation';
    END IF;
  ELSIF OLD.estado = 'CERRADO' AND NEW.estado = 'SORTEADO' THEN
    IF (NEW.cerrado_en, NEW.ronda_final, NEW.total_boletos, NEW.huella_lista)
       IS DISTINCT FROM (OLD.cerrado_en, OLD.ronda_final, OLD.total_boletos, OLD.huella_lista) THEN
      RAISE EXCEPTION 'concurso %: la lista ya está cerrada', OLD.codigo USING ERRCODE = 'restrict_violation';
    END IF;
  ELSE
    RAISE EXCEPTION 'concurso %: % no se modifica', OLD.codigo, OLD.estado USING ERRCODE = 'restrict_violation';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tg_concurso_solo_avanza BEFORE UPDATE OR DELETE ON concurso
  FOR EACH ROW EXECUTE FUNCTION concurso_solo_avanza();

CREATE FUNCTION concurso_inmutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION '%: los registros de un concurso no se modifican ni se borran', TG_TABLE_NAME
    USING ERRCODE = 'restrict_violation';
END $$;
CREATE TRIGGER tg_movimiento_inmutable BEFORE UPDATE OR DELETE ON concurso_movimiento
  FOR EACH ROW EXECUTE FUNCTION concurso_inmutable();
CREATE TRIGGER tg_resultado_inmutable BEFORE UPDATE OR DELETE ON concurso_resultado
  FOR EACH ROW EXECUTE FUNCTION concurso_inmutable();
CREATE TRIGGER tg_participante_inmutable BEFORE UPDATE OR DELETE ON concurso_participante
  FOR EACH ROW EXECUTE FUNCTION concurso_inmutable();
CREATE TRIGGER tg_contacto_inmutable BEFORE UPDATE ON concurso_contacto
  FOR EACH ROW EXECUTE FUNCTION concurso_inmutable();
CREATE TRIGGER tg_concurso_sin_truncate BEFORE TRUNCATE ON concurso
  FOR EACH STATEMENT EXECUTE FUNCTION concurso_inmutable();
CREATE TRIGGER tg_movimiento_sin_truncate BEFORE TRUNCATE ON concurso_movimiento
  FOR EACH STATEMENT EXECUTE FUNCTION concurso_inmutable();
CREATE TRIGGER tg_resultado_sin_truncate BEFORE TRUNCATE ON concurso_resultado
  FOR EACH STATEMENT EXECUTE FUNCTION concurso_inmutable();
CREATE TRIGGER tg_participante_sin_truncate BEFORE TRUNCATE ON concurso_participante
  FOR EACH STATEMENT EXECUTE FUNCTION concurso_inmutable();

-- Cada movimiento debe continuar la cadena y llegar mientras el concurso está abierto.
CREATE FUNCTION concurso_encadenar() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
  c          RECORD;
  v_secuencia INTEGER;
  v_anterior TEXT;
  v_codigo   TEXT;
BEGIN
  SELECT codigo, estado, huella_reglas INTO c FROM concurso WHERE id = NEW.concurso_id FOR UPDATE;
  IF c.estado <> 'PUBLICADO' THEN
    RAISE EXCEPTION 'concurso %: % ya no recibe boletos', c.codigo, c.estado USING ERRCODE = 'restrict_violation';
  END IF;
  SELECT secuencia, huella INTO v_secuencia, v_anterior FROM concurso_movimiento
   WHERE concurso_id = NEW.concurso_id ORDER BY secuencia DESC LIMIT 1;
  SELECT codigo INTO v_codigo FROM concurso_participante
   WHERE id = NEW.participante_id AND concurso_id = NEW.concurso_id;
  IF v_codigo IS NULL
     OR NEW.secuencia <> coalesce(v_secuencia, 0) + 1
     OR NEW.huella_anterior <> coalesce(v_anterior, c.huella_reglas)
     OR NEW.huella <> encode(sha256(convert_to(concat_ws('|', NEW.huella_anterior, c.codigo, NEW.secuencia, NEW.tipo,
                                                         NEW.boleto, v_codigo, NEW.momento_ms), 'UTF8')), 'hex') THEN
    RAISE EXCEPTION 'concurso %: el movimiento % rompe la cadena', c.codigo, NEW.secuencia
      USING ERRCODE = 'restrict_violation';
  END IF;
  IF NEW.tipo = 'ANULACION' AND NOT EXISTS (
       SELECT 1 FROM concurso_movimiento WHERE concurso_id = NEW.concurso_id AND boleto = NEW.boleto
          AND tipo = 'EMISION' AND participante_id = NEW.participante_id AND pedido_item_id = NEW.pedido_item_id
          AND unidad = NEW.unidad) THEN
    RAISE EXCEPTION 'concurso %: el boleto % no existe', c.codigo, NEW.boleto USING ERRCODE = 'restrict_violation';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tg_movimiento_encadenar BEFORE INSERT ON concurso_movimiento
  FOR EACH ROW EXECUTE FUNCTION concurso_encadenar();

-- El resultado solo se escribe entre el cierre y el sorteo; el contacto, solo con el concurso abierto.
CREATE FUNCTION concurso_exige_estado() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
  v_estado TEXT;
BEGIN
  IF TG_TABLE_NAME = 'concurso_resultado' THEN
    SELECT estado INTO v_estado FROM concurso WHERE id = NEW.concurso_id FOR UPDATE;
  ELSIF TG_OP = 'DELETE' THEN
    SELECT c.estado INTO v_estado FROM concurso c JOIN concurso_participante p ON p.concurso_id = c.id
     WHERE p.id = OLD.participante_id;
  ELSE
    SELECT c.estado INTO v_estado FROM concurso c JOIN concurso_participante p ON p.concurso_id = c.id
     WHERE p.id = NEW.participante_id FOR UPDATE OF c;
  END IF;
  IF v_estado IS DISTINCT FROM TG_ARGV[0] THEN
    RAISE EXCEPTION '%: no se permite con el concurso %', TG_TABLE_NAME, v_estado USING ERRCODE = 'restrict_violation';
  END IF;
  RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END $$;
CREATE TRIGGER tg_resultado_estado BEFORE INSERT ON concurso_resultado
  FOR EACH ROW EXECUTE FUNCTION concurso_exige_estado('CERRADO');
CREATE TRIGGER tg_contacto_estado BEFORE INSERT ON concurso_contacto
  FOR EACH ROW EXECUTE FUNCTION concurso_exige_estado('PUBLICADO');
CREATE TRIGGER tg_contacto_borrado BEFORE DELETE ON concurso_contacto
  FOR EACH ROW EXECUTE FUNCTION concurso_exige_estado('SORTEADO');
