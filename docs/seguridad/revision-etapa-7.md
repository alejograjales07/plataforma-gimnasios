# Revisión de seguridad — Etapa 7 (membresías y acceso)

Fecha: 2026-11-01 · Rama: `feat/etapa-7-membresias` · Complementa la [revisión de la Etapa 6](revision-etapa-6.md).

## 1. Controles implementados

| Área | Control | Dónde | Prueba automática |
|---|---|---|---|
| Roles de personal | Un `BRANCH_ADMIN` solo nombra recepción de **su** sede; solo `GYM_ADMIN` asigna roles superiores; nadie cambia sus propios roles | `StaffRoleService` | `StaffRoleTests` |
| Último administrador | Bloqueo de filas (`SELECT ... FOR UPDATE`) al revocar `GYM_ADMIN`: dos administradores que se revocan a la vez no dejan el gimnasio sin ninguno | `UserRoleRepository.lockActiveByRole` | `StaffRoleConcurrencyTests` |
| Autorización por sede | Vincular, vender, anular y consultar historial exigen el permiso **en la sede** donde se atiende | `AccessControl.requireInBranch` en cada servicio | `MemberLinkTests`, `MembershipSalesTests` |
| Privacidad del documento | Recepción **nunca** ve el número de documento: lo digita desde el documento físico y el servidor solo dice si coincide (comparación en tiempo constante). La búsqueda muestra nombres y los 3 últimos caracteres | `MemberIdentityService` | `MemberLinkTests` |
| Enumeración de clientes | Búsqueda solo por correo o alias **exactos**, por `POST` (el correo no queda en URL ni registros), **120 búsquedas por empleado por hora** y cada búsqueda auditada (`MEMBER_LOOKUP`) | `MemberLinkService` | `MemberLinkTests`, `RateLimitTests` |
| Vinculación | Siempre la decide una persona del gimnasio; nunca automática ni por coincidencia de cédula; nunca sobre la propia cuenta (también en la base de datos: `mv_not_self_reviewed`) | `MemberLinkService`, migración V7 | `MemberLinkTests`, `MembershipSchemaTests` |
| Conflicto de interés | Nadie se registra membresías a sí mismo | `MembershipSalesService` | `MembershipSalesTests` |
| Integridad de membresías | Fechas que se cruzan imposibles incluso con dos ventas simultáneas (restricción de exclusión `m_no_overlap`) | Migración V8 | `MembershipSchemaTests`, `MembershipSalesTests` |
| Nada se borra | La aplicación (`gym_app`) no tiene permiso `DELETE` sobre planes, vinculaciones ni membresías: se desactivan o anulan con motivo | Migraciones V6–V8 | Verificación manual 7.1 |
| Precio pagado | Cada membresía guarda copia de las condiciones del plan; cambiar el plan no altera lo vendido | `Membership`, `plan_snapshot` | `MembershipSalesTests` |
| Correcciones manuales | Cargar una membresía previa (fecha pasada o entradas usadas) y anular exigen `memberships.manual_adjust`; la auditoría lo marca | `MembershipSalesService` | `MembershipSalesTests` |
| Estado efectivo | Calculado en el servidor con la fecha **del gimnasio** (nunca el reloj del teléfono); no se guarda ni se edita | `MembershipStatusCalculator` | `MembershipStatusCalculatorTests` (incluye la medianoche) |
| Restricción de acceso | `requireActiveMember` / `requireActiveMemberAt(sede)` → 403 `MEMBERSHIP_REQUIRED`, para comunidad y clases | `MembershipStatusService` | `MembershipStatusTests` |
| Auditoría | Roles, planes (antes/después), búsquedas, vinculaciones, ventas y anulaciones, con sede. Nunca contraseñas, tokens ni números de documento | `AuditLogService` | Varias |
| Rutas mal formadas | Las direcciones rechazadas por el cortafuegos de Spring (`//`, `..`, `;`) responden 400 en Problem Details en vez de un 401 confuso | `SecurityConfig.requestRejectedHandler` | `SecurityConfigTests` |
| Catálogo público | `GET /api/v1/plans` solo expone información comercial (la que el gimnasio publica en redes) | `PlanCatalogService` | `PlanTests` |

## 2. Pendientes conocidos

| # | Pendiente | Cuándo |
|---|---|---|
| 1 | Ingresos (check-in) e invitados, con descuento de entradas en una sola transacción (opción A aprobada: aplazado) | Cuando el gimnasio confirme cómo controla la entrada (pregunta 8) |
| 2 | Congelamiento de membresías (estado `SUSPENDED`) | Cuando el gimnasio responda la pregunta 6 |
| 3 | Corrección de fechas de una membresía ya registrada (hoy: anular y volver a registrar) | Si el gimnasio lo necesita |
| 4 | Vinculación por QR de la app en recepción | Con la app móvil (Etapa 12) |
| 5 | El límite de búsquedas es en memoria (mismas limitaciones que el de la Etapa 6) | Solo si hay más de una instancia |
| 6 | Consulta de la auditoría desde el panel (`audit.read`) | Etapa 9 (administración) |
| 7 | Pendientes de la Etapa 6 (HTTPS, proxy confiable, CORS, 2FA para administradores, etc.) | Ver revisión de la Etapa 6 |
