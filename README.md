# Plataforma digital para gimnasios

Plataforma integral que combina gestión de membresías, reservas de clases,
clases personalizadas, noticias institucionales y una red social privada para
miembros de gimnasios. Cada gimnasio recibe su **propia instalación**: app con
su nombre y marca en las tiendas, backend y base de datos independientes. Todas
las instalaciones se generan desde **el mismo código** con una configuración de
marca por cliente (ver [ADR 0002](docs/decisiones/0002-instalacion-por-gimnasio.md)).

**Gimnasio de referencia:** un gimnasio real de Armenia (Quindío) sirve como
referencia de negocio y posible primer cliente; el producto es genérico y se puede
ofrecer a cualquier gimnasio. Solo datos ficticios hasta contar con autorización
formal y controles de protección de datos.

## Estado actual

| Etapa | Descripción | Estado |
|---|---|---|
| 0 | Diagnóstico e instalación del entorno | Completada |
| 1 | Organización del proyecto y repositorio | Completada |
| 2 | Arquitectura y diseño técnico | Completada |
| 3 | Base de datos local y migraciones | Completada |
| 4 | Backend mínimo | Completada |
| 5 | Modelo de dominio y persistencia (sedes) | Completada |
| 6 | Autenticación y autorización | Completada |
| 7 | Membresías y acceso | Completada |
| 8 | Noticias y red social | Completada |
| 8B | Clases y clases personalizadas | Completada |
| 9 | Administración | Completada |
| 10 | Notificaciones y recordatorios | Completada |
| 11 | Pagos: en recepción y en línea (pasarela simulada y adaptador de PayU) | Completada (prueba real con PayU pendiente) |

El plan completo de etapas está en las instrucciones del proyecto.

## Modelo de producto

- **Una instalación por gimnasio** (single-tenant): datos físicamente separados.
- Un gimnasio puede tener **varias sedes** dentro de su instalación.
- **Regla de oro:** un solo código para todos los clientes. Nada específico de
  un gimnasio (nombre, logo, colores, identificadores de app) se escribe en el
  código; todo va en configuración. El gimnasio de referencia será la primera configuración.

## Arquitectura

- **Monolito modular** con una **API REST** centralizada.
- Todas las interfaces (app móvil, web de usuarios y panel administrativo)
  consumen la misma API. Ningún cliente se conecta directamente a la base de datos.
- Módulos del backend: `identity`, `memberships`, `gym-management`, `social`,
  `classes`, `payments`, `notifications`, `moderation`.

## Estructura del repositorio

```
GYM/
├── backend/          API Spring Boot (Java 25, Spring Boot 4.1.2)
├── apps/
│   ├── mobile/       App Expo / React Native (pendiente, Etapa 12)
│   └── web/          Next.js: web de usuarios + panel /admin (pendiente, Etapa 13)
└── docs/
    ├── clientes/     Gimnasio de referencia (investigación de negocio)
    ├── decisiones/   Registro de decisiones técnicas (ADR)
    ├── diseno/       Diseños técnicos por módulo
    ├── requisitos/   Requisitos funcionales detallados
    └── seguridad/    Revisiones de seguridad por etapa
```

## Tecnologías y versiones del entorno de desarrollo

| Herramienta | Versión |
|---|---|
| Java (Eclipse Temurin, LTS) | 25 |
| Spring Boot | 4.1.x |
| Maven | Maven Wrapper incluido en el backend (no requiere instalación) |
| PostgreSQL | 18 (instalación local en Windows) |
| Node.js (LTS) / npm | 24 / 11 |
| React Native + Expo + TypeScript | Versión estable vigente al crear la app |
| React + Next.js + TypeScript | Versión estable vigente al crear la web |
| Git | 2.55 o superior |
| Docker Desktop | Para pruebas de integración y herramientas auxiliares |

Sistema de desarrollo de referencia: Windows 11, PowerShell, Visual Studio Code.

## Requisitos previos para desarrollar

1. Java 25 (Temurin) con `JAVA_HOME` configurado.
2. PostgreSQL 18 con su servicio en ejecución y `psql` en el PATH.
3. Node.js 24 LTS.
4. En PowerShell, directiva de ejecución `RemoteSigned` para el usuario actual
   (necesaria para `npm` y `npx`).

## Cómo ejecutar

### Backend (perfil `local`)

Requisitos: PostgreSQL 18 en ejecución y la base creada con
`infra/local/postgres/01-crear-roles-y-base.sql` (ver comentarios del script).

1. Crear el archivo de variables (una sola vez) y completar las contraseñas:
   ```powershell
   cd backend
   Copy-Item .env.example .env
   code .env
   ```
2. Arrancar:
   ```powershell
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
   ```
3. Comprobar: `Invoke-RestMethod http://localhost:8081/actuator/health` → `status: UP`.

El puerto por defecto del perfil local es **8081** (el 8080 está ocupado en el
equipo de desarrollo). Se cambia con `SERVER_PORT` en el `.env`.

> Sin `"-Dspring-boot.run.profiles=local"` el backend no lee el `.env` y falla con
> *Failed to configure a DataSource*. El `.env` debe incluir `JWT_SECRET`
> (la línea para generarlo está en `.env.example`).

### Correos en desarrollo (Mailpit)

Los correos (verificación, recuperación y avisos) no salen a Internet: los recibe
Mailpit, un servidor de correo local (requiere Docker Desktop):

```powershell
cd infra/local
docker compose up -d
```

Bandeja de entrada: <http://localhost:8025>. Si Mailpit está apagado, el backend
sigue funcionando: los avisos quedan pendientes y se reintentan (1, 5, 15, 60 y
240 minutos); los correos de cuenta se pueden pedir de nuevo.

### Primer administrador del gimnasio

El rol `GYM_ADMIN` no se puede obtener desde la API. En la instalación, con una
cuenta ya registrada y con el correo verificado, se ejecuta una sola vez:

```powershell
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.arguments=--gym.bootstrap.grant-gym-admin=correo-de-la-cuenta@ejemplo.com"
```

Solo funciona si todavía no existe ningún `GYM_ADMIN`; queda en la auditoría.

### Endpoints disponibles

| Método y ruta | Descripción | Acceso |
|---|---|---|
| `GET /actuator/health` | Estado del backend y de la base de datos | Público |
| `GET /api/v1/branches` | Sedes activas, ordenadas por nombre | Público |
| `GET /api/v1/branches/{slug}` | Una sede activa; `404` si no existe | Público |
| `GET /api/v1/plans` | Catálogo de planes activos (precio, duración, sedes, clases incluidas) | Público |
| `POST /api/v1/auth/register` | Registro; siempre `202` (respuesta neutra) | Público |
| `POST /api/v1/auth/verify-email` | Verifica el correo con el código recibido | Público |
| `POST /api/v1/auth/resend-verification` | Reenvía el correo de verificación; siempre `202` | Público |
| `POST /api/v1/auth/login` | Inicio de sesión: token de acceso (15 min) y de renovación (30 días) | Público |
| `POST /api/v1/auth/refresh` | Renueva la sesión (rota el token de renovación) | Público |
| `POST /api/v1/auth/password/forgot` | Solicita recuperar la contraseña; siempre `202` | Público |
| `POST /api/v1/auth/password/reset` | Nueva contraseña con el código recibido; cierra todas las sesiones | Público |
| `POST /api/v1/auth/logout` | Cierra la sesión actual | Con sesión |
| `GET /api/v1/me` | Mi cuenta, roles y permisos | Con sesión |
| `POST /api/v1/me/password` | Cambiar mi contraseña; cierra las demás sesiones | Con sesión |
| `GET /api/v1/me/membership` | Mi membresía: estado (`ACTIVE`, `SCHEDULED`, `EXPIRED`, `NONE`, `PENDING_VERIFICATION`), vencimiento, días restantes, sedes y la siguiente ya pagada | Con sesión |
| `GET /api/v1/me/verification` | Estado de vinculación de mi cuenta (`PENDING`, `VERIFIED`, `REJECTED`) | Con sesión |
| `PATCH /api/v1/me/profile` | Cambiar mi biografía (texto plano, hasta 300 caracteres) | Con sesión |
| `GET /api/v1/members?aliasPrefix=` | Buscar miembros por las primeras letras del alias (mín. 3; máx. 10 resultados; solo alias) | Miembro activo |
| `GET /api/v1/members/{alias}` | Perfil de un miembro: alias, biografía y relación conmigo | Miembro activo |
| `POST /api/v1/friend-requests` | Enviar solicitud de amistad (`alias`); si la otra persona ya me invitó, quedamos amigos | Miembro activo |
| `GET /api/v1/friend-requests/received` · `/sent` | Solicitudes recibidas y enviadas | Miembro activo |
| `POST /api/v1/friend-requests/{alias}/accept` · `/reject` | Aceptar o rechazar una solicitud recibida | Miembro activo |
| `DELETE /api/v1/friend-requests/{alias}` | Cancelar una solicitud que envié | Miembro activo |
| `GET /api/v1/me/friends` · `DELETE /api/v1/me/friends/{alias}` | Mis amigos; eliminar una amistad | Miembro activo |
| `GET /api/v1/me/blocks` · `PUT` / `DELETE /api/v1/me/blocks/{alias}` | Mis bloqueos; bloquear y desbloquear | Miembro activo |
| `GET /api/v1/feed[?cursor=]` | Muro: mis publicaciones y las de mis amigos, 20 por página | Miembro activo |
| `POST /api/v1/posts` | Publicar (texto, hasta 1000 caracteres); **1 por día** | Miembro activo |
| `GET` · `PUT` · `DELETE /api/v1/posts/{id}` | Ver (autor y amigos), editar y borrar (solo el autor) | Miembro activo |
| `GET /api/v1/members/{alias}/posts[?cursor=]` | Publicaciones de un perfil (solo si somos amigos) | Miembro activo |
| `GET` · `POST /api/v1/posts/{id}/comments` | Comentarios de una publicación (autor y amigos) | Miembro activo |
| `GET` · `POST /api/v1/news/{id}/comments` | Comentarios de una noticia | Miembro activo o personal con `news.publish` |
| `DELETE /api/v1/comments/{id}` | Borrar (autor del comentario o de la publicación) | Miembro activo |
| `PUT` · `DELETE /api/v1/posts/{id}/like` · `/api/v1/news/{id}/like` | Dar o quitar "me gusta" (mancuerna) | Igual que comentar |
| `POST /api/v1/reports` | Reportar publicación, comentario o usuario (10 por día; con 3 reportes de personas distintas el contenido se oculta solo) | Miembro activo |
| `GET /api/v1/admin/moderation/reports[?status=]` | Reportes con el contenido reportado | Permiso `moderation.manage` |
| `POST /api/v1/admin/moderation/{posts\|comments}/{id}/hide` · `/restore` | Ocultar o restaurar contenido (cierra sus reportes) | Permiso `moderation.manage` |
| `POST /api/v1/admin/moderation/reports/{id}/dismiss` | Descartar un reporte | Permiso `moderation.manage` |
| `POST /api/v1/admin/moderation/users/{alias}/restrict` · `/lift-restriction` · `GET /api/v1/admin/moderation/restrictions` | Restringir por días (puede leer, no participar), levantar y ver restricciones | Permiso `moderation.manage` |
| `GET /api/v1/news[?cursor=]` | Inicio: noticias del gimnasio (todas las sedes), 20 por página, con "me gusta" y comentarios | Miembro activo o personal con `news.publish` |
| `GET /api/v1/admin/news` | Noticias para el panel, también las retiradas | Permiso `news.publish` |
| `POST /api/v1/admin/news` | Publicar noticia (`title`, `body`, `branchId` opcional como etiqueta); 20 por día por cuenta | Permiso `news.publish` (BRANCH_ADMIN solo etiqueta su sede) |
| `POST /api/v1/admin/news/{id}/withdraw` | Retirar con motivo | GYM_ADMIN: cualquiera; BRANCH_ADMIN: las suyas |
| `GET /api/v1/classes?branchId=[&from=]` | Clases de una sede durante 7 días: cupos libres, instructor, canceladas con motivo, si ya reservé | Miembro activo o personal de clases |
| `POST /api/v1/classes/sessions/{id}/reservations` | Reservar cupo (plan con clases grupales y acceso a la sede; máx. 3 futuras; 7 días antes) | Miembro activo |
| `GET /api/v1/me/class-reservations` · `POST …/{id}/cancel` | Mis reservas (también las que canceló el gimnasio); cancelar hasta 2 horas antes | Con sesión |
| `GET /api/v1/staff/class-sessions/{id}/attendees` | Inscritos (alias y nombre) | Instructor de la sesión, recepción o administración de la sede |
| `POST /api/v1/staff/class-reservations/{id}/attendance` | Marcar `ATTENDED` / `NO_SHOW` | Igual que la lista de inscritos |
| `GET` · `POST /api/v1/admin/class-types` · `PUT …/{id}` · `…/{id}/deactivate` · `/activate` | Actividades (crear: cualquier `classes.manage`; cambiar o desactivar: global) | Permiso `classes.manage` |
| `GET /api/v1/admin/class-schedules?branchId=` · `POST /api/v1/admin/class-schedules` | Horarios semanales; al crear se generan las sesiones de 2 semanas y la noticia "Nueva clase" | Permiso `classes.manage` en la sede |
| `POST /api/v1/admin/class-schedules/{id}/cancel` | Cancelar horario: sesiones futuras, reservas y noticia (con motivo) | Permiso `classes.manage` en la sede |
| `POST /api/v1/admin/class-sessions/{id}/cancel` · `PUT …/{id}/instructor` | Cancelar una sesión (con motivo) o cambiar su instructor | Permiso `classes.manage` en la sede |
| `GET /api/v1/instructors?branchId=` | Instructores aprobados de la sede (alias, tipo, especialidades, promedio desde 3 calificaciones) | Miembro activo o personal de clases |
| `GET /api/v1/instructors/{alias}/slots[?branchId=]` | Franjas libres de un instructor, con tarifa y aviso de pago directo | Miembro activo o personal de clases |
| `POST /api/v1/me/instructor-applications` · `GET /api/v1/me/instructor` · `PATCH /api/v1/me/instructor-profile` | Solicitar ser instructor externo por sedes; mi estado y perfil | Con sesión |
| `POST /api/v1/admin/instructors` | Alta directa de un instructor interno (aprobado en la sede) | Permiso `instructors.authorize` en la sede |
| `GET /api/v1/admin/instructor-authorizations?branchId=[&status=]` · `POST …/{id}/approve` · `/reject` · `/revoke` | Solicitudes y decisiones (rechazar y revocar con motivo) | Permiso `instructors.authorize` en la sede; nunca sobre sí mismo |
| `GET` · `POST /api/v1/me/instructor-slots` · `POST …/{id}/cancel` | Mi agenda de franjas; publicar (15 min a 4 h, hasta 60 días) y cancelar franjas libres | Instructor aprobado en la sede |
| `POST /api/v1/instructor-slots/{slotId}/bookings` | Solicitar una clase personalizada (acceso a la sede; máx. 3 pendientes) | Miembro activo |
| `GET /api/v1/me/personal-bookings` · `POST …/{id}/cancel` · `POST …/{id}/rating` | Mis clases personalizadas; cancelar; calificar de 1 a 5 mancuernas (una vez, sin cambios) | Con sesión |
| `GET /api/v1/me/instructor-bookings` · `POST …/{id}/confirm` · `/cancel` · `/outcome` | Agenda del instructor: confirmar, rechazar o cancelar (con motivo) y marcar `COMPLETED` / `NO_SHOW` | Instructor de la reserva |
| `GET /api/v1/me/sessions` | Mis sesiones abiertas (dispositivos) | Con sesión |
| `DELETE /api/v1/me/sessions/{id}` | Cerrar una de mis sesiones | Con sesión |
| `DELETE /api/v1/me/sessions` | Cerrar todas mis sesiones excepto la actual | Con sesión |
| `GET /api/v1/admin/branches` | Todas las sedes, incluidas las inactivas | Permiso `branches.manage` |
| `POST /api/v1/admin/branches` | Crear una sede | Permiso `branches.manage` |
| `GET /api/v1/admin/branches/{id}/deactivation-impact` | Cuántas clases, reservas y franjas futuras se cancelarían al desactivar (no cambia nada) | Permiso `branches.manage` |
| `POST /api/v1/admin/branches/{id}/deactivate` | Desactivar una sede con motivo (`reason`); cancela en cascada lo futuro de la sede | Permiso `branches.manage` |
| `POST /api/v1/admin/branches/{id}/activate` | Reactivar una sede (lo cancelado no vuelve) | Permiso `branches.manage` |
| `GET` · `PUT /api/v1/admin/gym-settings` | Configuración del gimnasio: datos, zona horaria, días de gracia, reglas de clases y recepción, avisos de vencimiento, recordatorio de clase y conservación de avisos | Permiso `gym.settings.manage` (global) |
| `GET /api/v1/admin/audit-logs` | Auditoría con filtros (`from`, `to`, `action`, `entityType`, `branchId`, `actor`) y páginas de hasta 100; máximo 92 días | Permiso `audit.read` (global) |
| `GET /api/v1/admin/dashboard[?branchId=]` | Indicadores de 30 días: miembros activos, por vencer, ventas, ocupación y asistencia a clases, clases personalizadas, instructores | Permiso `reports.read` (sin sede: solo global) |
| `GET /api/v1/staff/memberships/expiring?branchId=[&days=]` | Miembros por vencer sin renovación pagada (teléfono solo con permiso de datos privados) | Permiso `memberships.register` en la sede |
| `GET /api/v1/staff/members/{userId}/summary?branchId=` | Ficha del miembro: contacto, vinculación, membresía, próximas clases y asistencia (auditada) | Permiso `members.private.read` en la sede |
| `GET /api/v1/admin/staff-roles[?branchId=]` | Personal vigente (todo el gimnasio o una sede) | Permiso `staff.roles.assign` |
| `POST /api/v1/admin/staff-roles` | Asignar un rol de personal (`email`, `role`, `branchId`) | `GYM_ADMIN`: todos; `BRANCH_ADMIN`: solo recepción de su sede |
| `POST /api/v1/admin/staff-roles/{id}/revoke` | Revocar un rol (queda como historial) | Igual que asignar; nunca el último `GYM_ADMIN` |
| `GET /api/v1/admin/plans` | Todos los planes, también inactivos | Permiso `plans.manage` |
| `POST /api/v1/admin/plans` | Crear un plan (código y tipo no cambian después) | Permiso `plans.manage` |
| `PUT /api/v1/admin/plans/{id}` | Cambiar condiciones y precio (no afecta membresías ya vendidas) | Permiso `plans.manage` |
| `POST /api/v1/admin/plans/{id}/deactivate` · `/activate` | Ocultar o mostrar un plan en el catálogo | Permiso `plans.manage` |
| `POST /api/v1/staff/members/lookup` | Recepción busca una cuenta por correo o alias **exactos** (`branchId`, `query`); incluye su estado de membresía | Permiso `members.link` en la sede |
| `POST /api/v1/staff/members/{userId}/verification` | Vincular (con el documento físico) o rechazar (con motivo) | Permiso `members.link` en la sede |
| `POST /api/v1/staff/memberships` | Registrar una membresía pagada (empieza hoy o al día siguiente del vencimiento vigente) | Permiso `memberships.register` en la sede |
| `POST /api/v1/staff/memberships/{id}/cancel` | Anular una membresía con motivo (no se borra) | Permiso `memberships.manual_adjust` en la sede de venta |
| `GET /api/v1/staff/members/{userId}/memberships?branchId=` | Historial de membresías de un cliente | Permiso `memberships.register` en la sede |
| `GET /api/v1/me/notifications[?cursor=&unreadOnly=]` | Mi bandeja de avisos, de 20 en 20, la más reciente primero | Con sesión |
| `GET /api/v1/me/notifications/unread-count` | Número de avisos sin leer | Con sesión |
| `POST /api/v1/me/notifications/{id}/read` · `/read-all` | Marcar un aviso o todos como leídos | Con sesión (solo los míos) |
| `GET` · `PUT /api/v1/me/notification-preferences` | Ver y cambiar el correo por grupo de avisos (queda registrado) | Con sesión |
| `PUT /api/v1/admin/plans/{id}/online-sale` | Poner o quitar un plan de la venta en línea | Permiso `plans.manage` |
| `GET /api/v1/staff/payments/daily?branchId=[&date=]` | Caja del día: totales por medio de pago y por empleado | Permiso `memberships.register` en la sede |
| `GET /api/v1/staff/payments/online-orders?branchId=[&status=]` | Compras en línea de la sede (para atender reclamos) | Permiso `memberships.register` en la sede |
| `POST /api/v1/me/payment-orders` | Iniciar una compra en línea (el precio lo pone el servidor); devuelve el enlace de pago | Con sesión, cuenta vinculada |
| `GET /api/v1/me/payment-orders[/{id}]` | Mis compras en línea | Con sesión (solo las mías) |
| `POST /api/v1/me/payment-orders/{id}/cancel` · `/refresh` | Cancelar un pago pendiente · preguntar a la pasarela cómo va | Con sesión (solo las mías) |
| `GET /pay/{id}?t=` · `GET /pay/{id}/return` | Página de pago y página de regreso desde la pasarela (HTML) | Público, protegido por el código del enlace |
| `POST /api/v1/payments/webhooks/{pasarela}` | Confirmaciones de las pasarelas, validadas por firma | Público, con límite por IP |

"Con sesión" significa enviar el encabezado `Authorization: Bearer <token de acceso>`.

Todos los errores siguen el formato **Problem Details (RFC 9457)** con un campo
`code` estable (ver Diseño 05). Los endpoints públicos de autenticación tienen
límite de solicitudes por IP (`429` con `Retry-After`); ver la
[revisión de seguridad de la Etapa 6](docs/seguridad/revision-etapa-6.md).

### Pagos en línea en desarrollo

Por defecto se usa la **pasarela simulada** (`PAYMENTS_GATEWAY=SIMULATED`): su
página de pago tiene los botones "Aprobar" y "Rechazar", no cobra dinero y no
necesita internet. Solo funciona en el perfil `local` y en las pruebas.

Para probar **PayU en modo de pruebas**, copiar en `backend/.env` las líneas de
PayU de `backend/.env.example` (credenciales públicas del sandbox de PayU) y
poner `PAYMENTS_GATEWAY=PAYU`. Al 2026-12-15 el sandbox público de PayU rechaza
incluso el ejemplo oficial de su manual ("Invalid Sign"); ver el
[Diseño 10](docs/diseno/10-pagos.md).

Un plan solo se vende en línea si el administrador lo activa
(`PUT /api/v1/admin/plans/{id}/online-sale`).

### Documentación interactiva de la API (Swagger)

Solo en el perfil `local`: con el backend corriendo, abrir
http://localhost:8081/swagger-ui.html. Para endpoints con sesión, iniciar sesión con
`POST /api/v1/auth/login` y pegar el `accessToken` en **Authorize**. La respuesta real
aparece en *Server response*; el bloque *Example Value* es solo una plantilla.

### Pruebas del backend

Requieren **Docker Desktop abierto** (Testcontainers crea un PostgreSQL 18 temporal):

```powershell
cd backend
.\mvnw.cmd clean test
```

Las apps móvil y web se documentarán cuando existan.

## Seguridad y datos

- Los secretos se gestionan con variables de entorno. **Nunca** se suben
  archivos `.env` al repositorio; solo plantillas `.env.example` sin valores reales.
- Durante el desarrollo se usan exclusivamente **datos ficticios**.
- La cédula y los datos personales nunca se exponen en perfiles públicos ni en
  respuestas innecesarias de la API.

## Presupuesto

Etapa de desarrollo con costo **$0 COP**: todo funciona localmente. Cualquier
servicio externo se evaluará antes de usarlo (plan gratuito permanente, límites,
exigencia de tarjeta, uso comercial).

## Documentación

- [ADR 0001 – Stack tecnológico y entorno](docs/decisiones/0001-stack-y-entorno.md)
- [ADR 0002 – Una instalación por gimnasio](docs/decisiones/0002-instalacion-por-gimnasio.md)
- [ADR 0003 – Estrategia: complemento del sistema existente](docs/decisiones/0003-estrategia-complemento.md)
- [Diseño 01 – Identidad, usuarios y sedes](docs/diseno/01-identidad-y-sedes.md)
- [Diseño 02 – Roles y permisos](docs/diseno/02-roles-y-permisos.md)
- [Diseño 03 – Planes, membresías, ingresos y vinculación](docs/diseno/03-membresias.md)
- [Diseño 04 – Autenticación y sesiones](docs/diseno/04-autenticacion.md)
- [Diseño 05 – Estructura del backend y convenciones de la API](docs/diseno/05-backend-y-api.md)
- [Diseño 06 – Comunidad: noticias, publicaciones, amistades y moderación](docs/diseno/06-comunidad.md)
- [Diseño 07 – Clases grupales y clases personalizadas](docs/diseno/07-clases.md)
- [Diseño 08 – Administración del gimnasio](docs/diseno/08-administracion.md)
- [Diseño 09 – Notificaciones y recordatorios](docs/diseno/09-notificaciones.md)
- [Diseño 10 – Pagos en recepción y en línea](docs/diseno/10-pagos.md)
- [Gimnasio de referencia](docs/clientes/gimnasio-de-referencia.md)
- [Requisitos – Clases y clases personalizadas](docs/requisitos/clases-y-clases-personalizadas.md)
- [Requisitos – Notificaciones y recordatorios](docs/requisitos/notificaciones-y-recordatorios.md)
- [Seguridad – Revisión de la Etapa 6](docs/seguridad/revision-etapa-6.md)
- [Seguridad – Revisión de la Etapa 7](docs/seguridad/revision-etapa-7.md)
- [Seguridad – Revisión de la Etapa 8](docs/seguridad/revision-etapa-8.md)
- [Seguridad – Revisión de la Etapa 8B](docs/seguridad/revision-etapa-8b.md)
- [Seguridad – Revisión de la Etapa 9](docs/seguridad/revision-etapa-9.md)
- [Seguridad – Revisión de la Etapa 10](docs/seguridad/revision-etapa-10.md)
- [Seguridad – Revisión de la Etapa 11](docs/seguridad/revision-etapa-11.md)
