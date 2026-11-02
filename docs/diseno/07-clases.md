# Diseño 07 – Clases grupales y clases personalizadas

- **Fecha:** 2026-11-02
- **Estado:** Propuesto (pendiente de aprobación)
- **Módulo:** `classes` (usa `memberships`, `gymmanagement` y `social`)
- **Decisiones relacionadas:** Diseño 02 (permisos), Diseño 03 (miembro activo y sedes del plan), Diseño 06 (noticias automáticas), `docs/requisitos/clases-y-clases-personalizadas.md`

## 1. Decisiones aprobadas (2026-11-02)

| Tema | Decisión |
|---|---|
| ¿Qué planes incluyen clases grupales? | **Todos excepto el pase de un día** (Imperial). Lo decide el indicador `includesGroupClasses` de cada plan, guardado en la copia del plan de cada membresía |
| Reservas de clases grupales | Se abren **7 días antes**; se cancelan hasta **2 horas antes**; máximo **3 reservas futuras** por persona; las inasistencias se registran sin sanciones automáticas. Todo configurable |
| Cobro de clases personalizadas | **Fuera de la app, directamente con el instructor.** La app muestra tarifa y disponibilidad y agenda. Solo ofrecen servicios instructores **aprobados por el gimnasio**. Comisiones y pagos en línea: Etapa 11 |
| Membresía para clase personalizada | **Sí**, membresía activa con acceso a la sede de la clase |
| Cancelación de clase personalizada | Miembro: hasta **12 horas antes**. Instructor: cuando sea, con motivo. Si el gimnasio **revoca** a un instructor, sus reservas futuras se cancelan solas (auditado) |
| Calificaciones | **Sí: de 1 a 5 mancuernas**, solo quien tomó la clase |

## 2. Clases grupales

### 2.1 Tablas

**`class_types`** – actividades: Rumbaterapia, Spinning, Abdomen, Boxeo, Crossfit…
`id`, `name` (único sin mayúsculas), `description`, `is_active`, fechas.

**`class_schedules`** – horario semanal que publica el gimnasio:

| Columna | Reglas |
|---|---|
| `class_type_id`, `branch_id` | Obligatorios |
| `instructor_user_id` | Opcional (instructor aprobado en esa sede) |
| `day_of_week` | 1 = lunes … 7 = domingo |
| `start_time`, `duration_minutes` | Hora local del gimnasio; 15–240 minutos |
| `capacity` | 1–200 cupos |
| `valid_from`, `valid_until` | Desde cuándo y (opcional) hasta cuándo se repite |
| `status` | `ACTIVE` / `CANCELLED` (con fecha, quién y motivo) |

**`class_sessions`** – cada ocurrencia concreta (por ejemplo, "Rumbaterapia, lunes 9 de nov, 7:00 p. m."):
`schedule_id`, `branch_id`, `class_type_id`, `instructor_user_id`, `starts_at`, `ends_at`,
`capacity`, `reserved_count`, `status` (`SCHEDULED` / `CANCELLED` con motivo). Única por (`schedule_id`, `starts_at`).

- Se generan automáticamente para las **próximas 2 semanas** (al crear el horario y una vez al día).
- Festivos o imprevistos: el gimnasio **cancela esa sesión** puntual, con motivo.

**`class_reservations`**: `session_id`, `user_id`, `status` (`BOOKED` / `CANCELLED_BY_MEMBER` /
`CANCELLED_BY_GYM`), `attendance` (`ATTENDED` / `NO_SHOW`, opcional), fechas. Una reserva vigente por persona y sesión.

### 2.2 Reglas

- Reserva quien es **miembro activo**, con un plan que **incluye clases grupales** y que da **acceso a la sede** de la clase (`requireActiveMemberAt`).
- Solo sesiones que empiezan dentro de los próximos 7 días y que aún no empiezan.
- **Cupos sin sobreventa:** el cupo se toma con una sola instrucción atómica
  (`UPDATE ... SET reserved_count = reserved_count + 1 WHERE reserved_count < capacity`).
  Si dos personas reservan el último cupo al mismo tiempo, solo una lo obtiene.
- Máximo 3 reservas futuras por persona.
- Cancelar libera el cupo; solo hasta 2 horas antes del inicio.
- Asistencia: la marcan el instructor de la sesión o recepción de la sede (`classes.attendees.read`).
- Lista de inscritos: alias y nombre, **nunca** documento ni teléfono (Diseño 02, regla 7).
- **Noticia automática:** al crear un horario se publica una sola noticia, por ejemplo
  "Nueva clase: Rumbaterapia — lunes 7:00 p. m., Sede Centro" (origen `CLASS_OPENED`, referencia = horario).
  Si el horario se cancela, la noticia se retira y las reservas futuras se cancelan.
- Administran tipos, horarios y sesiones: `classes.manage` en la sede (BRANCH_ADMIN, GYM_ADMIN). Auditado.

## 3. Instructores

Tablas existentes (V3): `instructor_profiles` (tipo `INTERNAL`/`EXTERNAL`, especialidades, biografía)
e `instructor_authorizations` (por sede: `PENDING` → `APPROVED` / `REJECTED` / `REVOKED`, con motivo).
Se agrega `display_name` (nombre profesional, opcional) al perfil.

- **Interno:** un administrador con `instructors.authorize` lo da de alta directamente (perfil `INTERNAL`, autorización `APPROVED`, rol `INSTRUCTOR` en la sede).
- **Externo:** con su cuenta activa **solicita** trabajar en una o varias sedes → el administrador **aprueba** (se le asigna el rol `INSTRUCTOR` en esa sede) o **rechaza** con motivo.
- **Revocar:** quita el rol en esa sede, cancela sus franjas y reservas futuras en esa sede y queda auditado.
- Perfil público: nombre profesional o alias, tipo (la app muestra claramente **"Instructor externo"**), especialidades, biografía, sedes, tarifas desde y calificación.

## 4. Clases personalizadas

**`instructor_slots`** – franjas que publica el instructor:
`instructor_user_id`, `branch_id` (debe estar aprobado ahí), `starts_at`, `ends_at`, `price_cop`,
`status` (`OPEN` / `BOOKED` / `CANCELLED`). Un instructor nunca tiene dos franjas que se crucen
(restricción de exclusión, como en las membresías). Hasta 60 días adelante.

**`personal_bookings`**: `slot_id`, `member_id`, `instructor_user_id`, `status`:

```
REQUESTED ──(instructor confirma)──> CONFIRMED ──(después de la clase)──> COMPLETED / NO_SHOW
    │                                    │
    └─ rechaza / cancela ────────────────┴──> CANCELLED_BY_MEMBER / _BY_INSTRUCTOR / _BY_GYM
```

- El miembro reserva una franja abierta → queda `REQUESTED` y la franja `BOOKED` (nadie más la toma).
- El instructor **confirma** (después de acordar el pago con el miembro) o rechaza (la franja se vuelve a abrir).
- La app muestra la tarifa y el aviso: **"El pago se acuerda directamente con el instructor."**
- Una reserva vigente por franja (garantizado en la base de datos).
- Cancelaciones según la sección 1. Toda cancelación reabre la franja si aún es futura.
- Permisos: el instructor gestiona solo **sus** franjas y reservas (`instructor.availability.manage` en la sede).

### 4.1 Calificaciones – `instructor_ratings`

- **De 1 a 5 mancuernas**, una por reserva `COMPLETED`, solo por el miembro que tomó la clase, hasta 30 días después.
- El perfil muestra el promedio y el número de calificaciones **solo cuando hay al menos 3**, para que no se pueda saber quién calificó.
- Sin comentarios por ahora (evita tener que moderar reseñas); se pueden agregar después.

## 5. Configuración (`gym.classes.*`, por instalación)

| Parámetro | Imperial |
|---|---|
| `booking-window-days` | 7 |
| `cancel-before-hours` (grupales) | 2 |
| `max-active-reservations` | 3 |
| `sessions-ahead-weeks` | 2 |
| `personal-cancel-before-hours` | 12 |
| `slots-ahead-days` | 60 |
| `rating-window-days` | 30 |

## 6. Pendientes

- ¿La Ticketera incluye clases grupales? (por confirmar con Imperial).
- Lista de espera cuando una clase se llena (mejora posterior).
- Responsabilidad del gimnasio frente a instructores externos (acuerdos, seguros, datos personales): la define Imperial con asesoría legal.
- Notificaciones (clase cancelada, reserva confirmada, recordatorio): Etapa 10.
