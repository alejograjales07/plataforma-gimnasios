# Diseño 03 – Planes, membresías, ingresos y vinculación

- **Fecha:** 2026-10-26
- **Estado:** Aprobado. Reglas de fechas confirmadas con el gimnasio el 2026-10-31;
  ver la sección 13 para lo que cambió al implementarlo.
- **Módulo:** `memberships`
- **Decisiones relacionadas:** ADR 0002, Diseño 01, Diseño 02
- **Referencia de negocio:** `docs/clientes/gimnasio-de-referencia.md`

## 1. Conceptos

| Concepto | Significado |
|---|---|
| **Plan** | Producto que vende el gimnasio (Mensual, Plan Ultra, Ticketera…). |
| **Membresía** | Un período concreto que un cliente adquirió de un plan. Cada renovación es una membresía nueva. |
| **Estado efectivo** | Situación actual del cliente, **calculada por el servidor**; no se edita a mano. |
| **Ingreso (check-in)** | Registro de que un cliente entró a una sede en un momento dado. |
| **Vinculación** | Confirmación presencial de que una cuenta de la app pertenece a un cliente real del gimnasio. |

## 2. Planes – `membership_plans`

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()` |
| `code` | `varchar(40)` | Único. Ej.: `MENSUAL`, `ULTRA`, `TICKETERA_15` |
| `name` | `varchar(80)` | Obligatorio |
| `description` | `varchar(1000)` | Texto comercial (obsequios, apoyo de entrenador…) |
| `plan_type` | `varchar(15)` | `TIME_BASED` (por tiempo) / `VISIT_PACK` (por entradas) |
| `duration_unit` | `varchar(10)` | `MONTHS` / `DAYS` |
| `duration_value` | `smallint` | > 0. Ej.: 1 mes, 3 meses, 30 días |
| `visits_included` | `smallint` | Obligatorio solo si `VISIT_PACK`. Ej.: 15 |
| `max_visits_per_day` | `smallint` | Por defecto 1. Ingresos que consumen entrada por día |
| `validity_starts_on` | `varchar(15)` | `PURCHASE` (desde la compra) / `FIRST_VISIT` (desde el primer ingreso). Por confirmar para la ticketera |
| `branch_access` | `varchar(15)` | `HOME_BRANCH` / `ALL_BRANCHES` / `SELECTED_BRANCHES` |
| `includes_group_classes` | `boolean` | Si da acceso a clases grupales sin costo extra |
| `guest_passes_per_month` | `smallint` | Por defecto 0. Ultra: 4 |
| `guest_passes_per_branch_per_month` | `smallint` | Opcional. Ultra: 2 |
| `price_cop` | `bigint` | Precio en pesos colombianos (entero, sin decimales). ≥ 0 |
| `is_active` | `boolean` | Los planes no se borran: se desactivan |
| `sort_order` | `smallint` | Orden de presentación |
| `created_at`, `updated_at` | `timestamptz` | Obligatorios |

### 2.1 `membership_plan_branches`
Solo para `SELECTED_BRANCHES`: (`plan_id`, `branch_id`), PK compuesta.

## 3. Membresías – `memberships`

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()` |
| `user_id` | `uuid` | FK → `users.id` |
| `plan_id` | `uuid` | FK → `membership_plans.id` |
| `home_branch_id` | `uuid` | FK → `branches.id`. Obligatorio si el plan es `HOME_BRANCH` |
| `plan_name_snapshot` | `varchar(80)` | Copia al momento de la compra |
| `price_cop_snapshot` | `bigint` | Precio pagado |
| `plan_snapshot` | `jsonb` | Copia de las condiciones del plan (acceso, clases, invitados, entradas) |
| `start_date` | `date` | Fecha de calendario (zona del gimnasio). Nula si `FIRST_VISIT` y aún sin ingresos |
| `end_date` | `date` | Inclusiva. Nula en el mismo caso |
| `visits_included` | `smallint` | Copia del plan (solo `VISIT_PACK`) |
| `visits_used` | `smallint` | Por defecto 0. `CHECK (visits_used <= visits_included)` |
| `origin` | `varchar(15)` | `RECEPTION` / `ONLINE_PAYMENT` / `IMPORT` |
| `payment_reference` | `varchar(100)` | Opcional (Etapa de pagos) |
| `registered_by` | `uuid` | FK → `users.id`. Empleado que la registró (nulo si fue pago en línea) |
| `suspended_at` | `timestamptz` | Opcional |
| `suspension_reason` | `varchar(500)` | Obligatorio si está suspendida |
| `cancelled_at` | `timestamptz` | Opcional (anulación por error o reembolso) |
| `cancellation_reason` | `varchar(500)` | Obligatorio si está anulada |
| `created_at`, `updated_at` | `timestamptz` | Obligatorios |

Reglas:
- **Snapshot:** cambiar el precio o las condiciones de un plan no altera membresías ya adquiridas.
- Las membresías no se borran: se **anulan** con motivo y auditoría.
- Cualquier corrección manual de fechas requiere `memberships.manual_adjust` y genera auditoría con valores anteriores y nuevos.

## 4. Estado efectivo (calculado)

Se calcula en el servidor con la **fecha actual en la zona horaria del gimnasio**.
Nunca depende del reloj del teléfono.

| Prioridad | Estado | Condición |
|---|---|---|
| 1 | `PENDING_VERIFICATION` | La cuenta no está vinculada (sección 7) |
| 2 | `SUSPENDED` | La membresía vigente tiene `suspended_at` |
| 3 | `ACTIVE` | Existe una membresía no anulada con `start_date ≤ hoy ≤ end_date + días de gracia` y, si es `VISIT_PACK`, `visits_used < visits_included` |
| 4 | `SCHEDULED` | No hay membresía activa, pero existe una con `start_date > hoy` |
| 5 | `EXPIRED` | Tuvo membresías y ninguna cumple lo anterior |
| 6 | `NONE` | Vinculado, sin ninguna membresía registrada |

~~Una ticketera `FIRST_VISIT`…~~ Descartado: todo plan empieza el día de la compra (sección 13).

Parámetro en configuración del gimnasio: `grace_days` (por defecto 0).

## 5. Reglas de renovación y fechas

1. **Renovación anticipada (confirmado):** la nueva membresía empieza el día siguiente al
   `end_date` de la vigente (no se pierden días) → estado `SCHEDULED` hasta entonces.
   Ejemplo: mensualidad hasta el 30-nov pagada el 25-nov → la nueva empieza el 1-dic.
2. **Renovación tras vencimiento:** empieza el día de la renovación.
3. **Meses calendario (confirmado):** la membresía vence el día anterior al mismo
   número de día del mes siguiente; ese día se vuelve a pagar.
   Si ese número de día no existe en el mes final, vence el último día de ese mes
   y se paga el día 1 del mes siguiente.

   | Compra | Último día con acceso | Próximo pago |
   |---|---|---|
   | 13-oct | 12-nov | 13-nov |
   | 31-oct | 30-nov | 1-dic |
   | 31-ene | 28-feb (29 en bisiesto) | 1-mar |
   | 28-feb | 27-mar | 28-mar |

   Para planes de varios meses se suman los meses de una vez (31-oct + 3 meses →
   vence 30-ene).
4. **Días (`DAYS`, confirmado):** `end_date = start_date + duration_value − 1`; el día
   de la compra cuenta. Ticketera de 30 días comprada el 31-oct → último día 29-nov.
5. **Superposición:** el backend impide dos membresías del mismo cliente que se
   solapen en fechas (validación en servicio con bloqueo de fila del usuario).

## 6. Ingresos – `check_ins`

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()` |
| `user_id` | `uuid` | FK → `users.id` |
| `membership_id` | `uuid` | FK → `memberships.id` |
| `branch_id` | `uuid` | FK → `branches.id` |
| `checked_in_at` | `timestamptz` | Obligatorio |
| `local_date` | `date` | Fecha en la zona del gimnasio (para límites diarios) |
| `consumed_visit` | `boolean` | Si descontó una entrada |
| `method` | `varchar(15)` | `RECEPTION` (MVP) / `QR` (futuro) |
| `registered_by` | `uuid` | FK → `users.id`. Empleado que lo registró |
| `created_at` | `timestamptz` | Obligatorio |

Reglas:
- Solo con estado `ACTIVE` y si la membresía cubre esa sede.
- `VISIT_PACK`: se valida y descuenta en **una sola transacción** con bloqueo de
  la fila de la membresía, para que dos registros simultáneos no gasten la misma entrada.
- Respeta `max_visits_per_day`; un segundo ingreso el mismo día puede registrarse
  sin consumir entrada si la política lo permite.
- Configuración del gimnasio: `check_in_required_for_time_plans` (por defecto `false`).
- Futuro: QR personal en la app, rotativo y de corta duración, escaneado en recepción.

## 7. Invitados – `guest_visits`

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()` |
| `host_user_id` | `uuid` | FK → `users.id`. Cliente que invita |
| `membership_id` | `uuid` | FK → `memberships.id` |
| `branch_id` | `uuid` | FK → `branches.id` |
| `guest_name` | `varchar(120)` | Obligatorio |
| `guest_document_number` | `varchar(30)` | Opcional (mínimo necesario; definir con el gimnasio) |
| `visited_at` | `timestamptz` | Obligatorio |
| `registered_by` | `uuid` | FK → `users.id` |
| `created_at` | `timestamptz` | Obligatorio |

El backend controla los límites del plan por mes calendario y por sede.

## 8. Vinculación de la cuenta – `member_verifications`

| Columna | Tipo | Reglas |
|---|---|---|
| `user_id` | `uuid` | PK y FK → `users.id` |
| `status` | `varchar(15)` | `PENDING` / `VERIFIED` / `REJECTED` |
| `external_client_id` | `varchar(60)` | Opcional. ID del cliente en el sistema actual del gimnasio, si existe |
| `verified_by` | `uuid` | FK → `users.id` |
| `verified_at` | `timestamptz` | Opcional |
| `verification_branch_id` | `uuid` | FK → `branches.id`. Sede donde se verificó |
| `notes` | `varchar(500)` | Opcional |
| `created_at`, `updated_at` | `timestamptz` | Obligatorios |

Flujo MVP (presencial):
1. La persona crea su cuenta en la app → `PENDING`.
2. En recepción, un empleado con `members.link` verifica el **documento físico**,
   localiza la cuenta (alias, correo o QR) y la marca `VERIFIED`.
3. Registra la membresía vigente del cliente (plan, fechas, entradas restantes).

Reglas:
- Nunca se vincula automáticamente solo por coincidencia de cédula.
- Una futura importación masiva (Excel/software del gimnasio) servirá para
  precargar datos, pero la verificación de identidad seguirá siendo necesaria.
- Toda vinculación o rechazo queda auditado.

## 9. Configuración del gimnasio (añadir a `gym_settings`)

| Parámetro | Por defecto |
|---|---|
| `grace_days` | 0 |
| `check_in_required_for_time_plans` | `false` |
| `month_calculation` | `CALENDAR_MONTH` (alternativa: `THIRTY_DAYS`) |

## 10. Permisos nuevos

| Código | Descripción | Roles |
|---|---|---|
| `checkins.register` | Registrar ingresos e invitados | RECEPTIONIST (sede), BRANCH_ADMIN (sede), GYM_ADMIN |
| `memberships.register` | Registrar una membresía pagada en recepción | RECEPTIONIST (sede), BRANCH_ADMIN (sede), GYM_ADMIN |

`members.link` y `memberships.manual_adjust` ya existen (Diseño 02).

## 11. Pruebas mínimas

- El estado cambia a `EXPIRED` al día siguiente del `end_date` según la zona del gimnasio.
- Dos ingresos simultáneos sobre una ticketera con 1 entrada restante: solo uno se acepta.
- Un plan `HOME_BRANCH` no permite ingresar a otra sede.
- Cambiar el precio de un plan no altera membresías existentes.
- Una renovación anticipada no se solapa ni pierde días.
- Un `MEMBER` no puede registrarse ingresos ni membresías a sí mismo.

## 12. Pendientes

Ver la sección "Preguntas pendientes" en `docs/clientes/gimnasio-de-referencia.md`.

## 13. Ajustes al implementar (2026-10-31, Etapa 7)

### 13.1 Respuestas del gimnasio
- Mes calendario, según la tabla de la sección 5.
- Sin días de gracia (`grace_days = 0`).
- Todo plan empieza **el día de la compra**, también la ticketera
  ("vigencia de 30 días desde la fecha de activación" = desde la compra;
  comprada el 31-oct se puede usar hasta el 29-nov).
- Un pago anticipado no hace perder días: el nuevo período empieza al día
  siguiente del vencimiento actual.

### 13.2 Cambios respecto al diseño original
| Diseño original | Implementación | Motivo |
|---|---|---|
| `validity_starts_on` (`PURCHASE` / `FIRST_VISIT`) | Eliminado | Todo plan empieza en la compra |
| `gym_settings.month_calculation` | Eliminado | Un plan "de 30 días" se define con `DAYS` = 30; `MONTHS` siempre es mes calendario |
| `check_ins`, `guest_visits`, `max_visits_per_day`, cupos de invitados, `check_in_required_for_time_plans` | Aplazados | Opción A aprobada: no se necesitan para comunidad ni clases (ADR 0003). Se agregan con una migración nueva |
| `suspended_at`, `suspension_reason` y estado `SUSPENDED` | Aplazados | Falta la regla de congelamiento (pregunta 6) |
| `member_verifications.status` con `PENDING` | Solo `VERIFIED` / `REJECTED`; **sin fila = pendiente** | Evita crear filas para cada cuenta nueva |
| `verified_by`, `verified_at`, `verification_branch_id` | `reviewed_by`, `reviewed_at`, `review_branch_id` (obligatorios) | También registran los rechazos |
| Recepción "verifica el documento físico" viendo los datos guardados | Recepción **digita** el tipo y número del documento físico y el servidor solo responde si coincide; la búsqueda muestra nombres y los 3 últimos caracteres del documento, nunca el número completo | La búsqueda no sirve para extraer cédulas; cada búsqueda queda auditada (`MEMBER_LOOKUP`) |
| Búsqueda por "alias, correo o QR" | Correo o alias **exactos**, por `POST` (el correo no queda en la URL). QR más adelante | Sin búsquedas parciales ni listados de clientes |
| — | `memberships.sold_at_branch_id` | Saber en qué sede se vendió (autorización por sede) |
| — | `memberships.cancelled_by` | Saber quién anuló |
| Superposición validada solo en el servicio | Además, restricción de exclusión `m_no_overlap` (extensión `btree_gist`) | Defensa en profundidad |
| — | La aplicación no puede borrar planes, vinculaciones ni membresías | Se desactivan o anulan, nunca se borran |

Migraciones: V6 (planes y `grace_days`), V7 (vinculación), V8 (membresías).

### 13.3 Venta en recepción (Tarea 7.5)
- Solo se vende a cuentas **vinculadas** (`VERIFIED`) y nunca a la propia cuenta.
- El precio es siempre el del plan (sin descuentos manuales por ahora).
- `HOME_BRANCH` sin sede indicada → la sede del cliente es la sede de venta.
- **Cargar una membresía que el cliente ya tenía** (al pasar del sistema actual a
  la app): se envía `startDate` (entre un año atrás y un mes adelante) y, en
  ticketeras, `visitsUsed`. Exige además `memberships.manual_adjust` y la
  auditoría lo marca con `"manual": true`.
- **Anular** exige motivo y `memberships.manual_adjust` en la sede de venta. Las
  membresías posteriores **no** se corren automáticamente; si hace falta, se
  anulan y se registran de nuevo.
- La corrección de fechas de una membresía ya registrada queda para cuando el
  gimnasio la necesite (por ahora: anular y volver a registrar).

