# =====================================================================
# Ayudas para probar la API local desde PowerShell (Windows PowerShell 5.1).
# Solo para desarrollo. NO contiene contrasenas ni tokens.
#
# Uso (en cada ventana nueva de PowerShell):
#   . C:\GYM\scripts\dev\api.ps1           <- el punto inicial es importante
#   Entrar demo3@ejemplo.com               <- pide la contrasena sin mostrarla
#   Llamar Get  /api/v1/me
#   Llamar Post /api/v1/admin/plans @{ code="X"; ... }
#
# El token de acceso dura 15 minutos: si aparece HTTP 401, vuelve a Entrar.
# Para rutas publicas (registro, verificar correo) usa Salir antes: un token
# VENCIDO se rechaza incluso en las rutas que no exigen sesion.
# =====================================================================

$global:ApiBase = "http://localhost:8081"

function Entrar([string]$email) {
  $secreta = Read-Host "Contrasena de $email" -AsSecureString
  $plano = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
    [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secreta))
  $cuerpo = [Text.Encoding]::UTF8.GetBytes((@{ email = $email; password = $plano } | ConvertTo-Json))
  $plano = $null
  try {
    $r = Invoke-RestMethod -Method Post -Uri "$global:ApiBase/api/v1/auth/login" -ContentType "application/json; charset=utf-8" -Body $cuerpo
    $global:h = @{ Authorization = "Bearer $($r.accessToken)" }
    "Sesion iniciada como $email (valida 15 minutos)."
  } catch {
    # Se borra la sesion anterior para no seguir usando, sin darse cuenta,
    # el token de otra cuenta.
    $global:h = $null
    "No se pudo iniciar sesion: HTTP " + $_.Exception.Response.StatusCode.value__ + " (la sesion anterior se cerro en esta ventana)"
  }
}

# Cierra la sesion de esta ventana (borra el token guardado).
function Salir {
  $global:h = $null
  "Sesion cerrada en esta ventana."
}

# Devuelve "OK -> {json}" o "HTTP <codigo> -> {error}". Con -Objeto devuelve
# el resultado como objeto de PowerShell (para guardarlo en una variable).
function Llamar([string]$metodo, [string]$ruta, $datos, [switch]$Objeto) {
  $cuerpo = $null
  if ($datos) { $cuerpo = [Text.Encoding]::UTF8.GetBytes(($datos | ConvertTo-Json -Depth 5)) }
  try {
    # Invoke-WebRequest + decodificacion UTF-8 explicita: Windows PowerShell 5.1
    # interpreta mal las tildes si la respuesta no declara el juego de caracteres.
    $resp = Invoke-WebRequest -UseBasicParsing -Method $metodo -Uri "$global:ApiBase$ruta" -Headers $global:h -ContentType "application/json; charset=utf-8" -Body $cuerpo
    $texto = [Text.Encoding]::UTF8.GetString($resp.RawContentStream.ToArray())
    if ($Objeto) {
      if ($texto) { return ($texto | ConvertFrom-Json) } else { return $null }
    }
    "OK -> " + $texto
  } catch {
    $err = $_
    $texto = $err.ErrorDetails.Message
    if (-not $texto) {
      try { $texto = (New-Object IO.StreamReader($err.Exception.Response.GetResponseStream())).ReadToEnd() } catch { }
    }
    "HTTP " + $err.Exception.Response.StatusCode.value__ + " -> " + $texto
  }
}

"Funciones listas: Entrar <correo>, Salir, Llamar <Metodo> <ruta> [datos] [-Objeto]"
