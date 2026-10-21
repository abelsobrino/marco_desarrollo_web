$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if ($env:OS -ne 'Windows_NT') {
  throw 'Este almacenamiento cifrado utiliza DPAPI y requiere Windows. En otros sistemas, usa variables de entorno del sistema.'
}
Write-Host 'Guardar credenciales privadas para este usuario y esta PC Windows' -ForegroundColor Cyan
Write-Host 'No se guardaran en el ZIP ni en archivos publicados.'

function Is-EmptySecure([System.Security.SecureString] $secret) {
  return ($null -eq $secret -or $secret.Length -eq 0)
}
$databasePassword = Read-Host 'Nueva contrasena PostgreSQL de Supabase' -AsSecureString
if (Is-EmptySecure $databasePassword) { throw 'La contrasena PostgreSQL no puede quedar vacia.' }
$dniToken = Read-Host 'Nuevo token privado ApiPeruDev' -AsSecureString
if (Is-EmptySecure $dniToken) { throw 'El token ApiPeruDev no puede quedar vacio.' }
$jwt = $null
$answer = Read-Host 'Tienes el secreto JWT HS256 de Supabase? (s/n, normal: n)'
if ($answer.Trim().ToLowerInvariant() -eq 's') {
  $jwt = Read-Host 'Secreto JWT HS256 (no es la clave publicable)' -AsSecureString
}

$encrypted = [ordered]@{
  databasePassword = ConvertFrom-SecureString $databasePassword
  dniToken = ConvertFrom-SecureString $dniToken
}
if (-not (Is-EmptySecure $jwt)) { $encrypted.jwtSecret = ConvertFrom-SecureString $jwt }
$dir = Join-Path $PSScriptRoot '.secrets'
New-Item -ItemType Directory -Path $dir -Force | Out-Null
$path = Join-Path $dir 'local-secrets.json'
$encrypted | ConvertTo-Json | Set-Content -Path $path -Encoding UTF8
Write-Host 'Guardadas cifradas mediante DPAPI, para tu usuario de Windows. Usa .\iniciar.ps1 para arrancar sin volver a escribirlas.' -ForegroundColor Green
