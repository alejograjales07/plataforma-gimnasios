# Diseño 06 – Comunidad: noticias, publicaciones, amistades y moderación

- **Fecha:** 2026-11-01
- **Estado:** Aprobado (2026-11-01)
- **Módulo:** `social` (y `moderation` para reportes)
- **Decisiones relacionadas:** ADR 0002, ADR 0003, Diseño 01 (perfiles), Diseño 02 (permisos), Diseño 03 (miembro activo), Diseño 05

## 1. Decisiones aprobadas (2026-11-01)

| Tema | Decisión |
|---|---|
| Visibilidad de publicaciones de miembros | **Solo amigos** (y el autor) |
| Noticias del gimnasio | **Siempre generales**: firmadas con el nombre del gimnasio y visibles para **todos los miembros de cualquier sede**. Pueden llevar una sede como etiqueta informativa (por ejemplo, la sede de una clase nueva) |
| Amistades | Entre miembros de **cualquier sede** |
| Reacciones | **Una sola: "me gusta"**, que las apps muestran con un ícono de **mancuerna** |
| Comentarios y reacciones en noticias | Permitidos |
| Ocultamiento automático | Con 3 reportes de personas distintas |
| Publicaciones de quien se vence | Siguen visibles para sus amigos |
| Fotos | **Solo texto** en esta etapa. Fotos (perfil, publicaciones, noticias) en una etapa posterior, tras verificar almacenamiento realmente gratuito |
| Límites | Ver sección 7 |
| Clases | Se agrega una etapa de **clases y clases personalizadas** después de esta; la noticia automática de "clase nueva" se apoya en lo que se construye aquí |

## 2. Quién usa la comunidad

| Persona | Qué puede hacer |
|---|---|
| **Miembro vinculado** (cuenta verificada en recepción), **tenga o no la membresía vigente** | Leer noticias de sus sedes, publicar en su muro, comentar, reaccionar, amistades, reportar |
| **Cuenta sin vincular** | Nada en la comunidad (`MEMBER_NOT_LINKED`) |

> **Cambio del 2026-12-14 ([Diseño 10](10-pagos.md), sección 9):** antes se
> exigía membresía vigente. Ahora la comunidad es un incentivo para pagar, no
> una obligación. El gimnasio puede volver a exigirla con el interruptor
> `communityRequiresActiveMembership` de su configuración (apagado por defecto);
> entonces un miembro vencido recibe `MEMBERSHIP_REQUIRED` y sus publicaciones
> anteriores siguen visibles para sus amigos.
| **Personal con `news.publish`** (BRANCH_ADMIN, GYM_ADMIN) | Publicar y retirar noticias oficiales (siempre generales) |
| **Personal con `moderation.manage`** (MODERATOR, GYM_ADMIN) | Revisar reportes, ocultar o restaurar contenido, restringir usuarios |

Si una persona del personal también entrena en el gimnasio, en su muro personal
tiene los mismos límites que cualquier miembro; lo "oficial" va por noticias.

**Privacidad:** en la comunidad solo se muestra el **alias** (y más adelante la
foto). Nunca nombres, correo, teléfono ni documento.

## 3. Noticias oficiales – `news_posts`

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK |
| `branch_id` | `uuid` | FK → `branches`. Opcional. **Solo etiqueta informativa** ("Sede Centro"); no limita quién la ve |
| `title` | `varchar(120)` | Obligatorio |
| `body` | `varchar(2000)` | Obligatorio |
| `source` | `varchar(20)` | `MANUAL` (personal) / `CLASS_OPENED` (automática, etapa de clases) |
| `source_ref` | `uuid` | Para noticias automáticas: id de lo que la originó. Único junto con `source` → nunca se duplica |
| `published_by` | `uuid` | FK → `users`. Empleado que publicó; nulo si la generó el sistema |
| `status` | `varchar(15)` | `PUBLISHED` / `WITHDRAWN` |
| `withdrawn_at`, `withdrawn_by`, `withdrawal_reason` | | Obligatorios al retirar |
| `created_at`, `updated_at` | `timestamptz` | |

Reglas:
- Se firman con el **nombre del gimnasio** (configuración de la instalación);
  internamente queda el empleado que publicó (Diseño 02, regla 8, ajustada).
- **Todos los miembros activos ven todas las noticias**, sin importar su sede o plan.
- Publica quien tenga `news.publish` (GYM_ADMIN, o BRANCH_ADMIN de alguna sede).
  Si se etiqueta una sede, un BRANCH_ADMIN solo puede etiquetar la suya.
- No se borran: se **retiran** con motivo (auditado). Si se cancela una clase, su noticia automática se retira sola.
- Los miembros pueden **comentar y reaccionar** a las noticias.
- Servicio público para otros módulos: `publishSystemNews(source, sourceRef, branchId, title, body)` (idempotente) y `withdrawSystemNews(source, sourceRef, reason)`. El módulo de clases los usará mediante un evento, sin depender de las tablas de `social`.

## 4. Publicaciones de miembros – `posts`

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK |
| `author_id` | `uuid` | FK → `users` |
| `body` | `varchar(1000)` | Obligatorio. Solo texto |
| `status` | `varchar(25)` | `VISIBLE` / `HIDDEN_BY_MODERATION` / `DELETED_BY_AUTHOR` |
| `edited_at` | `timestamptz` | Si el autor la editó (se muestra "editada") |
| `hidden_at`, `hidden_by`, `hidden_reason` | | Moderación |
| `deleted_at` | `timestamptz` | Borrado por el autor |
| `created_at`, `updated_at` | `timestamptz` | |

Reglas:
- La ven el autor y sus **amigos**, salvo que exista un bloqueo entre ellos.
- Muro (`feed`): publicaciones visibles de mis amigos y mías, de la más reciente a
  la más antigua, por páginas (cursor).
- El autor puede **editar** el texto (queda marcada "editada") y **borrar**.
- Borrar es lógico: deja de mostrarse, pero el texto se conserva para atender
  reportes. **Pendiente legal:** plazo de conservación (Ley 1581) antes de usar datos reales.
- El límite diario cuenta también las borradas (borrar y volver a publicar no da otro cupo).

## 5. Comentarios y reacciones

`comments`: `id`, `post_id` **o** `news_id` (exactamente uno, `CHECK`), `author_id`,
`body varchar(500)`, `status` (`VISIBLE` / `HIDDEN_BY_MODERATION` / `DELETED_BY_AUTHOR`),
`hidden_*`, `deleted_at`, `created_at`.

- En una publicación comentan el autor y sus amigos. En una noticia, cualquier miembro que pueda verla.
- El autor del comentario puede borrarlo; el autor de la publicación también puede borrar comentarios en su publicación.

`reactions`: (`user_id`, `post_id` o `news_id`) único → **un "me gusta" por persona** y
contenido, que se puede quitar. Un solo tipo; las apps lo muestran con un ícono de
mancuerna. Se publica el número de "me gusta" y si yo ya di el mío (no la lista de quiénes).

## 6. Amistades y bloqueos

`friendships`: `id`, `requester_id`, `addressee_id`, `status` (`PENDING` / `ACCEPTED`),
`created_at`, `responded_at`. Un solo vínculo por pareja (índice único sobre el par ordenado).

- Enviar, aceptar, rechazar, cancelar (quien la envió) y eliminar amistad.
- Se pueden hacer amigos miembros de **sedes distintas**.
- Rechazar, cancelar o eliminar borra el vínculo (no es información que haga falta conservar).
- La lista de amigos solo la ve el propio usuario.

`user_blocks`: (`blocker_id`, `blocked_id`) PK, `created_at`.

- Bloquear elimina la amistad y las solicitudes pendientes entre ambos.
- El bloqueado no puede enviar solicitudes, ver el perfil ni el contenido de quien lo bloqueó, ni comentar o reaccionar en él. Para el bloqueado, ese perfil "no existe" (404).
- Quien bloquea deja de ver el contenido del bloqueado.

## 7. Límites diarios (por día calendario del gimnasio; configurables)

| Quién | Acción | Límite |
|---|---|---|
| Miembro | Publicaciones | **1** |
| Miembro | Comentarios | **20** |
| Personal (cualquier rol distinto de `MEMBER`) | Comentarios | 100 |
| Personal con `news.publish` | Noticias oficiales | 20 por cuenta |
| Todos | Solicitudes de amistad | 20 |
| Todos | Reportes | 10 |
| Todos | Búsqueda de miembros | 30 por minuto |

Motivo de que el personal también tenga tope: si roban una cuenta de
administrador, el daño (spam a todos los miembros) queda acotado.
Superar un límite → `429 DAILY_LIMIT_REACHED` con un mensaje claro.

## 8. Perfiles y búsqueda

- `GET` de un perfil por alias: alias, biografía, fecha de ingreso a la comunidad y
  la relación conmigo (amigos, solicitud enviada/recibida, ninguna). Con bloqueo → 404.
- El propio usuario edita su biografía (≤ 300). El alias no cambia por ahora.
- Búsqueda por **prefijo de alias** (mínimo 3 caracteres, máximo 10 resultados),
  solo entre cuentas **vinculadas**. Devuelve solo alias.

## 9. Reportes y moderación

`content_reports`: `id`, `reporter_id`, `post_id` / `comment_id` / `reported_user_id`
(exactamente uno), `reason` (`SPAM`, `HARASSMENT`, `INAPPROPRIATE`, `OTHER`),
`details varchar(500)`, `status` (`OPEN` / `RESOLVED` / `DISMISSED`), `resolved_by`,
`resolved_at`, `resolution_note`, `created_at`. Un mismo usuario no reporta dos veces lo mismo mientras esté abierto.

`user_restrictions`: `id`, `user_id`, `restricted_until`, `reason`, `created_by`,
`created_at`, `lifted_at`, `lifted_by`. Un usuario restringido puede leer, pero no
publicar, comentar, reaccionar ni enviar solicitudes.

- **Ocultamiento automático:** con **3 reportes abiertos de personas distintas**, el
  contenido se oculta hasta que un moderador decida (restaurar o mantener oculto).
- Moderadores: lista de reportes abiertos, ver el contenido reportado (aunque esté
  oculto), ocultar/restaurar, restringir por N días, levantar restricción, descartar reporte.
- **Toda acción de moderación queda auditada** (Diseño 02, regla 5).

## 10. Seguridad y privacidad

- Todo se valida en el backend: membresía activa, amistad, bloqueos, límites, permisos.
- Contenido que no se puede ver responde **404**, no 403 (no se revela que existe).
- La API devuelve **texto plano**; las apps lo muestran como texto, nunca como HTML
  (evita inyección de código). Se eliminan caracteres de control.
- Paginación por cursor con tamaño máximo (20): no se puede descargar toda la comunidad de una vez.
- Eventos para la Etapa 10 (notificaciones): solicitud de amistad, aceptación, comentario en mi publicación, noticia nueva.

## 11. Endpoints previstos

| Método y ruta | Descripción |
|---|---|
| `GET /api/v1/news` | Noticias que puedo ver (inicio) |
| `POST /api/v1/admin/news` · `POST /api/v1/admin/news/{id}/withdraw` | Publicar / retirar noticia oficial |
| `GET /api/v1/feed` | Muro: publicaciones de mis amigos y mías |
| `POST /api/v1/posts` · `PUT /api/v1/posts/{id}` · `DELETE /api/v1/posts/{id}` | Publicar, editar, borrar |
| `GET/POST /api/v1/posts/{id}/comments` · `GET/POST /api/v1/news/{id}/comments` | Comentarios |
| `PUT/DELETE /api/v1/posts/{id}/like` · `PUT/DELETE /api/v1/news/{id}/like` | Dar / quitar "me gusta" |
| `GET /api/v1/members/{alias}` · `GET /api/v1/members?aliasPrefix=` · `PATCH /api/v1/me/profile` | Perfiles y búsqueda |
| `/api/v1/me/friends`, `/api/v1/friend-requests/...`, `/api/v1/me/blocks` | Amistades y bloqueos |
| `POST /api/v1/reports` · `/api/v1/admin/moderation/...` | Reportes y moderación |

## 12. Pruebas mínimas

- Un miembro vencido recibe 403 `MEMBERSHIP_REQUIRED` en toda la comunidad.
- Un no amigo no ve (404) la publicación de otro; un amigo sí.
- La segunda publicación del día recibe 429; la del día siguiente (fecha del gimnasio) sí entra.
- Un bloqueado no ve el perfil (404) ni puede enviar solicitud.
- Un miembro con plan de una sola sede ve todas las noticias, también las etiquetadas con otra sede.
- Tres reportes de personas distintas ocultan el contenido; un moderador lo restaura (auditado).
- Un BRANCH_ADMIN publica noticias, pero no puede etiquetarlas con una sede que no es la suya; un miembro no publica noticias.
