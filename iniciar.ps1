$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

if (-not $env:DATABASE_URL) {
  $env:DATABASE_URL = 'jdbc:postgresql://aws-0-us-west-2.pooler.supabase.com:5432/postgres?sslmode=require'
}
if (-not $env:DATABASE_USER) { $env:DATABASE_USER = 'postgres.fpknbpsaurtcdzkchhbx' }
if (-not $env:SUPABASE_URL) { $env:SUPABASE_URL = 'https://fpknbpsaurtcdzkchhbx.supabase.co' }
if (-not $env:SUPABASE_PUBLISHABLE_KEY) {
  $env:SUPABASE_PUBLISHABLE_KEY = 'sb_publishable_Uyg9HkLsy0gaYUOy4ELofg_Jof3sgiw'
}

function Convert-SecureToPlain([System.Security.SecureString] $secure) {
  $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
  try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
  finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
}

$secretsPath = Join-Path $PSScriptRoot '.secrets\local-secrets.json'
if (Test-Path $secretsPath) {
  try {
    $saved = Get-Content -Path $secretsPath -Raw -Encoding UTF8 | ConvertFrom-Json
    if (-not $env:DATABASE_PASSWORD -and $saved.databasePassword) {
      $env:DATABASE_PASSWORD = Convert-SecureToPlain (ConvertTo-SecureString $saved.databasePassword)
    }
    if (-not $env:DNI_PROVIDER_TOKEN -and $saved.dniToken) {
      $env:DNI_PROVIDER_TOKEN = Convert-SecureToPlain (ConvertTo-SecureString $saved.dniToken)
    }
    if (-not $env:SUPABASE_JWT_SECRET -and $saved.jwtSecret) {
      $env:SUPABASE_JWT_SECRET = Convert-SecureToPlain (ConvertTo-SecureString $saved.jwtSecret)
    }
  }
  catch {
    throw 'No se pueden descifrar las credenciales guardadas. Ejecuta .\guardar-credenciales.ps1 con el mismo usuario de Windows.'
  }
}
if (-not $env:DATABASE_PASSWORD) {
  $env:DATABASE_PASSWORD = Convert-SecureToPlain (Read-Host 'Contraseña PostgreSQL' -AsSecureString)
}
if (-not $env:DNI_PROVIDER_TOKEN) {
  $env:DNI_PROVIDER_TOKEN = Convert-SecureToPlain (Read-Host 'Token privado ApiPeruDev' -AsSecureString)
}
if ([string]::IsNullOrWhiteSpace($env:DATABASE_PASSWORD)) {
  throw 'Falta DATABASE_PASSWORD. Ejecuta .\guardar-credenciales.ps1 para guardar las credenciales una sola vez.'
}
if ([string]::IsNullOrWhiteSpace($env:DNI_PROVIDER_TOKEN)) {
  throw 'Falta DNI_PROVIDER_TOKEN. Ejecuta .\guardar-credenciales.ps1 para guardarlo una sola vez.'
}

& java -version
if ($LASTEXITCODE -ne 0) { throw 'Instala Java JDK 21 antes de continuar.' }
Write-Host 'ChambaCerca: credenciales cargadas. Abre http://localhost:8080 al iniciar Spring.' -ForegroundColor Green
& .\mvnw.cmd spring-boot:run
exit $LASTEXITCODE
