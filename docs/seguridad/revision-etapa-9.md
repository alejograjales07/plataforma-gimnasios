# Revisión de seguridad — Etapa 9 (administración)

Fecha: 2026-11-05 · Rama: `feat/etapa-9-administracion` · Diseño: [Diseño 08](../diseno/08-administracion.md) · Complementa las revisiones de las etapas [6](revision-etapa-6.md), [7](revision-etapa-7.md), [8](revision-etapa-8.md) y [8B](revision-etapa-8b.md).

## 1. Controles implementados

| Área | Control | Dónde | Prueba automática |
|---|---|---|---|
| Documentación de la API | Swagger/OpenAPI **apagado por defecto**; solo el perfil `local` lo enciende. Sus rutas solo son públicas si está encendido; si no, responden 401 como cualquier ruta protegida | `application*.yaml`, `SecurityConfig`, `OpenApiConfig` | `OpenApiTests`, `OpenApiDisabledTests` |
| Configuración del gimnasio | Solo `gym.settings.manage` global; zona horaria validada (IANA); rangos validados en la API **y** en la base de datos (V15); cambios auditados con antes y después | `GymSettingsAdminService`, V15 | `GymSettingsAdminTests` |
| Una sola fuente de reglas | Las reglas de clases viven solo en la base de datos (se retiraron del archivo de configuración); un cambio aplica de inmediato y hacia adelante | `ClassRules`, `GymSettingsQueryService.rules` | `GymSettingsAdminTests` |
| Desactivar una sede | Impacto consultable antes; motivo obligatorio; cancelación en cascada en la misma transacción (todo o nada) y auditada con conteos; se conservan autorizaciones y roles | `BranchAdminService`, `BranchDependents`, `ClassBranchDependents` | `BranchDeactivationCascadeTests` |
| Anular una membresía | Las reservas futuras que ya no quedan cubiertas se cancelan con motivo en la misma transacción; las cubiertas por otra membresía no se tocan; auditado | `MembershipCancelledEvent`, `MembershipCancellationListener` | `MembershipCancellationCascadeTests` |
| Datos personales en recepción | "Por vencer": teléfono solo con `members.private.read`; tope de 200 filas y 60 días. Ficha del miembro: `members.private.read` en la sede y **cada consulta auditada** (Ley 1581). Nunca el documento de identidad | `ReceptionService` | `ReceptionTests` |
| Auditoría | Solo `audit.read` global; rango máximo de 92 días; páginas de máximo 100; filtrar por un alias inexistente no revela nada; consultar no genera entradas nuevas | `AuditQueryService` | `AuditLogQueryTests` |
| Indicadores | Permiso nuevo `reports.read` (administrador de sede: su sede; general: todo). Solo conteos y porcentajes, nunca datos de personas | `DashboardService`, contribuyentes por módulo | `DashboardTests` |
| Módulos sin ciclos | `gymmanagement` y `memberships` definen interfaces (`BranchDependents`, `MemberActivityProvider`, `DashboardContributor`) y eventos que implementa o escucha `classes`: ningún módulo base depende de clases | Varias | Todas las anteriores |

## 2. Lecciones de esta etapa

- **Los bloques de texto de Java eliminan los espacios al final de línea.** Concatenar `"""… WHERE """ + condición` produce `WHEREcondición`. Las condiciones que se concatenan llevan un espacio inicial explícito.
- **En Swagger, el bloque "Example Value" es una plantilla**, no una respuesta. La respuesta real está en "Server response". "Failed to fetch" significa que el backend no está corriendo.
- **Probar con datos de demostración deja rastro**: la auditoría muestra, por ejemplo, el motivo `"string"` enviado desde la plantilla de Swagger. Es lo esperado: la auditoría guarda exactamente lo que se envía.

## 3. Pendientes conocidos

| # | Pendiente | Cuándo |
|---|---|---|
| 1 | Las membresías compradas en línea (sin sede de venta ni sede principal) no aparecen en "por vencer" ni en los indicadores por sede (sí en los del gimnasio completo) | Etapa 11 (pagos) |
| 2 | Avisos automáticos de vencimiento, cancelaciones y cambios | Etapa 10 (notificaciones) |
| 3 | Exportar la auditoría o los indicadores a Excel/CSV | Cuando el gimnasio lo pida |
| 4 | La lista "por vencer" no se audita por consulta (sí la ficha individual); revisar con asesoría legal si debe registrarse | Antes de datos reales |
| 5 | Congelar membresías | Pendiente de la respuesta del gimnasio de referencia |
| 6 | Pendientes de etapas anteriores (HTTPS, CORS, 2FA para administradores, conservación de datos, etc.) | Ver revisiones de las etapas 6 a 8B |
