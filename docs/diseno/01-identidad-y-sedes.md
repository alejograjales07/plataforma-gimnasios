# Diseño 01 – Identidad, usuarios y sedes

- **Fecha:** 2026-10-24
- **Estado:** Aprobado (borrador técnico; se convertirá en migraciones Flyway en la Etapa 3)
- **Módulos:** `identity`, `gym-management`
- **Decisiones relacionadas:** ADR 0001, ADR 0002

## 1. Alcance

Define cómo se representan el gimnasio de la instalación, sus sedes y las
personas que usan el sistema. Roles y permisos (Diseño 02), membresías
(Diseño 03) y autenticación (Diseño 04) se construyen sobre esta base.

## 2. Convenciones generales de la base de datos

| Convención | Regla |
|---|---|
| Nombres | Tablas y columnas en inglés, `snake_case`, tablas en plural. |
| Identificadores | `uuid` con valor por defecto `uuidv7()`. Nunca se exponen IDs consecutivos. |
| Fechas y horas | `timestamptz` (UTC). Las fechas de calendario se interpretan con la zona horaria del gimnasio. |
| Auditoría mínima | Toda tabla tiene `created_at` y `updated_at`. |
| Estados | Columnas `varchar` con restricción `CHECK` (en lugar de tipos `enum` de PostgreSQL, que son más difíciles de modificar con migraciones). |
| Textos sin distinción de mayúsculas | Correo y alias se comparan en minúsculas mediante índices únicos sobre `lower(...)`. |
| Eliminación de personas | No se borran físicamente si tienen historial; se **anonimizan** (Ley 1581 de 2012). |

## 3. Tablas

### 3.1 `gym_settings` – configuración del gimnasio de la instalación

Un único registro por instalación.

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `smallint` | PK, siempre `1` (`CHECK (id = 1)`) para garantizar un solo registro |
| `name` | `varchar(120)` | Obligatorio. Nombre comercial (por ejemplo, "Gimnasio Ejemplo") |
| `legal_name` | `varchar(200)` | Opcional. Razón social |
| `tax_id` | `varchar(30)` | Opcional. NIT |
| `timezone` | `varchar(50)` | Obligatorio. Por defecto `America/Bogota` |
| `country_code` | `char(2)` | Obligatorio. Por defecto `CO` |
| `currency` | `char(3)` | Obligatorio. Por defecto `COP` |
| `contact_email` | `varchar(254)` | Opcional |
| `contact_phone` | `varchar(30)` | Opcional |
| `created_at`, `updated_at` | `timestamptz` | Obligatorios |

La marca visual de las apps (nombre de la app, logo, colores, identificador en
las tiendas) se define en la **configuración de compilación** de cada cliente,
no en esta tabla.

### 3.2 `branches` – sedes

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()` |
| `name` | `varchar(120)` | Obligatorio. Único |
| `slug` | `varchar(60)` | Obligatorio. Único. Identificador legible (`sede-norte`) |
| `address` | `varchar(200)` | Opcional |
| `city` | `varchar(80)` | Opcional |
| `phone` | `varchar(30)` | Opcional |
| `status` | `varchar(20)` | `ACTIVE` / `INACTIVE` |
| `created_at`, `updated_at` | `timestamptz` | Obligatorios |

### 3.3 `users` – cuentas

Contiene solo lo necesario para autenticar. **Sin datos personales sensibles.**

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()` |
| `email` | `varchar(254)` | Obligatorio. Único sin distinguir mayúsculas |
| `password_hash` | `varchar(255)` | Obligatorio. Hash robusto (algoritmo definido en el Diseño 04). Nunca la contraseña |
| `email_verified_at` | `timestamptz` | Nulo hasta verificar el correo |
| `status` | `varchar(30)` | `PENDING_VERIFICATION` / `ACTIVE` / `LOCKED` / `DISABLED` / `ANONYMIZED` |
| `failed_login_attempts` | `integer` | Por defecto `0`. Protección contra fuerza bruta |
| `locked_until` | `timestamptz` | Bloqueo temporal tras intentos fallidos |
| `last_login_at` | `timestamptz` | Opcional |
| `created_at`, `updated_at` | `timestamptz` | Obligatorios |

> El **estado de la cuenta** (¿puede iniciar sesión?) es distinto del **estado
> de la membresía** (¿tiene plan vigente?). La membresía se diseña en el Diseño 03.

### 3.4 `user_private_data` – datos personales

Separada de `users` para restringir su acceso a roles autorizados.

| Columna | Tipo | Reglas |
|---|---|---|
| `user_id` | `uuid` | PK y FK → `users.id` |
| `first_names` | `varchar(100)` | Obligatorio |
| `last_names` | `varchar(100)` | Obligatorio |
| `document_type` | `varchar(10)` | `CC` (cédula), `CE` (cédula de extranjería), `PA` (pasaporte), `PPT` (permiso por protección temporal) |
| `document_number` | `varchar(30)` | Obligatorio |
| `birth_date` | `date` | Obligatorio. Se usa para verificar la mayoría de edad |
| `phone` | `varchar(16)` | Opcional. Formato internacional E.164 (por ejemplo, `+573001234567`) |
| `created_at`, `updated_at` | `timestamptz` | Obligatorios |

Restricción: único (`document_type`, `document_number`).

Reglas:
- Nunca aparece en perfiles públicos, listados sociales ni registros (logs).
- El documento **no es** contraseña ni único mecanismo de identificación.
- Solo lo consultan el propio usuario y empleados con permiso explícito (Diseño 02).
- Cifrado adicional a nivel de columna: se evaluará antes de usar datos reales.

### 3.5 `profiles` – perfil visible

| Columna | Tipo | Reglas |
|---|---|---|
| `user_id` | `uuid` | PK y FK → `users.id` |
| `alias` | `varchar(30)` | Obligatorio. Único sin distinguir mayúsculas. Formato: 3–30 caracteres, letras minúsculas, números, `_` y `.` |
| `photo_key` | `varchar(300)` | Opcional. Referencia al archivo en almacenamiento de objetos (no la imagen en la base de datos) |
| `bio` | `varchar(300)` | Opcional |
| `created_at`, `updated_at` | `timestamptz` | Obligatorios |

Alias reservados que no se pueden registrar: `admin`, `soporte`, `oficial`,
el nombre del gimnasio y variantes. La lista vivirá en configuración.

### 3.6 `data_policy_acceptances` – aceptación de la política de datos

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()` |
| `user_id` | `uuid` | FK → `users.id` |
| `policy_version` | `varchar(20)` | Obligatorio. Versión aceptada (por ejemplo, `2026-10`) |
| `accepted_at` | `timestamptz` | Obligatorio |
| `created_at` | `timestamptz` | Obligatorio |

Es un historial: si la política cambia, se registra una nueva aceptación.

## 4. Relaciones

```
gym_settings (1 registro)

branches ──< (sedes del gimnasio; se relacionan con membresías, clases y empleados en diseños posteriores)

users ──1:1── user_private_data
users ──1:1── profiles
users ──1:N── data_policy_acceptances
```

## 5. Reglas de negocio de esta parte

1. Correo, alias y documento son únicos dentro de la instalación.
2. **La app es solo para mayores de 18 años.** El backend calcula la edad con
   `birth_date` y la zona horaria del gimnasio, y rechaza el registro de menores.
   Los clientes menores de edad gestionan su membresía en recepción, fuera de la app.
3. Una cuenta nueva queda en `PENDING_VERIFICATION` hasta verificar el correo.
4. Registrarse exige aceptar la versión vigente de la política de tratamiento de datos.
5. La vinculación de la cuenta con un cliente real del gimnasio (y su membresía)
   se diseña en el Diseño 03; tener una cuenta no implica tener membresía.
6. La eliminación solicitada por el titular anonimiza `user_private_data` y
   `profiles`, marca la cuenta como `ANONYMIZED` y conserva solo lo exigido por
   ley o contabilidad.

## 6. Pendientes

- ~~Menores de edad~~ **Resuelto (2026-10-24):** la app es solo para mayores de
  edad. Al importar registros del gimnasio (Diseño 03), los clientes menores no
  podrán vincularse a una cuenta.
- Consentimientos por canal de comunicación (correo, push, WhatsApp/SMS): se
  diseñarán junto con el módulo de notificaciones.
- Algoritmo de hash y política de contraseñas: Diseño 04.
- Validación legal de la política de tratamiento de datos antes de usar datos reales.
