# Diseño 02 – Roles y permisos

- **Fecha:** 2026-10-26
- **Estado:** Aprobado (borrador técnico; se convertirá en migraciones Flyway en la Etapa 3)
- **Módulos:** `identity`, `gym-management`, `classes`, `moderation`
- **Decisiones relacionadas:** ADR 0002, Diseño 01

## 1. Conceptos

| Concepto | Pregunta que responde |
|---|---|
| **Rol** | ¿Qué función cumple la persona en el gimnasio? |
| **Permiso** | ¿Qué acción concreta puede ejecutar? |
| **Alcance** | ¿Dónde puede ejecutarla? (todas las sedes o una sede concreta) |
| **Estado de membresía** | ¿El cliente tiene su plan vigente? (Diseño 03, independiente del rol) |

El backend verifica **permisos y alcance**, nunca solo el nombre del rol. Así, en
el futuro podrán existir roles personalizados sin reescribir la lógica.

## 2. Roles

| Código | Nombre | Alcance | Asignación |
|---|---|---|---|
| `MEMBER` | Miembro | Global (sus propios datos) | Automática al crear la cuenta |
| `INSTRUCTOR` | Instructor (interno o externo) | Por sede autorizada | Aprobación de `BRANCH_ADMIN` / `GYM_ADMIN` |
| `RECEPTIONIST` | Recepción | Por sede | `BRANCH_ADMIN` de esa sede o `GYM_ADMIN` |
| `MODERATOR` | Moderador | Global (la comunidad es del gimnasio) | `GYM_ADMIN` |
| `BRANCH_ADMIN` | Administrador de sede | Por sede | `GYM_ADMIN` |
| `GYM_ADMIN` | Administrador general | Global | `GYM_ADMIN` (el primero, por comando de instalación) |

Una persona puede tener varios roles (por ejemplo, `MEMBER` + `INSTRUCTOR`).

## 3. Permisos

| Código | Descripción | Roles (alcance) |
|---|---|---|
| `profile.self.manage` | Ver y editar su propio perfil y datos | Todos |
| `members.private.read` | Ver datos privados de clientes (documento, teléfono) | RECEPTIONIST (sede), BRANCH_ADMIN (sede), GYM_ADMIN |
| `members.link` | Vincular una cuenta con un registro del gimnasio | RECEPTIONIST (sede), BRANCH_ADMIN (sede), GYM_ADMIN |
| `memberships.manual_adjust` | Registrar renovaciones manuales y corregir fechas (auditado) | RECEPTIONIST (sede), BRANCH_ADMIN (sede), GYM_ADMIN |
| `news.publish` | Publicar noticias oficiales en nombre del gimnasio | BRANCH_ADMIN (sede), GYM_ADMIN |
| `classes.manage` | Crear, modificar y cancelar clases grupales | BRANCH_ADMIN (sede), GYM_ADMIN |
| `classes.attendees.read` | Ver inscritos (alias y nombre, sin datos privados) | INSTRUCTOR (sus clases), RECEPTIONIST (sede), BRANCH_ADMIN (sede), GYM_ADMIN |
| `instructor.availability.manage` | Publicar y gestionar su disponibilidad y reservas personalizadas | INSTRUCTOR (sedes autorizadas) |
| `instructors.authorize` | Aprobar, rechazar o revocar instructores | BRANCH_ADMIN (sede), GYM_ADMIN |
| `moderation.manage` | Revisar reportes, ocultar contenido, restringir usuarios | MODERATOR, GYM_ADMIN |
| `staff.roles.assign` | Asignar y revocar roles de personal | BRANCH_ADMIN (solo `RECEPTIONIST` de su sede), GYM_ADMIN (todos) |
| `branches.manage` | Crear y editar sedes | GYM_ADMIN |
| `plans.manage` | Crear y editar planes de membresía | GYM_ADMIN |
| `gym.settings.manage` | Editar la configuración del gimnasio | GYM_ADMIN |
| `audit.read` | Consultar el registro de auditoría | GYM_ADMIN |

Los permisos específicos de módulos futuros (pagos, notificaciones, clases
personalizadas) se añadirán en sus diseños, siguiendo el mismo formato.

## 4. Reglas de seguridad

1. **Verificación en el backend en cada petición:** permiso + alcance. Fuera de
   alcance → `403 Forbidden`. Recurso inexistente o no visible → `404 Not Found`
   (para no revelar la existencia de datos ajenos).
2. **Sin autoescalada:** nadie se asigna roles a sí mismo ni otorga un rol
   superior al suyo.
3. **Siempre al menos un `GYM_ADMIN` activo:** no se puede revocar ni desactivar el último.
4. **Primer `GYM_ADMIN` por comando de instalación** ejecutado por quien
   administra el servidor. No existe endpoint público para crear administradores.
5. **Auditoría obligatoria** de asignación y revocación de roles, autorización de
   instructores, correcciones de fechas y acciones de moderación.
6. **Sin cuentas maestras ocultas** para el proveedor técnico. El soporte se hace
   con una cuenta visible, creada por el gimnasio y auditada.
7. **Mínimo privilegio:** los instructores ven alias y nombre de sus alumnos, nunca
   su documento ni teléfono.
8. **Noticias oficiales en nombre del gimnasio:** se muestran con el
   nombre del gimnasio y son generales (las ven todos los miembros); pueden llevar una
   sede como etiqueta informativa. Internamente se registra el empleado que
   publicó (ajustado el 2026-11-01, ver Diseño 06).

## 5. Tablas

### 5.1 `roles`

| Columna | Tipo | Reglas |
|---|---|---|
| `code` | `varchar(30)` | PK (`MEMBER`, `INSTRUCTOR`, …) |
| `name` | `varchar(60)` | Obligatorio |
| `scope_type` | `varchar(10)` | `GLOBAL` / `BRANCH` |
| `rank` | `smallint` | Jerarquía para impedir otorgar roles superiores |

Datos fijos cargados por migración.

### 5.2 `permissions`

| Columna | Tipo | Reglas |
|---|---|---|
| `code` | `varchar(60)` | PK (`news.publish`, …) |
| `description` | `varchar(200)` | Obligatorio |

Datos fijos cargados por migración.

### 5.3 `role_permissions`

| Columna | Tipo | Reglas |
|---|---|---|
| `role_code` | `varchar(30)` | FK → `roles.code` |
| `permission_code` | `varchar(60)` | FK → `permissions.code` |

PK compuesta (`role_code`, `permission_code`).

### 5.4 `user_roles`

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()` |
| `user_id` | `uuid` | FK → `users.id` |
| `role_code` | `varchar(30)` | FK → `roles.code` |
| `branch_id` | `uuid` | FK → `branches.id`. **Nulo** para roles `GLOBAL`; **obligatorio** para roles `BRANCH` |
| `granted_by` | `uuid` | FK → `users.id`. Nulo solo para el comando de instalación |
| `granted_at` | `timestamptz` | Obligatorio |
| `revoked_by` | `uuid` | FK → `users.id`. Opcional |
| `revoked_at` | `timestamptz` | Nulo mientras el rol esté vigente |

Restricciones:
- Índice único parcial sobre (`user_id`, `role_code`, `branch_id`) donde
  `revoked_at IS NULL`, con `NULLS NOT DISTINCT` para que tampoco se dupliquen
  roles globales vigentes.
- La coherencia entre `scope_type` del rol y `branch_id` se valida en el servicio
  (y opcionalmente con un trigger).
- Las asignaciones no se borran: se revocan, para conservar el historial.

### 5.5 `instructor_profiles`

| Columna | Tipo | Reglas |
|---|---|---|
| `user_id` | `uuid` | PK y FK → `users.id` |
| `instructor_type` | `varchar(10)` | `INTERNAL` / `EXTERNAL` |
| `specialties` | `varchar(300)` | Opcional (estructura detallada en el diseño de clases) |
| `professional_bio` | `varchar(1000)` | Opcional |
| `created_at`, `updated_at` | `timestamptz` | Obligatorios |

### 5.6 `instructor_authorizations`

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()` |
| `instructor_user_id` | `uuid` | FK → `instructor_profiles.user_id` |
| `branch_id` | `uuid` | FK → `branches.id` |
| `status` | `varchar(10)` | `PENDING` / `APPROVED` / `REJECTED` / `REVOKED` |
| `requested_at` | `timestamptz` | Obligatorio |
| `decided_by` | `uuid` | FK → `users.id`. Opcional |
| `decided_at` | `timestamptz` | Opcional |
| `reason` | `varchar(500)` | Obligatorio al rechazar o revocar |
| `created_at`, `updated_at` | `timestamptz` | Obligatorios |

Una sola autorización `PENDING` o `APPROVED` por instructor y sede. Al aprobarse,
el servicio crea el `user_roles` de `INSTRUCTOR` para esa sede; al revocarse, lo revoca.

## 6. Flujos

### 6.1 Instructor externo
1. Se registra en la app como cualquier persona (rol `MEMBER`).
2. Solicita ser instructor: completa `instructor_profiles` y elige sedes →
   `instructor_authorizations` en `PENDING`.
3. `BRANCH_ADMIN` de la sede (o `GYM_ADMIN`) aprueba o rechaza, con auditoría.
4. Aprobado → rol `INSTRUCTOR` en esa sede; puede publicar disponibilidad.
5. Revocado → pierde el rol en esa sede. El tratamiento de reservas futuras se
   define en el diseño de clases.

### 6.2 Instructor interno
Un `BRANCH_ADMIN` o `GYM_ADMIN` lo da de alta directamente (perfil `INTERNAL` y
autorización `APPROVED`), sin solicitud.

### 6.3 Primer administrador
Al instalar para un nuevo gimnasio, un comando de administración crea la cuenta
del primer `GYM_ADMIN` y la configuración inicial. Se define en la Etapa 6.

## 7. Pruebas mínimas exigidas (Etapa 6 y siguientes)

- Un `MEMBER` no puede ejecutar ninguna acción administrativa manipulando la petición.
- Un `BRANCH_ADMIN` de una sede no puede actuar sobre otra sede.
- Un `INSTRUCTOR` no ve datos privados de alumnos.
- Nadie puede asignarse roles a sí mismo ni otorgar un rol superior.
- No se puede revocar el último `GYM_ADMIN`.
- Cada asignación o revocación de rol genera un registro de auditoría.
