#!/usr/bin/env bash
# Traslado completo de la tienda de un servidor a otro: base de datos + imágenes (MinIO), en un solo archivo.
# El servidor de destino queda idéntico al de origen: productos, variantes, stock, fotos, categorías, tipos,
# editoriales, franquicias, eventos, banners, paneles, arriendos, usuarios (con sus contraseñas) y pedidos.
#
#   En el servidor de ORIGEN (desde /opt/runagard/deploy):
#     scripts/trasladar.sh exportar
#       → traslados/traslado-AAAAMMDD-HHMM.tar  (detiene la API ~1 minuto para que base e imágenes calcen)
#
#   Copiarlo al DESTINO:
#     scp traslados/traslado-AAAAMMDD-HHMM.tar deploy@<destino>:/opt/runagard/deploy/traslados/
#
#   En el servidor de DESTINO (misma versión de la API desplegada; ¡REEMPLAZA su base y sus imágenes!):
#     scripts/trasladar.sh importar traslados/traslado-AAAAMMDD-HHMM.tar
#
# Si el dominio cambia (DOMINIO del .env), las URLs de imágenes guardadas con dominio (eventos) se reescriben.
# Las sesiones no se trasladan si el destino usa otro PP_AUTH_JWT_SECRETO: cada usuario vuelve a iniciar sesión.
#
# Variables para pruebas (opcionales): TRASLADO_DIR (carpeta del docker-compose, por omisión la de este script),
# TRASLADO_COMPOSE (comando compose), TRASLADO_SI=1 (no pide confirmación). POSTGRES_USER, POSTGRES_DB y DOMINIO
# salen del .env de esa carpeta salvo que vengan en el entorno.
set -euo pipefail

DIR="${TRASLADO_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
cd "$DIR"
read -r -a DC <<< "${TRASLADO_COMPOSE:-docker compose}"

valor() {
  [ -f .env ] || return 0
  grep -E "^$1=" .env | head -1 | cut -d= -f2- | sed -e 's/[[:space:]]*#.*$//' -e "s/^['\"]//" -e "s/['\"]$//"
}
POSTGRES_USER="${POSTGRES_USER:-$(valor POSTGRES_USER)}"
POSTGRES_DB="${POSTGRES_DB:-$(valor POSTGRES_DB)}"
DOMINIO="${DOMINIO:-$(valor DOMINIO)}"
: "${POSTGRES_USER:?Falta POSTGRES_USER en .env}" "${POSTGRES_DB:?Falta POSTGRES_DB en .env}"

log() { echo "$(date +%H:%M:%S) $*"; }
falla() { echo "ERROR: $*" >&2; exit 1; }

psql_tienda() { "${DC[@]}" exec -T postgres psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -q "$@"; }

tiene_servicio() { "${DC[@]}" config --services 2>/dev/null | grep -qx "$1"; }

# La API se detiene mientras se copia: así nadie cambia stock ni sube fotos entre la base y las imágenes.
API_DETENIDA=0
TMP=""
trap 'reanudar; rm -rf "$TMP"' EXIT
detener_api() {
  if tiene_servicio api && [ -n "$("${DC[@]}" ps -q api 2>/dev/null)" ]; then
    log "Deteniendo la API…"
    "${DC[@]}" stop api >/dev/null
    API_DETENIDA=1
  fi
}
reanudar() {
  "${DC[@]}" start minio >/dev/null 2>&1 || true
  if [ "$API_DETENIDA" = 1 ]; then
    log "Iniciando la API…"
    "${DC[@]}" start api >/dev/null
  fi
}

contenedor_minio() {
  local id
  id="$("${DC[@]}" ps -aq minio)"
  [ -n "$id" ] || falla "No existe el contenedor de MinIO (docker compose up -d minio)."
  echo "$id"
}

version_base() {
  psql_tienda -At -c "SELECT COALESCE(MAX(version::int), 0) FROM flyway_schema_history WHERE success" 2>/dev/null || echo 0
}

exportar() {
  local fecha destino
  fecha="$(date -u +%Y%m%d-%H%M)"
  mkdir -p traslados
  TMP="$(mktemp -d)"
  destino="traslados/traslado-$fecha.tar"

  detener_api

  log "Respaldando la base ($POSTGRES_DB)…"
  "${DC[@]}" exec -T postgres pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" --no-owner --no-privileges \
    | gzip -9 > "$TMP/base.sql.gz"
  [ "$(wc -c < "$TMP/base.sql.gz")" -gt 1024 ] || falla "El respaldo de la base salió vacío."

  log "Copiando las imágenes (MinIO)…"
  local minio
  minio="$(contenedor_minio)"
  "${DC[@]}" stop minio >/dev/null
  docker run --rm -i --volumes-from "$minio" alpine:3 tar czf - -C /data . > "$TMP/imagenes.tar.gz"
  "${DC[@]}" start minio >/dev/null

  {
    echo "fecha=$fecha"
    echo "dominio=$DOMINIO"
    echo "version=$(version_base)"
    echo "productos=$(psql_tienda -At -c "SELECT count(*) FROM producto")"
    echo "archivos=$(psql_tienda -At -c "SELECT count(*) FROM archivo")"
  } > "$TMP/traslado.txt"

  tar cf "$destino" -C "$TMP" traslado.txt base.sql.gz imagenes.tar.gz
  log "Listo: $destino ($(du -h "$destino" | cut -f1))"
  sed 's/^/  /' "$TMP/traslado.txt"
  echo "Cópialo al destino y ejecuta allí: scripts/trasladar.sh importar $destino"
}

importar() {
  local archivo="${1:-}"
  [ -n "$archivo" ] && [ -f "$archivo" ] || falla "Uso: scripts/trasladar.sh importar traslados/traslado-AAAAMMDD-HHMM.tar"
  TMP="$(mktemp -d)"
  tar xf "$archivo" -C "$TMP"
  for f in traslado.txt base.sql.gz imagenes.tar.gz; do
    [ -s "$TMP/$f" ] || falla "El archivo no es un traslado válido (falta $f)."
  done
  gzip -t "$TMP/base.sql.gz" "$TMP/imagenes.tar.gz" || falla "El archivo está dañado; vuelve a copiarlo."

  local origen version_origen
  origen="$(grep '^dominio=' "$TMP/traslado.txt" | cut -d= -f2-)"
  version_origen="$(grep '^version=' "$TMP/traslado.txt" | cut -d= -f2-)"
  echo "Traslado desde ${origen:-?} (base en la versión V$version_origen):"
  sed 's/^/  /' "$TMP/traslado.txt"
  echo
  echo "Esto REEMPLAZA la base y las imágenes de este servidor (${DOMINIO:-?}). Lo que haya aquí se pierde."
  echo "La API de este servidor debe ser la misma versión que la del origen (o más nueva)."
  if [ "${TRASLADO_SI:-0}" != 1 ]; then
    read -r -p "Escribe REEMPLAZAR para continuar: " respuesta
    [ "$respuesta" = REEMPLAZAR ] || falla "Cancelado; no se cambió nada."
  fi

  detener_api

  log "Restaurando la base…"
  psql_tienda -c "DROP SCHEMA IF EXISTS public CASCADE; CREATE SCHEMA public;"
  gunzip -c "$TMP/base.sql.gz" | psql_tienda >/dev/null

  if [ -n "$origen" ] && [ -n "$DOMINIO" ] && [ "$origen" != "$DOMINIO" ]; then
    log "Cambiando las URLs de imágenes de media.$origen a media.$DOMINIO…"
    psql_tienda -v viejo="https://media.$origen/" -v nuevo="https://media.$DOMINIO/" <<'SQL'
UPDATE evento SET imagen_url = replace(imagen_url, :'viejo', :'nuevo') WHERE imagen_url LIKE :'viejo' || '%';
UPDATE producto_imagen SET url_externa = replace(url_externa, :'viejo', :'nuevo') WHERE url_externa LIKE :'viejo' || '%';
SQL
  fi

  log "Restaurando las imágenes (MinIO)…"
  local minio
  minio="$(contenedor_minio)"
  "${DC[@]}" stop minio >/dev/null
  docker run --rm -i --volumes-from "$minio" alpine:3 \
    sh -c 'find /data -mindepth 1 -maxdepth 1 -exec rm -rf {} + && tar xzf - -C /data' < "$TMP/imagenes.tar.gz"
  "${DC[@]}" start minio >/dev/null

  log "Listo: $(psql_tienda -At -c "SELECT count(*) FROM producto") productos y" \
    "$(psql_tienda -At -c "SELECT count(*) FROM archivo") archivos."
}

case "${1:-}" in
  exportar) exportar ;;
  importar) importar "${2:-}" ;;
  *) echo "Uso: scripts/trasladar.sh exportar | importar <archivo.tar>" >&2; exit 2 ;;
esac
