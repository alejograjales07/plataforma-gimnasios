# Diseño 08 – Administración del gimnasio

- **Fecha:** 2026-11-03
- **Estado:** Aprobado (2026-11-03)
- **Etapa:** 9
- **Módulos:** `gymmanagement` (configuración, sedes, indicadores), `memberships` (vencimientos, ficha), `classes` (cancelaciones en cascada), `shared` (auditoría, OpenAPI)
- **Decisiones previas aprobadas (2026-11-03):** reglas de clases editables desde el panel; desactivar una sede muestra antes el impacto y exige motivo; "por vencer" con 7 días, configurable.

## 1. Objetivo

Que el gimnasio se administre sin tocar archivos ni la base de datos: su configuración, la consulta de la auditoría, el seguimiento de vencimientos en recepción, indicadores básicos y la documentación de la API para las apps. Se cierran además los pendientes de la Etapa 8B sobre cancelaciones en cascada.

## 2. Documentación de la API: OpenAPI y Swagger UI

- Librería **springdoc-openapi 3.2.0** (`springdoc-openapi-starter-webmvc-ui`), código abierto (Apache 2.0), sin costo. Es la versión que Spring Initializr asocia a Spring Boot 4.1.x (el proyecto usa 4.1.2).
- **Solo en el perfil `local`** (Diseño 05): `/v3/api-docs` y `/swagger-ui.html`. En cualquier otro perfil quedan apagados.
- Esquema de seguridad *Bearer JWT* declarado, para probar endpoints con sesión desde Swagger UI.
- Errores documentados como Problem Details con `code`.

## 3. Configuración del gimnasio (`gym.settings.manage`, solo global)

Migración **V15** agrega a `gym_settings` las reglas que hoy están en `application.yaml`:

| Columna | Por defecto | Rango |
|---|---|---|
| `class_booking_window_days` | 7 | 1–30 |
| `class_cancel_before_hours` | 2 | 0–72 |
| `max_active_reservations` | 3 | 1–20 |
| `class_sessions_ahead_weeks` | 2 | 1–8 |
| `personal_cancel_before_hours` | 12 | 0–168 |
| `instructor_slots_ahead_days` | 60 | 7–180 |
| `rating_window_days` | 30 | 1–90 |
| `expiring_soon_days` | 7 | 1–60 |

- `GET` / `PUT /api/v1/admin/gym-settings`: nombre, razón social, NIT, zona horaria (validada como zona IANA), correo y teléfono de contacto, días de gracia y las reglas anteriores. Auditado con valores antes y después.
- Los servicios de clases leen las reglas de la base de datos. Si aún no existe la fila de configuración, usan los valores por defecto del archivo (como hoy).
- Cambiar una regla aplica **hacia adelante**: no altera reservas ya hechas.

## 4. Cancelaciones en cascada (pendiente 1 de la revisión 8B)

Para no crear ciclos entre módulos (`classes` ya depende de `gymmanagement` y `memberships`):

- **Desactivar una sede** (`gymmanagement`) consulta una interfaz `BranchDependents`, que define `gymmanagement` e implementa `classes`:
  1. `GET /api/v1/admin/branches/{id}/deactivation-impact` devuelve **cuántos** horarios activos, sesiones futuras, reservas grupales, franjas libres y reservas personalizadas se cancelarían.
  2. `POST /api/v1/admin/branches/{id}/deactivate` exige ahora `{ "reason": "…" }`. En la misma transacción se desactiva la sede y se cancela todo lo anterior con ese motivo (`CANCELLED_BY_GYM`), y se retiran las noticias de esos horarios. Todo queda auditado con los conteos.
  3. Las autorizaciones de instructores y los roles de la sede **se conservan** (si la sede se reactiva, vuelven a servir); se informa en el impacto.
- **Anular una membresía** (`memberships`) publica un evento `MembershipCancelledEvent`. `classes` lo escucha en la misma transacción y revisa las reservas futuras de esa persona (grupales y personalizadas). Las que ya no estén cubiertas por otra membresía vigente se cancelan con el motivo "Membresía anulada". Si tiene otra membresía que la cubre, no se toca nada.

## 5. Recepción

- `GET /api/v1/staff/memberships/expiring?branchId=…[&days=]`: miembros de la sede (sede principal del plan o, si no tiene, la sede de venta) cuya membresía vigente vence dentro de `days` (por defecto `expiring_soon_days`) **y no tienen renovación ya pagada**. Alias, nombre, plan, fecha de vencimiento y días restantes; el **teléfono** solo si quien consulta tiene `members.private.read` en la sede (recepción y administración). Permiso: `memberships.register` en la sede. Orden: el que vence primero.
- `GET /api/v1/staff/members/{userId}/summary?branchId=…`: ficha de trabajo. Estado de vinculación y de membresía (como `me/membership`), próximas reservas grupales y personalizadas, y asistencia de los últimos 30 días (asistió / no asistió). Nunca el documento completo. Permiso: `members.private.read` en la sede.

## 6. Auditoría consultable (`audit.read`, solo global)

- `GET /api/v1/admin/audit-logs?from=&to=&action=&entityType=&branchId=&actor=&page=&size=`
- `actor` es un alias exacto. Por defecto los últimos 7 días; rango máximo 92 días; `size` máximo 100.
- Respuesta: fecha, alias de quien actuó (o "Sistema"), acción, tipo y id de la entidad, sede, y datos antes/después (que por diseño nunca contienen datos privados).
- Consultar la auditoría **no** genera una nueva entrada (evita ruido); sí queda en los registros del servidor.

## 7. Indicadores (`reports.read`, permiso nuevo en V15)

`GET /api/v1/admin/dashboard?branchId=…` (BRANCH_ADMIN: su sede; GYM_ADMIN: cualquiera o todas sin `branchId`):

| Indicador | Definición |
|---|---|
| Miembros activos | Con membresía vigente cuya sede principal (o de venta) es la sede |
| Por vencer | Igual que la lista de recepción, solo el número |
| Ventas de los últimos 30 días | Número de membresías registradas (no anuladas) |
| Ocupación de clases (30 días) | Cupos reservados / cupos ofrecidos en sesiones ya realizadas y no canceladas |
| Asistencia (30 días) | Asistió / asistencia marcada |
| Clases con más reservas | Las 5 actividades con más reservas (30 días) |
| Clases personalizadas realizadas (30 días) | Número de `COMPLETED` |
| Instructores aprobados | Número por sede |

Sin datos de personas: solo conteos. `reports.read` se asigna a BRANCH_ADMIN y GYM_ADMIN.

## 8. Seguridad

- Todo se valida en el backend con los permisos indicados; lo de una sede ajena responde 403.
- Configuración, desactivación de sedes y cancelaciones en cascada quedan auditadas.
- Listas paginadas y con rango máximo (auditoría) para evitar descargas masivas.
- Swagger solo en `local`: no expone la estructura de la API en un despliegue.

## 9. Tareas

| Tarea | Contenido |
|---|---|
| 9.1 | Este diseño (aprobación) |
| 9.2 | OpenAPI / Swagger UI en el perfil `local` |
| 9.3 | V15 + configuración del gimnasio editable; clases leen las reglas de la base de datos |
| 9.4 | Cancelaciones en cascada: sede (impacto + motivo) y membresía anulada |
| 9.5 | Recepción: por vencer y ficha del miembro |
| 9.6 | Auditoría consultable |
| 9.7 | Indicadores |
| 9.8 | Revisión de seguridad, documentación y PR |

## 10. Decisiones tomadas durante la implementación (2026-11-04 y 2026-11-05)

| Tema | Decisión |
|---|---|
| Reglas de clases | Una sola fuente: la base de datos. Se retiraron de `application.yaml` y se eliminó `ClassesProperties`; el archivo solo conserva el interruptor de las tareas automáticas |
| Respuesta de desactivar sede | `{ "branch": …, "cancelled": {…} }`; reactivar no recupera lo cancelado |
| Motivo en reservas grupales | Migración V16: `class_reservations.cancellation_reason` (por ejemplo, "Membresía anulada"); "Mis reservas" lo muestra |
| Ficha del miembro | Cada consulta se audita (`MEMBER_SUMMARY_VIEWED`), igual que la búsqueda de recepción |
| Indicadores | Además del número de ventas, el valor vendido en pesos (dato del negocio). Los porcentajes son `null` cuando no hay clases realizadas |
| Auditoría | Un alias inexistente en el filtro devuelve una lista vacía; consultar no crea entradas |

## 11. Fuera de alcance (etapas siguientes)

- Avisos automáticos de vencimiento y de cancelaciones: Etapa 10 (notificaciones).
- Exportar a Excel/CSV: cuando el gimnasio lo pida.
- Congelar membresías: pendiente de la respuesta del gimnasio de referencia.
