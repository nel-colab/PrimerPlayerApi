<#
.SYNOPSIS
  Publica una version de la plantilla Primer Player: compila las imagenes de la API y del front, las etiqueta para
  GitHub Container Registry y copia los archivos de la plantilla a la plataforma Runagard.

.EXAMPLE
  # Solo compilar y etiquetar (para probar en local, sin subir nada)
  .\plantilla\publicar.ps1 -Owner mi-usuario -Version 1.0.0

.EXAMPLE
  # Compilar y subir a ghcr.io (antes: docker login ghcr.io con un token con permiso write:packages)
  .\plantilla\publicar.ps1 -Owner mi-usuario -Version 1.0.0 -Subir

.NOTES
  Se ejecuta desde cualquier carpeta; el front se busca en ..\PrimerPlayerFront y Runagard en ..\runagard-web.
  El token de GitHub lo ingresas tu con "docker login"; este script nunca lo pide ni lo guarda.
  Solo ASCII a proposito: Windows PowerShell 5.1 lee los .ps1 sin BOM como ANSI.
#>
param(
  [Parameter(Mandatory)] [string] $Owner,
  [Parameter(Mandatory)] [ValidatePattern('^\d+\.\d+\.\d+$')] [string] $Version,
  [string] $Registro = 'ghcr.io',
  [string] $Front = '',
  [string] $Runagard = '',
  [switch] $Subir
)
$ErrorActionPreference = 'Stop'
$aqui = Split-Path -Parent $MyInvocation.MyCommand.Path
$raiz = Resolve-Path (Join-Path $aqui '..')
if (-not $Front) { $Front = Join-Path $raiz '..\PrimerPlayerFront' }
if (-not $Runagard) { $Runagard = Join-Path $raiz '..\runagard-web' }

$owner = $Owner.ToLowerInvariant()
$api = "$Registro/$owner/pp-api"
$web = "$Registro/$owner/pp-front"

Write-Host "==> Compilando ${api}:$Version"
docker build -t "${api}:$Version" -t "${api}:latest" $raiz
if ($LASTEXITCODE) { throw 'Fallo la imagen de la API' }

Write-Host "==> Compilando ${web}:$Version"
docker build -t "${web}:$Version" -t "${web}:latest" (Resolve-Path $Front)
if ($LASTEXITCODE) { throw 'Fallo la imagen del front' }

if ($Subir) {
  foreach ($imagen in "${api}:$Version", "${api}:latest", "${web}:$Version", "${web}:latest") {
    Write-Host "==> Subiendo $imagen"
    docker push $imagen
    if ($LASTEXITCODE) { throw "No se pudo subir $imagen (hiciste docker login $Registro?)" }
  }
}

# Copia la plantilla a Runagard (sites-service la lee de plantillas/<id>/)
if (Test-Path $Runagard) {
  $destino = Join-Path $Runagard 'plantillas\primer-player'
  New-Item -ItemType Directory -Force $destino | Out-Null
  foreach ($archivo in 'runagard-template.yml', 'docker-compose.yml', 'Caddyfile', 'install.sh', 'LEEME.md') {
    Copy-Item (Join-Path $aqui $archivo) $destino -Force
  }
  Set-Content -Path (Join-Path $destino 'VERSION') -Value $Version -NoNewline -Encoding ascii
  Write-Host "==> Plantilla $Version copiada a $destino"
}
Write-Host "Listo: ${api}:$Version y ${web}:$Version" -ForegroundColor Green
