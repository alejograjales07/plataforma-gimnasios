# Diseño 04 – Autenticación y sesiones

- **Fecha:** 2026-10-26
- **Estado:** Aprobado (borrador técnico; se implementa en la Etapa 6)
- **Módulo:** `identity`
- **Decisiones relacionadas:** Diseño 01, Diseño 02

## 1. Alcance

Cómo una persona demuestra su identidad y cómo se mantiene su sesión en la app
móvil y en la web. Qué puede hacer cada persona está en el Diseño 02.

## 2. Contraseñas

### 2.1 Almacenamiento
- Algoritmo: **Argon2id** (recomendado por OWASP).
- Parámetros iniciales: memoria `m = 19456 KiB` (19 MiB), iteraciones `t = 2`,
  paralelismo `p = 1`, sal de 16 bytes, hash de 32 bytes.
- Implementación: `DelegatingPasswordEncoder` de Spring Security con
  `Argon2PasswordEncoder`. El prefijo del hash identifica el algoritmo, lo que
  permite subir parámetros o cambiar de algoritmo y re-hashear en el siguiente
  inicio de sesión exitoso.

### 2.2 Política (alineada con NIST SP 800-63B-4)
- Longitud mínima: **15 caracteres**. Máxima: **128** (se admiten frases).
- **Sin** reglas de composición obligatorias (mayúsculas, símbolos…).
- **Sin** cambios periódicos obligatorios; solo se fuerza el cambio ante indicios de compromiso.
- Se rechazan contraseñas **filtradas**, consultando *Pwned Passwords* (Have I
  Been Pwned) con k-anonimato: solo se envían los primeros 5 caracteres del hash
  SHA-1; gratis y sin clave. Si el servicio no responde, se permite el registro
  y se registra el evento (no se bloquea a los usuarios por una caída externa).
- Se rechazan contraseñas que contengan el correo o el alias.
- Se permite pegar desde el portapapeles y usar gestores de contraseñas.

## 3. Sesiones

### 3.1 Tokens

| Token | Formato | Duración | Almacenamiento en servidor |
|---|---|---|---|
| Acceso | JWT firmado (HS256, secreto ≥ 256 bits en variable de entorno) | 15 minutos | No se guarda |
| Renovación | Valor aleatorio opaco de 256 bits | 30 días | Solo su hash SHA-256 en `user_sessions` |

Contenido del JWT: `sub` (id de usuario), `sid` (id de sesión), `iat`, `exp`, `jti`.
**No** incluye roles ni permisos.

En cada petición el backend:
1. Valida firma y expiración del JWT.
2. Comprueba que la sesión `sid` siga vigente (con caché breve).
3. Carga roles y permisos actuales desde la base de datos (con caché breve).

Así, revocar una sesión o un rol tiene efecto prácticamente inmediato.

### 3.2 Rotación del token de renovación
- Cada uso entrega un **nuevo** token de renovación e invalida el anterior.
- Todos los tokens de una misma sesión comparten una **familia**. Si se presenta
  un token ya usado (posible robo), se **revoca toda la familia**.
- *Refinamiento (2026-10-30, V4):* cada token de renovación es una fila de
  `user_sessions`. Al rotar, la fila anterior se revoca con motivo `ROTATED` y se
  crea una nueva de la misma familia. Conservar las filas rotadas es lo que
  permite **detectar la reutilización** de un token viejo.

### 3.3 Almacenamiento en los clientes

| Cliente | Dónde |
|---|---|
| App móvil (Expo) | `expo-secure-store` (Keychain en iOS, Keystore en Android) |
| Web (Next.js) | El servidor de Next.js (patrón BFF) guarda los tokens en cookies `HttpOnly`, `Secure`, `SameSite=Lax`. El JavaScript del navegador nunca los ve. Las mutaciones verifican el encabezado `Origin` contra CSRF |

### 3.4 Gestión de sesiones
- Cada inicio de sesión crea un registro en `user_sessions` (dispositivo y fechas).
- El usuario puede **ver sus sesiones**, **cerrar una** o **cerrar todas**.
- Cambiar o restablecer la contraseña **revoca todas las demás sesiones**.
- Desactivar o anonimizar una cuenta revoca todas sus sesiones.

## 4. Verificación de correo y recuperación de contraseña

| Flujo | Token | Validez |
|---|---|---|
| Verificación de correo | Aleatorio de 256 bits, de un solo uso, guardado como hash | 24 horas |
| Recuperación de contraseña | Aleatorio de 256 bits, de un solo uso, guardado como hash | 30 minutos |

Reglas:
- Hasta verificar el correo, la cuenta (`PENDING_VERIFICATION`) **no puede
  iniciar sesión**; se ofrece reenviar el enlace.
- **Respuestas neutras** ("si el correo existe, enviamos instrucciones") para no
  revelar qué correos están registrados.
- Generar un token nuevo invalida los anteriores del mismo propósito.
- **Desarrollo local:** los correos se capturan con **Mailpit** (local y
  gratuito); no se envían correos reales. El proveedor de producción se decidirá
  en la etapa de despliegue.

## 5. Protección contra abuso

| Punto | Medida |
|---|---|
| Inicio de sesión | Límite por IP y por cuenta; esperas progresivas tras fallos (sin bloqueo permanente, para evitar que alguien bloquee cuentas ajenas) |
| Recuperación de contraseña | Límite por correo y por IP |
| Registro | Límite por IP |
| Mensajes de error | Genéricos: "correo o contraseña incorrectos" |

Implementación inicial: limitador en memoria (por ejemplo, Bucket4j), suficiente
para una sola instancia del backend.

## 6. Doble factor (2FA)

- **Clientes:** no en el MVP.
- **Personal** (`RECEPTIONIST`, `MODERATOR`, `BRANCH_ADMIN`, `GYM_ADMIN`):
  **TOTP obligatorio** (apps como Google Authenticator; sin SMS) **antes de usar
  datos reales**. Incluirá códigos de recuperación de un solo uso.

## 7. Fuera del MVP

- Inicio de sesión con Google o Apple (si se ofrece uno social, Apple exige
  ofrecer también "Iniciar sesión con Apple").
- Biometría en la app (Face ID) para desbloquear la sesión guardada.

## 8. Tablas

### 8.1 `user_sessions`

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()`. Es el `sid` del JWT |
| `user_id` | `uuid` | FK → `users.id` |
| `refresh_token_hash` | `char(64)` | Hash SHA-256 (hex) del token vigente. Único |
| `family_id` | `uuid` | Familia de rotación |
| `device_name` | `varchar(100)` | Opcional ("iPhone de Kevin") |
| `user_agent` | `varchar(300)` | Opcional |
| `created_at` | `timestamptz` | Obligatorio |
| `last_used_at` | `timestamptz` | Obligatorio |
| `expires_at` | `timestamptz` | Obligatorio |
| `revoked_at` | `timestamptz` | Nulo mientras esté vigente |
| `revoked_reason` | `varchar(30)` | `LOGOUT` / `LOGOUT_ALL` / `PASSWORD_CHANGED` / `TOKEN_REUSE` / `ACCOUNT_DISABLED` / `ROTATED` |

### 8.2 `one_time_tokens`

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()` |
| `user_id` | `uuid` | FK → `users.id` |
| `purpose` | `varchar(30)` | `EMAIL_VERIFICATION` / `PASSWORD_RESET` |
| `token_hash` | `char(64)` | Hash SHA-256. Único |
| `expires_at` | `timestamptz` | Obligatorio |
| `used_at` | `timestamptz` | Nulo hasta usarse |
| `created_at` | `timestamptz` | Obligatorio |

Las tablas de 2FA se diseñarán al implementarlo.

## 9. Endpoints (borrador)

| Método y ruta | Descripción |
|---|---|
| `POST /api/v1/auth/register` | Crear cuenta (datos, alias, aceptación de política) |
| `POST /api/v1/auth/verify-email` | Confirmar correo con token |
| `POST /api/v1/auth/resend-verification` | Reenviar verificación (respuesta neutra) |
| `POST /api/v1/auth/login` | Iniciar sesión → tokens |
| `POST /api/v1/auth/refresh` | Rotar token de renovación → tokens nuevos |
| `POST /api/v1/auth/logout` | Cerrar la sesión actual |
| `POST /api/v1/auth/password/forgot` | Solicitar recuperación (respuesta neutra) |
| `POST /api/v1/auth/password/reset` | Restablecer con token |
| `POST /api/v1/me/password` | Cambiar contraseña (requiere la actual) |
| `GET /api/v1/me/sessions` | Listar sesiones propias |
| `DELETE /api/v1/me/sessions/{id}` | Cerrar una sesión |
| `DELETE /api/v1/me/sessions` | Cerrar todas las sesiones |

## 10. Registros (logs)

Nunca se registran contraseñas, tokens, hashes, documentos ni teléfonos. Los
eventos de seguridad (inicio de sesión fallido, reutilización de token,
restablecimiento) se registran con el id de usuario y la IP.

## 11. Pruebas mínimas

- La contraseña se guarda con Argon2id y nunca en texto plano.
- Se rechazan contraseñas de menos de 15 caracteres y contraseñas filtradas.
- Un JWT expirado o con firma alterada es rechazado.
- Reutilizar un token de renovación ya usado revoca toda la familia.
- Tras cerrar sesión, el token de acceso de esa sesión deja de funcionar.
- Cambiar la contraseña cierra las demás sesiones.
- "Olvidé mi contraseña" responde igual exista o no el correo.
- Un token de recuperación no se puede usar dos veces ni después de expirar.
- Una cuenta sin correo verificado no puede iniciar sesión.
