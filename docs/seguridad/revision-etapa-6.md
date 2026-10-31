# Revisión de seguridad — Etapa 6 (autenticación y autorización)

Fecha: 2026-10-31 · Rama: `feat/etapa-6-autenticacion` · Referencias: Diseño 02 (roles), Diseño 04 (autenticación), OWASP ASVS y NIST SP 800-63B.

Este documento resume qué protecciones existen, dónde están y qué queda pendiente. Debe actualizarse en cada etapa que toque seguridad.

## 1. Controles implementados

| Área | Control | Dónde | Prueba automática |
|---|---|---|---|
| Contraseñas | Argon2id (19 MiB, t=2, p=1), prefijo `{argon2}` para migrar parámetros | `PasswordEncoderConfig` | `RegistrationControllerTests` |
| Contraseñas | 15–128 caracteres, sin reglas de composición, sin alias/correo, rechazo de contraseñas filtradas (Pwned Passwords, k-anonimato) | `PasswordPolicy`, `PwnedPasswordsChecker` | `RegistrationControllerTests`, `PasswordTests` |
| Enumeración de cuentas | Respuestas neutras en registro, reenvío y recuperación; mismo error en login para correo inexistente, contraseña incorrecta y cuenta bloqueada | `RegistrationService`, `EmailVerificationService`, `PasswordService`, `AuthenticationService` | Varias |
| Ataques de tiempo | Hash Argon2id calculado siempre (registro) y hash ficticio si el correo no existe (login) | `RegistrationService`, `AuthenticationService` | — (revisión de código) |
| Fuerza bruta | Bloqueo temporal: 5 fallos → 15 min; el contador se guarda aunque la respuesta sea 401 (`noRollbackFor`) | `AuthenticationService`, `User` | `AuthenticationTests` |
| Automatización | Límite de solicitudes por IP en login, registro, renovación, verificación y recuperación (429 + `Retry-After`) | `RateLimitFilter`, `RateLimiter` | `RateLimitTests`, `RateLimiterTests` |
| Bombardeo de correos | Máximo 3 correos/hora por dirección (recuperación, reenvío, aviso de duplicado), con respuesta neutra | Servicios de `identity` | `RateLimitTests` |
| Tokens de un solo uso | 256 bits aleatorios; solo se guarda SHA-256; un uso; expiración (24 h verificación, 30 min recuperación); uno nuevo anula los anteriores | `SecureTokens`, `OneTimeToken` | `EmailVerificationTests`, `PasswordTests` |
| Sesiones | JWT HS256 de 15 min (solo `sub`, `sid`, `iat`, `exp`, `jti`); token de renovación de 30 días con rotación | `AccessTokenService`, `AuthenticationService` | `AuthenticationTests` |
| Robo de tokens | Reutilizar un token rotado revoca toda la familia | `AuthenticationService` | `AuthenticationTests` |
| Revocación inmediata | En cada petición se verifica que la sesión siga abierta y la cuenta activa, y se cargan los permisos actuales | `JwtToUserConverter` | `AuthenticationTests`, `BranchAdminTests` |
| Gestión de sesiones | Listar, cerrar una o todas; cambio/recuperación de contraseña cierran sesiones | `SessionManagementService`, `PasswordService` | `SessionManagementTests`, `PasswordTests` |
| Secretos | `JWT_SECRET` obligatorio (≥ 32 bytes); la aplicación no arranca sin él; `.env` fuera de Git | `JwtConfig`, `.gitignore` | Arranque |
| Autorización | Cerrado por defecto; permisos globales vs. por sede; verificación en el servicio (`AccessControl`) | `SecurityConfig`, `AccessControl` | `SecurityConfigTests`, `BranchAdminTests` |
| Recursos ajenos | Lo que no es tuyo responde 404 (no se revela que exista) | `SessionManagementService` | `SessionManagementTests` |
| Primer administrador | Solo por comando en el servidor y solo si no existe ningún `GYM_ADMIN` | `GymAdminBootstrapService` | `GymAdminBootstrapTests` |
| Auditoría | Registro de solo inserción; la app no puede modificar ni borrar (permisos de BD) | `AuditLogService`, migración V5 | Verificación manual 6.2 |
| Errores | Problem Details (RFC 9457) con `code`; sin trazas internas; validación sin repetir valores enviados | `GlobalExceptionHandler`, `ProblemDetailsResponseWriter` | Varias |
| Registros (logs) | `toString()` seguros en DTOs con contraseñas/tokens; nunca se registran secretos | DTOs de `identity` | — (revisión de código) |
| Datos personales | Datos privados separados del perfil público; mayoría de edad; aceptación versionada de la política de datos (Ley 1581) | `UserPrivateData`, `DataPolicyAcceptance` | `RegistrationControllerTests` |

## 2. Pendientes conocidos (no bloquean el desarrollo local)

| # | Pendiente | Cuándo |
|---|---|---|
| 1 | **HTTPS** obligatorio y HSTS | Despliegue (Etapa de producción) |
| 2 | **IP real detrás de un proxy**: configurar proxies confiables antes de usar `X-Forwarded-For` (si no, el límite por IP no sirve o se puede falsificar) | Despliegue |
| 3 | **CORS** restringido al dominio de la web | Cuando exista la web (Etapa 13) |
| 4 | El limitador es en memoria: se reinicia al reiniciar y no se comparte entre instancias | Solo si hay más de una instancia |
| 5 | Pwned Passwords falla en modo abierto si el servicio no responde (decisión del Diseño 04) | Revisar con métricas reales |
| 6 | Rotación del `JWT_SECRET` sin cerrar todas las sesiones (soporte de varias claves) | Antes de producción |
| 7 | Autenticación en dos pasos (2FA) para cuentas administrativas | Antes de usar datos reales |
| 8 | Limpieza periódica de tokens y sesiones vencidas | Etapa de tareas programadas |
| 9 | Texto legal de la política de datos, redactado o validado por Imperial Gym | Antes de usuarios reales |
| 10 | Pruebas de penetración básicas (OWASP ZAP, gratuito) contra un despliegue de demostración | Etapa de preparación de producción |

## 3. Cómo reportar o revisar

- Todo cambio de seguridad pasa por una rama y un Pull Request con pruebas.
- Las reglas se aplican en el backend; la interfaz nunca es una medida de seguridad.
