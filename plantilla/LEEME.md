# Plantilla "Tienda de cultura pop y TCG" (Primer Player)

Esta carpeta convierte Primer Player en una **plantilla** que la plataforma Runagard instala en el VPS de cada cliente.
La producción de Primer Player (`deploy/`) no la usa ni cambia.

| Archivo | Para qué |
|---|---|
| `runagard-template.yml` | Manifiesto: imágenes, datos que se piden del cliente, claves que se generan, cuentas demo e imágenes recomendadas |
| `docker-compose.yml` | Stack del cliente: Caddy (HTTPS) + front + API + PostgreSQL + MinIO, con prefijo por proyecto |
| `Caddyfile` | Sitio y `media.` con certificado automático |
| `install.sh` | Instala Docker si falta, descarga las imágenes de GHCR, levanta todo y espera que esté sano (idempotente) |

## Qué cambia por cliente (todo por variables, la misma imagen sirve para todos)

- **Marca** (`PP_MARCA_*`): nombre, dirección, ciudad, región, redes, colores y logos. El backend la expone en
  `GET /api/v1/marca`; el front la aplica en el navegador y, al arrancar, en el HTML pre-renderizado.
- **Administrador inicial** (`PP_ADMIN_INICIAL_*`): se crea solo si la tienda aún no tiene administradores.
- **Modo demo** (`PP_DEMO_ACTIVO=true`): carga el dataset ficticio de `scripts/db/02-poblar-base.sql`, reemplaza
  todas las imágenes por grises con su resolución recomendada y deja una cuenta por rol
  (`admin@`, `vendedor@`, `disenador@`, `cliente@demo.local`, contraseña `Demo2026!`). Webpay queda en integración
  (la app no arranca si se combina con producción) y el sitio se marca `noindex`.

## Publicar una versión de la plantilla

Las imágenes se publican en GitHub Container Registry con `plantilla/publicar.ps1` (ver ese script).
