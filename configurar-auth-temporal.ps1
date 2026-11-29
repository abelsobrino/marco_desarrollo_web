# Ejecutar SOLO en tu equipo, si no encuentras estos controles en el Dashboard.
# Requiere un token de administración de Supabase con permisos auth_config_write y project_admin_write.
$ErrorActionPreference = 'Stop'
$project = Read-Host 'Project ref de Supabase (solo identificador, no URL)'
if ($project -notmatch '^[a-z0-9]{20}$') { throw 'Identificador de proyecto no válido.' }
$secure = Read-Host 'Access token de la cuenta Supabase (no es la clave anon ni la contraseña de PostgreSQL)' -AsSecureString
$ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try {
  $token = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
  $headers = @{ Authorization = "Bearer $token" }
  $url = "https://api.supabase.com/v1/projects/$project/config/auth"
  $before = Invoke-RestMethod -Uri $url -Headers $headers -Method Get
  Write-Host "Antes: JWT=$($before.jwt_exp), OTP=$($before.mailer_otp_exp), reenvio=$($before.smtp_max_frequency) segundos"
  if ((Read-Host 'Aplicar JWT=900, OTP=300, reenvio=120 segundos? (s/n)') -ne 's') { return }
  $body = @{ jwt_exp=900; mailer_otp_exp=300; smtp_max_frequency=120 } | ConvertTo-Json -Compress
  $null = Invoke-RestMethod -Uri $url -Headers $headers -Method Patch -ContentType 'application/json' -Body $body
  $after = Invoke-RestMethod -Uri $url -Headers $headers -Method Get
  Write-Host "Despues: JWT=$($after.jwt_exp), OTP=$($after.mailer_otp_exp), reenvio=$($after.smtp_max_frequency) segundos"
  if ($after.jwt_exp -ne 900 -or $after.mailer_otp_exp -ne 300 -or $after.smtp_max_frequency -ne 120) { throw 'La configuracion no coincide. Revisa los permisos y los valores admitidos por Supabase.' }
  Write-Host 'Configuracion verificada.' -ForegroundColor Green
} finally {
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
  Remove-Variable token,headers,before,after,secure -ErrorAction SilentlyContinue
}
