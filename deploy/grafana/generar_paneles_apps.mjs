// Paneles de las otras apps del VPS (fuera de Primer Player): runagard (web.runagard.cl) y Tinta (tatuajes.runagard.cl).
// Usan lo que ya se mide para todos: Caddy (tráfico por dominio), cAdvisor (contenedores) y Loki (logs por proyecto).
// Generar: node deploy/grafana/generar_paneles_apps.mjs   (escribe provisioning/dashboards/<app>/<app>.json)
import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const PROM = { type: 'prometheus', uid: 'prometheus' };
const LOKI = { type: 'loki', uid: 'loki' };

const APPS = [
  {
    carpeta: 'runagard-web',
    uid: 'runagard-web-app',
    titulo: 'Runagard · web.runagard.cl',
    descripcion: 'Sitio y portal de clientes de Runagard (Angular + microservicios Spring Boot + MongoDB): tráfico, contenedores y logs.',
    tag: 'runagard-web',
    host: 'web.runagard.cl',
    contenedores: 'runagard-web-.*',
    web: 'runagard-web-web-1',
    proyecto: 'runagard-web',
  },
  {
    carpeta: 'tinta',
    uid: 'tinta-app',
    titulo: 'Tinta · tatuajes.runagard.cl',
    descripcion: 'App de tatuajes (Angular PWA + app Android + Spring Boot + MongoDB): tráfico, contenedores y logs.',
    tag: 'tinta',
    host: 'tatuajes.runagard.cl',
    contenedores: 'tinta-.*',
    web: 'tinta-tinta-web-1',
    proyecto: 'tinta',
  },
];

function panel(app) {
  let id = 1;
  let y = 0;
  const panels = [];
  const H = `host=~"${app.host.replace(/\./g, '\\\\.')}(:443)?"`;
  const C = `name=~"${app.contenedores}"`;
  const req = (extra = '') => `caddy_http_request_duration_seconds_count{${H}${extra}}`;

  const row = (title) => {
    panels.push({ id: id++, type: 'row', title, collapsed: false, gridPos: { x: 0, y: y++, w: 24, h: 1 }, panels: [] });
  };
  const stat = (x, w, title, expr, unit, opts = {}) => panels.push({
    id: id++, type: 'stat', title, description: opts.desc, datasource: PROM, gridPos: { x, y, w, h: 4 },
    targets: [{ refId: 'A', datasource: PROM, expr, instant: true }],
    fieldConfig: {
      defaults: {
        unit, decimals: opts.decimals, color: { mode: 'thresholds' },
        thresholds: { mode: 'absolute', steps: opts.steps ?? [{ color: 'green', value: null }] },
        // Sin peticiones en la ventana, los porcentajes y la latencia dan NaN
        mappings: opts.mappings ?? [{ type: 'special', options: { match: 'nan', result: { text: 'Sin tráfico', color: 'blue', index: 0 } } }],
      },
      overrides: [],
    },
    options: { reduceOptions: { calcs: ['lastNotNull'], fields: '', values: false }, colorMode: 'background', graphMode: opts.graph ? 'area' : 'none', textMode: 'auto', justifyMode: 'center' },
  });
  const series = (x, w, h, title, targets, unit, ds = PROM, opts = {}) => panels.push({
    id: id++, type: 'timeseries', title, description: opts.desc, datasource: ds, gridPos: { x, y, w, h },
    targets: targets.map(([expr, legend], i) => ({ refId: String.fromCharCode(65 + i), datasource: ds, expr, legendFormat: legend })),
    fieldConfig: { defaults: { unit, custom: { drawStyle: opts.bars ? 'bars' : 'line', fillOpacity: opts.bars ? 80 : 12, lineWidth: 2, showPoints: 'never', stacking: { mode: opts.stack ? 'normal' : 'none' } } }, overrides: [] },
    options: { legend: { displayMode: 'list', placement: 'bottom' }, tooltip: { mode: 'multi', sort: 'desc' } },
  });

  row('Estado');
  stat(0, 4, 'En línea', `(count(container_memory_rss{name="${app.web}"}) > bool 0) or vector(0)`, 'none', {
    desc: 'El contenedor web del sitio está encendido.',
    mappings: [{ type: 'value', options: { 0: { text: 'Caído', color: 'red' }, 1: { text: 'Sí', color: 'green' } } }],
  });
  stat(4, 4, 'Peticiones por minuto', `sum(rate(${req()}[5m])) * 60 or vector(0)`, 'none', { decimals: 1, graph: true, steps: [{ color: 'blue', value: null }] });
  stat(8, 4, 'Respuestas correctas (1 h)', `100 * sum(increase(${req(',code=~"[23].."')}[1h])) / sum(increase(${req()}[1h]))`, 'percent', {
    decimals: 1, steps: [{ color: 'red', value: null }, { color: 'orange', value: 90 }, { color: 'green', value: 98 }],
  });
  stat(12, 4, 'Errores 5xx (1 h)', `sum(increase(${req(',code=~"5.."')}[1h])) or vector(0)`, 'none', {
    decimals: 0, steps: [{ color: 'green', value: null }, { color: 'orange', value: 1 }, { color: 'red', value: 10 }],
  });
  stat(16, 4, 'Latencia p95', `histogram_quantile(0.95, sum by (le) (rate(caddy_http_request_duration_seconds_bucket{${H}}[5m])))`, 's', {
    decimals: 2, steps: [{ color: 'green', value: null }, { color: 'orange', value: 0.8 }, { color: 'red', value: 2 }],
  });
  stat(20, 4, 'Contenedores activos', `count(container_memory_rss{${C}}) or vector(0)`, 'none', { steps: [{ color: 'red', value: null }, { color: 'green', value: 1 }] });
  y += 4;

  row('Tráfico (Caddy)');
  series(0, 12, 8, 'Respuestas por código HTTP', [[`sum by (code) (rate(${req()}[5m])) * 60`, '{{code}}']], 'none', PROM, { stack: true, desc: 'Peticiones por minuto' });
  series(12, 12, 8, 'Latencia (p50 / p95 / p99)', [
    [`histogram_quantile(0.5, sum by (le) (rate(caddy_http_request_duration_seconds_bucket{${H}}[5m])))`, 'p50'],
    [`histogram_quantile(0.95, sum by (le) (rate(caddy_http_request_duration_seconds_bucket{${H}}[5m])))`, 'p95'],
    [`histogram_quantile(0.99, sum by (le) (rate(caddy_http_request_duration_seconds_bucket{${H}}[5m])))`, 'p99'],
  ], 's');
  y += 8;
  series(0, 12, 7, 'Datos enviados', [[`sum(rate(caddy_http_response_size_bytes_sum{${H}}[5m]))`, 'enviados']], 'Bps');
  series(12, 12, 7, 'Errores por minuto', [
    [`sum(rate(${req(',code=~"4.."')}[5m])) * 60`, '4xx'],
    [`sum(rate(${req(',code=~"5.."')}[5m])) * 60`, '5xx'],
  ], 'none', PROM, { bars: true });
  y += 7;

  row('Contenedores (cAdvisor)');
  series(0, 12, 8, 'CPU por contenedor', [[`sum by (name) (rate(container_cpu_usage_seconds_total{${C}}[5m])) * 100`, '{{name}}']], 'percent');
  series(12, 12, 8, 'Memoria por contenedor', [[`sum by (name) (container_memory_rss{${C}})`, '{{name}}']], 'bytes', PROM, { stack: true });
  y += 8;
  series(0, 12, 7, 'Red por contenedor (recibido)', [[`sum by (name) (rate(container_network_receive_bytes_total{${C}}[5m]))`, '{{name}}']], 'Bps');
  series(12, 12, 7, 'Tiempo encendido', [[`(time() - max by (name) (container_start_time_seconds{${C}})) / 3600`, '{{name}}']], 'h', PROM, {
    desc: 'Horas desde el último arranque de cada contenedor (vuelve a 0 con cada despliegue o reinicio).',
  });
  y += 7;

  row('Logs (Loki)');
  series(0, 12, 7, 'Líneas de log por servicio', [[`sum by (servicio) (count_over_time({proyecto="${app.proyecto}"} [$__auto]))`, '{{servicio}}']], 'none', LOKI, { bars: true });
  series(12, 12, 7, 'Errores en los logs', [[`sum by (servicio) (count_over_time({proyecto="${app.proyecto}"} |~ "(?i)(error|exception)" [$__auto]))`, '{{servicio}}']], 'none', LOKI, { bars: true });
  y += 7;
  panels.push({
    id: id++, type: 'logs', title: 'Logs', datasource: LOKI, gridPos: { x: 0, y, w: 24, h: 14 },
    targets: [{ refId: 'A', datasource: LOKI, expr: `{proyecto="${app.proyecto}", servicio=~"$servicio"} |~ "(?i)$buscar"` }],
    options: { showTime: true, wrapLogMessage: true, sortOrder: 'Descending', enableLogDetails: true, dedupStrategy: 'none' },
  });

  return {
    uid: app.uid,
    title: app.titulo,
    description: app.descripcion,
    tags: [app.tag],
    timezone: 'America/Santiago',
    refresh: '30s',
    schemaVersion: 39,
    version: 1,
    editable: true,
    graphTooltip: 1,
    time: { from: 'now-6h', to: 'now' },
    templating: {
      list: [
        {
          name: 'servicio', label: 'Servicio', type: 'query', datasource: LOKI, includeAll: true, multi: true, allValue: '.+',
          current: { selected: true, text: ['All'], value: ['$__all'] },
          query: { label: 'servicio', stream: `{proyecto="${app.proyecto}"}`, type: 1, refId: 'servicio' },
          definition: `label_values({proyecto="${app.proyecto}"}, servicio)`, refresh: 2, sort: 1,
        },
        { name: 'buscar', label: 'Buscar en los logs', type: 'textbox', query: '', current: { text: '', value: '' } },
      ],
    },
    links: [
      { title: 'Primer Player', type: 'dashboards', tags: ['runagard'], asDropdown: true, includeVars: false, keepTime: true },
    ],
    panels,
  };
}

const base = join(dirname(fileURLToPath(import.meta.url)), 'provisioning', 'dashboards');
for (const app of APPS) {
  const dir = join(base, app.carpeta);
  mkdirSync(dir, { recursive: true });
  writeFileSync(join(dir, `${app.carpeta}.json`), JSON.stringify(panel(app), null, 1) + '\n');
  console.log(`${app.carpeta}/${app.carpeta}.json`);
}
