-- =====================================================================================================
-- Primer Player · 04 · Ventas de prueba para verificar el panel de estadísticas (SOLO DESARROLLO LOCAL)
--
-- Agrega ventas con código EST-xxxxxx en fechas FIJAS de 2026 (enero a agosto, meses que los datos demo del
-- script 02 no cubren). Es idempotente: al empezar borra las EST-* anteriores. No toca stock ni caja: solo
-- pedido, pedido_item y pago (lo único que leen los reportes).
--
-- Contiene un escenario con resultado CONOCIDO (sábado 14-03-2026, hora de Chile) para comparar con la API:
--   · día 13-03: 2 ventas = $60.000 (una a las 23:50: no debe pasar al 14).
--   · día 14-03: 5 ventas válidas = $117.000, ticket $23.400, productos $107.000, eventos $10.000,
--     tienda $90.000, web $27.000, variación +95,0 % vs. el 13.
--     Por método: efectivo 2 / $45.000 · webpay 2 / $27.000 · crédito 1 / $25.000 · débito 1 / $20.000
--     (la venta mixta cuenta en efectivo y en débito).
--     Por hora: 0 h 1/$25.000 · 10 h 2/$65.000 · 15 h 1/$15.000 · 23 h 1/$12.000.
--     Top por unidades: A 3 u/$45.000 · C 3 u/$12.000 · B 2 u/$50.000 · evento 2 u/$10.000.
--     Además una ANULADA ($50.000) y una PENDIENTE_PAGO ($99.000) que NO deben contar.
--   · 31-03 a las 23:45: $8.000 (debe quedar en marzo, día 31).
--   · Marzo completo: 8 ventas = $185.000, ticket $23.125.
-- El resto de enero a agosto (salvo marzo) se rellena de forma determinista para ver los gráficos con forma.
--
-- Uso (Git Bash, desde la raíz del proyecto, con datos demo cargados):
--   docker compose exec -T postgres psql -U pp -d primerplayer -v ON_ERROR_STOP=1 < scripts/db/04-ventas-estadisticas.sql
-- Para quitarlas: DELETE de pago, pedido_item y pedido con codigo LIKE 'EST-%' (o volver a correr 01 + 02).
-- =====================================================================================================

BEGIN;

DO $$
BEGIN
  IF current_database() <> 'primerplayer' THEN
    RAISE EXCEPTION 'Solo para la base local "primerplayer"; estás en "%".', current_database();
  END IF;
  IF (SELECT count(*) FROM producto) < 3 OR NOT EXISTS (SELECT 1 FROM evento)
     OR NOT EXISTS (SELECT 1 FROM usuario WHERE email = 'vendedor@primerplayer.cl')
     OR NOT EXISTS (SELECT 1 FROM usuario WHERE email = 'cliente@primerplayer.cl')
     OR NOT EXISTS (SELECT 1 FROM usuario WHERE email = 'mostrador@primerplayer.cl') THEN
    RAISE EXCEPTION 'Faltan datos demo (productos, eventos o usuarios). Corre antes 01 + 02.';
  END IF;
END $$;

-- Idempotente: quita las ventas de prueba anteriores.
DELETE FROM pago        WHERE pedido_id IN (SELECT id FROM pedido WHERE codigo LIKE 'EST-%');
DELETE FROM pedido_item WHERE pedido_id IN (SELECT id FROM pedido WHERE codigo LIKE 'EST-%');
DELETE FROM pedido      WHERE codigo LIKE 'EST-%';

CREATE SEQUENCE pg_temp.est_seq;

-- Fecha-hora local de la tienda → instante.
CREATE FUNCTION pg_temp.chile(t timestamp) RETURNS timestamptz LANGUAGE sql AS
$$ SELECT t AT TIME ZONE 'America/Santiago' $$;

-- n-ésimo producto (0 = A, 1 = B, 2 = C, ...) por id.
CREATE FUNCTION pg_temp.prod(n int) RETURNS bigint LANGUAGE sql AS
$$ SELECT id FROM producto ORDER BY id OFFSET n LIMIT 1 $$;

CREATE FUNCTION pg_temp.pedido(canal text, estado text, creado timestamptz) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE v_id bigint;
BEGIN
  INSERT INTO pedido (codigo, cliente_id, vendedor_id, canal, estado, total, pagado_en, creado_en, actualizado_en)
  VALUES ('EST-' || lpad(nextval('pg_temp.est_seq')::text, 6, '0'),
          (SELECT id FROM usuario WHERE email = CASE canal WHEN 'web' THEN 'cliente@primerplayer.cl'
                                                           ELSE 'mostrador@primerplayer.cl' END),
          CASE canal WHEN 'tienda' THEN (SELECT id FROM usuario WHERE email = 'vendedor@primerplayer.cl') END,
          canal, estado, 0,
          CASE WHEN estado IN ('PAGADO', 'LISTO_RETIRO', 'ENTREGADO') THEN creado END,
          creado, creado)
  RETURNING id INTO v_id;
  RETURN v_id;
END $$;

-- Parámetros con prefijo p_: en SQL una columna homónima (producto.precio, evento.precio) gana al parámetro.
CREATE FUNCTION pg_temp.item_producto(p_pedido bigint, p_n int, p_cantidad int, p_precio bigint)
RETURNS void LANGUAGE sql AS $$
  INSERT INTO pedido_item (pedido_id, tipo, producto_id, nombre, cantidad, precio_unitario)
  SELECT p_pedido, 'product', pr.id, pr.nombre, p_cantidad, p_precio FROM producto pr WHERE pr.id = pg_temp.prod(p_n);
  UPDATE pedido SET total = total + p_cantidad * p_precio WHERE id = p_pedido;
$$;

CREATE FUNCTION pg_temp.item_evento(p_pedido bigint, p_cantidad int, p_precio bigint) RETURNS void LANGUAGE sql AS $$
  INSERT INTO pedido_item (pedido_id, tipo, evento_id, nombre, cantidad, precio_unitario)
  SELECT p_pedido, 'event', e.id, e.titulo, p_cantidad, p_precio FROM evento e ORDER BY e.id LIMIT 1;
  UPDATE pedido SET total = total + p_cantidad * p_precio WHERE id = p_pedido;
$$;

-- Pago con los datos que exige cada método (boleta para tarjetas; efectivo exacto, sin vuelto).
CREATE FUNCTION pg_temp.pago(p_pedido bigint, p_metodo text, p_monto bigint) RETURNS void LANGUAGE sql AS $$
  INSERT INTO pago (pedido_id, metodo, monto, numero_boleta, efectivo_recibido, vuelto_entregado, creado_en)
  SELECT p_pedido, p_metodo, p_monto,
         CASE WHEN p_metodo IN ('debito', 'credito', 'prepago') THEN 'B-EST-' || p_pedido END,
         CASE WHEN p_metodo = 'efectivo' THEN p_monto END,
         CASE WHEN p_metodo = 'efectivo' THEN 0 END,
         (SELECT creado_en FROM pedido WHERE id = p_pedido);
$$;

-- -----------------------------------------------------------------------------------------------------
-- 1. Escenario conocido: 13 y 14 de marzo de 2026, y 31 de marzo
-- -----------------------------------------------------------------------------------------------------
DO $$
DECLARE p bigint;
BEGIN
  -- 13-03: $60.000 en 2 ventas
  p := pg_temp.pedido('web', 'PAGADO', pg_temp.chile('2026-03-13 18:00'));
  PERFORM pg_temp.item_producto(p, 1, 2, 25000);              -- B ×2 = 50.000
  PERFORM pg_temp.pago(p, 'webpay', 50000);
  p := pg_temp.pedido('tienda', 'ENTREGADO', pg_temp.chile('2026-03-13 23:50'));
  PERFORM pg_temp.item_producto(p, 2, 1, 10000);              -- C ×1 = 10.000 (C cuesta 4.000 el 14: otro precio)
  PERFORM pg_temp.pago(p, 'efectivo', 10000);

  -- 14-03, 00:10 tienda crédito: B ×1 = 25.000
  p := pg_temp.pedido('tienda', 'ENTREGADO', pg_temp.chile('2026-03-14 00:10'));
  PERFORM pg_temp.item_producto(p, 1, 1, 25000);
  PERFORM pg_temp.pago(p, 'credito', 25000);

  -- 14-03, 10:15 tienda efectivo: A ×2 = 30.000
  p := pg_temp.pedido('tienda', 'ENTREGADO', pg_temp.chile('2026-03-14 10:15'));
  PERFORM pg_temp.item_producto(p, 0, 2, 15000);
  PERFORM pg_temp.pago(p, 'efectivo', 30000);

  -- 14-03, 10:40 tienda mixto: B ×1 = 25.000 + evento ×2 = 10.000 → débito 20.000 + efectivo 15.000
  p := pg_temp.pedido('tienda', 'ENTREGADO', pg_temp.chile('2026-03-14 10:40'));
  PERFORM pg_temp.item_producto(p, 1, 1, 25000);
  PERFORM pg_temp.item_evento(p, 2, 5000);
  PERFORM pg_temp.pago(p, 'debito', 20000);
  PERFORM pg_temp.pago(p, 'efectivo', 15000);

  -- 14-03, 12:00 web ANULADA (no cuenta)
  p := pg_temp.pedido('web', 'ANULADO', pg_temp.chile('2026-03-14 12:00'));
  PERFORM pg_temp.item_producto(p, 0, 1, 50000);

  -- 14-03, 13:00 web PENDIENTE_PAGO (no cuenta)
  p := pg_temp.pedido('web', 'PENDIENTE_PAGO', pg_temp.chile('2026-03-14 13:00'));
  PERFORM pg_temp.item_producto(p, 1, 1, 99000);

  -- 14-03, 15:05 web webpay: A ×1 = 15.000
  p := pg_temp.pedido('web', 'PAGADO', pg_temp.chile('2026-03-14 15:05'));
  PERFORM pg_temp.item_producto(p, 0, 1, 15000);
  PERFORM pg_temp.pago(p, 'webpay', 15000);

  -- 14-03, 23:30 web listo para retiro: C ×3 = 12.000 (en UTC ya es el 15: debe contar el 14, hora 23)
  p := pg_temp.pedido('web', 'LISTO_RETIRO', pg_temp.chile('2026-03-14 23:30'));
  PERFORM pg_temp.item_producto(p, 2, 3, 4000);
  PERFORM pg_temp.pago(p, 'webpay', 12000);

  -- 31-03, 23:45 tienda efectivo: A ×1 = 8.000 (debe quedar en marzo, día 31)
  p := pg_temp.pedido('tienda', 'ENTREGADO', pg_temp.chile('2026-03-31 23:45'));
  PERFORM pg_temp.item_producto(p, 0, 1, 8000);
  PERFORM pg_temp.pago(p, 'efectivo', 8000);
END $$;

-- -----------------------------------------------------------------------------------------------------
-- 2. Relleno determinista de enero a agosto (sin marzo): 0 a 3 ventas por día, más los fines de semana,
--    con tendencia al alza y un peak en julio (vacaciones de invierno).
-- -----------------------------------------------------------------------------------------------------
DO $$
DECLARE
  d date;
  k int;
  n int;
  p bigint;
  canal text;
  metodo text;
  cantidad int;
  precio bigint;
BEGIN
  FOR d IN SELECT g::date FROM generate_series(date '2026-01-01', date '2026-08-31', interval '1 day') g LOOP
    CONTINUE WHEN extract(month FROM d) = 3;
    n := (extract(day FROM d)::int * 7 + extract(month FROM d)::int) % 3
         + CASE WHEN extract(isodow FROM d) IN (6, 7) THEN 1 ELSE 0 END
         + CASE WHEN extract(month FROM d) = 7 THEN 1 ELSE 0 END;
    FOR k IN 1..n LOOP
      canal  := CASE WHEN (extract(doy FROM d)::int + k) % 3 = 0 THEN 'web' ELSE 'tienda' END;
      metodo := CASE WHEN canal = 'web' THEN 'webpay'
                     ELSE (ARRAY['efectivo', 'debito', 'credito', 'efectivo'])[1 + (extract(doy FROM d)::int + k) % 4] END;
      cantidad := 1 + (extract(day FROM d)::int + k) % 3;
      precio := (ARRAY[4990, 9990, 14990, 24990, 39990])[1 + (extract(doy FROM d)::int * k) % 5]
                + extract(month FROM d)::int * 500;
      p := pg_temp.pedido(canal, CASE WHEN canal = 'web' THEN 'ENTREGADO' ELSE 'ENTREGADO' END,
                          pg_temp.chile(d + make_time(10 + (k * 4) % 10, (k * 17) % 60, 0)));
      PERFORM pg_temp.item_producto(p, (extract(doy FROM d)::int + k) % 6, cantidad, precio);
      PERFORM pg_temp.pago(p, metodo, cantidad * precio);
    END LOOP;
  END LOOP;
END $$;

-- Resumen
SELECT to_char(creado_en AT TIME ZONE 'America/Santiago', 'YYYY-MM') AS mes,
       count(*) FILTER (WHERE estado IN ('PAGADO', 'LISTO_RETIRO', 'ENTREGADO')) AS ventas_validas,
       sum(total) FILTER (WHERE estado IN ('PAGADO', 'LISTO_RETIRO', 'ENTREGADO')) AS total
FROM pedido WHERE codigo LIKE 'EST-%'
GROUP BY 1 ORDER BY 1;

COMMIT;
