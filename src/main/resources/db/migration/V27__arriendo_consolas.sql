-- Arriendo de consolas: el cliente reserva 30 min o 1 h para jugar en una consola de la tienda.
--   * La unidad es la media hora: una reserva de 1 h toma dos medias horas seguidas.
--   * La tienda abre de martes a domingo; cada consola tiene su horario (hora_desde..hora_hasta).
--   * Un VENDEDOR crea o edita una consola => queda PENDIENTE hasta que un ADMIN la aprueba (no se muestra antes).
--   * Un cumpleaños (tienda cerrada) o un bloqueo del personal deja esas horas sin reservas.

-- Trusted desde PG 13: el dueño de la base puede crearla. Permite EXCLUDE con igualdad (consola) + rango.
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE consola_arriendo (
  id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  nombre             VARCHAR(60)  NOT NULL,
  descripcion        VARCHAR(300),
  precio_media_hora  BIGINT       NOT NULL CHECK (precio_media_hora > 0),
  precio_hora        BIGINT       NOT NULL CHECK (precio_hora > 0),
  hora_desde         TIME         NOT NULL,
  hora_hasta         TIME         NOT NULL,
  activa             BOOLEAN      NOT NULL DEFAULT TRUE,
  aprobacion         VARCHAR(9)   NOT NULL DEFAULT 'PENDIENTE'
    CHECK (aprobacion IN ('PENDIENTE','APROBADO','RECHAZADO')),
  motivo_rechazo     VARCHAR(500),
  solicitado_por     BIGINT REFERENCES usuario(id),
  solicitado_en      TIMESTAMPTZ,
  revisado_por       BIGINT REFERENCES usuario(id),
  revisado_en        TIMESTAMPTZ,
  creado_en          TIMESTAMPTZ  NOT NULL DEFAULT now(),
  actualizado_en     TIMESTAMPTZ  NOT NULL DEFAULT now(),
  eliminado_en       TIMESTAMPTZ,
  -- Horario en medias horas exactas (las reservas parten cada 30 min)
  CONSTRAINT ck_consola_horario CHECK (hora_hasta > hora_desde
    AND EXTRACT(MINUTE FROM hora_desde) IN (0, 30) AND EXTRACT(SECOND FROM hora_desde) = 0
    AND EXTRACT(MINUTE FROM hora_hasta) IN (0, 30) AND EXTRACT(SECOND FROM hora_hasta) = 0),
  CONSTRAINT ck_consola_rechazo CHECK (aprobacion <> 'RECHAZADO' OR motivo_rechazo IS NOT NULL)
);
-- Nombre único entre las vigentes (sin importar mayúsculas)
CREATE UNIQUE INDEX uq_consola_nombre ON consola_arriendo (lower(nombre)) WHERE eliminado_en IS NULL;

CREATE TABLE reserva_consola (
  id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  consola_id      BIGINT       NOT NULL REFERENCES consola_arriendo(id),
  cliente_id      BIGINT       REFERENCES usuario(id),          -- NULL: la tomó el personal en el mostrador
  nombre          VARCHAR(80)  NOT NULL,
  telefono        VARCHAR(20),
  inicio          TIMESTAMPTZ  NOT NULL,
  fin             TIMESTAMPTZ  NOT NULL,
  precio          BIGINT       NOT NULL CHECK (precio > 0),
  estado          VARCHAR(10)  NOT NULL DEFAULT 'RESERVADA'
    CHECK (estado IN ('RESERVADA','CANCELADA')),
  creado_por      BIGINT       NOT NULL REFERENCES usuario(id),
  creado_en       TIMESTAMPTZ  NOT NULL DEFAULT now(),
  cancelada_por   BIGINT       REFERENCES usuario(id),
  cancelada_en    TIMESTAMPTZ,
  CONSTRAINT ck_reserva_duracion CHECK (fin - inicio IN (interval '30 minutes', interval '60 minutes')),
  CONSTRAINT ck_reserva_cancelada CHECK ((estado = 'CANCELADA') = (cancelada_en IS NOT NULL)),
  -- Red final: dos reservas vigentes de la misma consola nunca se traslapan
  CONSTRAINT ex_reserva_consola_traslape
    EXCLUDE USING gist (consola_id WITH =, tstzrange(inicio, fin) WITH &&) WHERE (estado = 'RESERVADA')
);
-- Vista del día del personal y disponibilidad pública
CREATE INDEX ix_reserva_inicio ON reserva_consola (inicio) WHERE estado = 'RESERVADA';
-- "Mis arriendos" del cliente
CREATE INDEX ix_reserva_cliente ON reserva_consola (cliente_id, inicio DESC) WHERE cliente_id IS NOT NULL;

-- Horas que el personal deja sin arriendos (p. ej. durante un torneo). consola_id NULL = todas las consolas.
CREATE TABLE bloqueo_arriendo (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  consola_id  BIGINT       REFERENCES consola_arriendo(id),
  inicio      TIMESTAMPTZ  NOT NULL,
  fin         TIMESTAMPTZ  NOT NULL,
  motivo      VARCHAR(120) NOT NULL,
  creado_por  BIGINT       NOT NULL REFERENCES usuario(id),
  creado_en   TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT ck_bloqueo_rango CHECK (fin > inicio)
);
CREATE INDEX ix_bloqueo_arriendo_inicio ON bloqueo_arriendo (inicio);
