# Revisión de seguridad — Etapa 8 (comunidad: noticias, publicaciones, amistades y moderación)

Fecha: 2026-11-01 · Rama: `feat/etapa-8-comunidad` · Diseño: [Diseño 06](../diseno/06-comunidad.md) · Complementa las revisiones de las etapas [6](revision-etapa-6.md) y [7](revision-etapa-7.md).

## 1. Controles implementados

| Área | Control | Dónde | Prueba automática |
|---|---|---|---|
| Acceso a la comunidad | Solo miembros activos (vinculados y con membresía vigente), verificado en el backend en **cada** operación | `CommunityGuard` | `MemberDirectoryTests`, `PostTests`, `InteractionTests` |
| Participación | Publicar, comentar, dar "me gusta" e invitar exigen además **no estar restringido**; leer sigue permitido | `CommunityGuard.requireCanParticipate` | `ModerationTests` |
| Privacidad | En la comunidad solo se expone el **alias**: nunca nombres, correo, documento ni identificadores internos de personas | `ProfileService`, `PostService` (registro interno separado), listas por alias | `MemberDirectoryTests`, `PostTests` |
| Visibilidad | Publicaciones solo para el autor y sus amigos; lo que no se puede ver responde **404** (no se revela que existe) | `PostService.requireInteractable`, `SocialGraph` | `PostTests`, `InteractionTests` |
| Bloqueos | Bloquear corta amistad y solicitudes; para el bloqueado el perfil "no existe"; se ocultan sus comentarios en todas partes | `FriendshipService`, `SocialGraph`, `CommentService` | `FriendshipTests`, `InteractionTests` |
| Búsqueda | Solo por prefijo de alias (mín. 3), máx. 10 resultados, solo cuentas vinculadas, 30 por minuto; `starts_with` evita que `_` funcione como comodín | `MemberDirectoryService` | `MemberDirectoryTests` |
| Inyección de código | Todo es **texto plano**: se eliminan caracteres de control y la API nunca devuelve HTML para interpretar; SQL siempre parametrizado | `PlainText`, `JdbcTemplate` con `?` | `PlainTextTests` |
| Descarga masiva | Paginación por cursor con tope de 20; listas con límite | `FeedCursor` | `NewsTests` |
| Abuso / spam | Límites diarios en base de datos (día del gimnasio): 1 publicación y 20 comentarios (miembros), 100 comentarios y 20 noticias (personal), 10 reportes; 20 solicitudes de amistad por día | Servicios de `social` y `moderation` | `PostTests`, `InteractionTests`, `NewsTests`, `ModerationTests` |
| Cuenta de personal robada | Tope de 20 noticias por día por cuenta; las noticias se retiran (no se borran) y todo queda auditado | `NewsService` | `NewsTests` |
| Noticias oficiales | Firmadas por el gimnasio; un BRANCH_ADMIN solo etiqueta su sede y solo retira las suyas | `NewsService` | `NewsTests` |
| Noticias automáticas | Idempotentes: una clase nunca genera dos noticias (restricción única en la base de datos) | `NewsService.publishSystemNews`, V9 | `NewsTests`, `CommunitySchemaTests` |
| Moderación | Solo `moderation.manage` global (MODERATOR, GYM_ADMIN); ocultar/restaurar/descartar/restringir/levantar **auditados** | `ModerationService` | `ModerationTests` |
| Protección sin personal disponible | Con 3 reportes de personas distintas el contenido se oculta solo (auditado como acción del sistema); respuesta neutra a quien reporta | `ReportService` | `ModerationTests` |
| Integridad | Un "me gusta" por persona, un vínculo por pareja, comentario con un solo destino, reportes abiertos sin duplicar, etc. — garantizado también en la base de datos | Migraciones V9–V12 | `CommunitySchemaTests` |
| Nada se borra a escondidas | La app no tiene `DELETE` sobre noticias, publicaciones, comentarios, reportes ni restricciones (borrado lógico) | Migraciones V9–V12 | Verificación manual 8.2 |

## 2. Lecciones de esta etapa

- **No usar errores de la base de datos como camino normal.** Un reporte duplicado se detectaba dejando que PostgreSQL lo rechazara; eso aborta la transacción. Ahora se consulta antes; la restricción única queda solo como respaldo ante envíos simultáneos. Revisados los demás casos del backend: todos ya consultaban antes.
- **Pruebas en una sola transacción:** lo que se cambia con SQL directo no lo ve Hibernate si ya tenía la entidad en memoria. Por eso el módulo `social` usa SQL directo de forma consistente.

## 3. Pendientes conocidos

| # | Pendiente | Cuándo |
|---|---|---|
| 1 | El límite de 20 solicitudes de amistad por día usa el limitador en memoria (se reinicia con el servidor) y no tiene prueba de extremo a extremo propia | Revisar si se ve abuso; pasarlo a conteo en base de datos si hace falta |
| 2 | Plazo de conservación del texto de publicaciones y comentarios borrados (Ley 1581) | Antes de usar datos reales |
| 3 | Fotos (perfil, publicaciones, noticias): requieren almacenamiento gratuito verificado y revisión de contenido | Etapa posterior |
| 4 | Notificaciones de solicitudes, comentarios y noticias | Etapa 10 |
| 5 | Normas de la comunidad visibles para los miembros (texto que debe aprobar el gimnasio) | Antes de usuarios reales |
| 6 | Pendientes de etapas anteriores (HTTPS, CORS, 2FA para administradores, etc.) | Ver revisiones de las etapas 6 y 7 |
