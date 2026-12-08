#!/usr/bin/env bash
# Instala o actualiza una tienda creada desde la plantilla, en un VPS Linux (Debian/Ubuntu) con Docker.
# Lo genera la plataforma Runagard junto con docker-compose.yml, Caddyfile y .env, y se ejecuta desde su carpeta:
#
#   sudo ./install.sh
#
# Es idempotente: volver a ejecutarlo actualiza a la versión indicada en .env sin perder datos (los volúmenes se
# mantienen). Cada paso imprime "==> ..." y la última línea es RUNAGARD_RESULTADO=OK o RUNAGARD_RESULTADO=ERROR,
# que el panel de Runagard usa para mostrar el progreso.
set -Eeuo pipefail

cd "$(dirname "$(readlink -f "$0")")"

paso() { printf '==> %s\n' "$*"; }
fallar() { printf 'ERROR: %s\n' "$*" >&2; echo "RUNAGARD_RESULTADO=ERROR"; exit 1; }
trap 'fallar "falló el comando en la línea $LINENO"' ERR

[[ -f .env ]] || fallar "falta el archivo .env junto a install.sh"
[[ -f docker-compose.yml && -f Caddyfile ]] || fallar "faltan docker-compose.yml o Caddyfile"
chmod 600 .env

if [[ $EUID -ne 0 ]]; then
  SUDO="sudo"
  command -v sudo >/dev/null || fallar "ejecuta como root o instala sudo"
else
  SUDO=""
fi

# Lee una variable de .env sin ejecutar el archivo (puede traer $ en las claves). Una variable ausente da "" (sin el
# "|| true", grep sin coincidencias haría fallar todo el instalador por set -e y pipefail).
leer() { { grep -E "^$1=" .env || true; } | tail -n1 | cut -d= -f2- | sed -e "s/^'//" -e "s/'$//" -e 's/^"//' -e 's/"$//'; }

paso "Comprobando Docker"
if ! command -v docker >/dev/null 2>&1; then
  paso "Instalando Docker (script oficial get.docker.com)"
  command -v curl >/dev/null || { $SUDO apt-get update -qq && $SUDO apt-get install -y -qq curl ca-certificates; }
  curl -fsSL https://get.docker.com | $SUDO sh
fi
$SUDO docker compose version >/dev/null 2>&1 || fallar "Docker Compose v2 no está disponible"

GHCR_USUARIO="$(leer GHCR_USUARIO)"
GHCR_TOKEN="$(leer GHCR_TOKEN)"
if [[ -n "$GHCR_USUARIO" && -n "$GHCR_TOKEN" ]]; then
  paso "Iniciando sesión en ghcr.io (solo lectura)"
  printf '%s' "$GHCR_TOKEN" | $SUDO docker login ghcr.io -u "$GHCR_USUARIO" --password-stdin >/dev/null
fi

paso "Descargando imágenes $(leer IMAGEN_API) y $(leer IMAGEN_FRONT)"
$SUDO docker compose --env-file .env pull --quiet

paso "Levantando servicios"
$SUDO docker compose --env-file .env up -d --remove-orphans

paso "Esperando que la API esté lista (migraciones y datos iniciales)"
for i in $(seq 1 90); do
  if $SUDO docker compose --env-file .env exec -T api curl -fsS http://127.0.0.1:8081/actuator/health/readiness >/dev/null 2>&1; then
    break
  fi
  [[ $i -eq 90 ]] && { $SUDO docker compose --env-file .env logs --tail 40 api || true; fallar "la API no respondió en 6 minutos"; }
  sleep 4
done

paso "Esperando el sitio"
for i in $(seq 1 45); do
  estado="$($SUDO docker compose --env-file .env ps --format '{{.Service}} {{.Health}}' front | awk '{print $2}')"
  [[ "$estado" == "healthy" ]] && break
  [[ $i -eq 45 ]] && fallar "el front no quedó sano"
  sleep 4
done

paso "Tienda lista en $(leer URL_SITIO)"
if [[ "$(leer PP_DEMO_ACTIVO)" == "true" ]]; then
  paso "Modo demostración: cuentas de prueba visibles en el sitio (contraseña $(leer PP_DEMO_PASSWORD))"
elif [[ -n "$(leer PP_ADMIN_INICIAL_EMAIL)" ]]; then
  paso "Administrador: $(leer PP_ADMIN_INICIAL_EMAIL)"
fi
echo "RUNAGARD_RESULTADO=OK"
