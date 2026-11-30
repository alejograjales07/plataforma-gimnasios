# Diseño 09 – Notificaciones y recordatorios

- **Fecha:** 2026-11-06
- **Estado:** Aprobado (2026-11-06)
- **Etapa:** 10
- **Módulo:** `notifications`
- **Requisitos:** [Notificaciones y recordatorios](../requisitos/notificaciones-y-recordatorios.md)

## 1. Objetivo

Avisar a cada persona de lo que le afecta: su membresía por vencer, una clase
cancelada, una reserva nueva con un instructor, una solicitud de amistad. Sin
costo y sin depender de un proveedor externo en desarrollo.

## 2. Canales en esta etapa

| Canal | En esta etapa | Costo | Nota |
|---|---|---|---|
| **Bandeja dentro de la app** | Sí | Gratis | Se guarda en la base de datos; las apps (Etapas 12 y 13) la mostrarán |
| **Correo electrónico** | Sí | Gratis (Mailpit en desarrollo) | El proveedor real se elige al desplegar (Etapa 16) |
| Push al celular | Solo se deja preparado | Expo Push es gratis | Se implementa con la app móvil (Etapa 12). **En iPhone exige la cuenta de desarrollador de Apple (de pago)**; Android no |
| WhatsApp / SMS | No | De pago | Módulos opcionales futuros (requisitos, secciones 4 y 5) |

Cada canal es una pieza intercambiable (`NotificationChannel`): agregar push,
WhatsApp o SMS después no cambia los módulos que generan los avisos.

## 3. Qué se notifica

| Grupo (preferencia) | Aviso | A quién | Correo por defecto |
|---|---|---|---|
| **Membresía** | Venta o renovación registrada | Miembro | Sí |
| | Membresía anulada | Miembro | Sí |
| | Vence en 3 días y vence mañana (sin renovación pagada) | Miembro | Sí |
| | Venció ayer (sin renovación pagada) | Miembro | Sí |
| **Cambios en clases** | Clase grupal cancelada por el gimnasio | Reservados | Sí |
| | Reservas canceladas por anulación de membresía o cierre de sede | Afectados | Sí |
| | Clase personalizada reservada, cancelada o marcada | Miembro e instructor (la otra parte) | Sí |
| **Recordatorios de clases** | Tu clase empieza en 2 horas | Reservados | No |
| **Instructor** | Autorización aprobada o retirada | Instructor | Sí |
| **Comunidad** | Solicitud de amistad recibida / aceptada | Destinatario | No |
| | Comentario en mi publicación | Autor | No |

**No se notifican:** los "me gusta" (generan ruido) ni las noticias y clases
nuevas, que ya aparecen en el inicio. Avisar a todos los miembros de cada noticia
crearía miles de filas por noticia; su aviso llegará como push opcional en la Etapa 12.

Los correos de cuenta (verificar correo, restablecer contraseña, cambio de
contraseña) siguen como están: se envían de inmediato y **no se guardan**, porque
llevan códigos de un solo uso.

## 4. Preferencias y consentimiento

- La bandeja siempre está activa: es parte de la app.
- El correo se puede apagar o encender **por grupo** (tabla de la sección 3).
  Cada cambio guarda la fecha; esto es el registro de consentimiento por canal.
- Son avisos del servicio contratado, no publicidad. La plataforma **no envía
  publicidad**; si algún día lo hiciera, exigiría un consentimiento aparte.
- Solo se envían correos a **cuentas activas con el correo verificado**.

## 5. Entrega confiable (bandeja de salida)

1. El módulo que genera el aviso (clases, membresías, comunidad) llama a
   `Notifier` **dentro de su propia transacción**: si la operación falla y se
   deshace, el aviso también desaparece.
2. Se guardan el aviso (bandeja) y, si corresponde, una entrega pendiente por correo.
3. Una tarea automática envía las entregas pendientes cada minuto. Si el
   servidor de correo falla, reintenta con espera creciente (1, 5, 15, 60 y 240
   minutos) y después marca la entrega como fallida.
4. El correo se lee al momento de enviar (si la persona cambió su correo, se usa el nuevo).
5. Cada aviso automático tiene una **clave única** (por ejemplo, "membresía X,
   3 días antes"): aunque la tarea corra dos veces, la persona recibe un solo aviso.

Así una caída del correo no rompe la venta, la reserva ni la cancelación, y
ningún aviso se pierde.

## 6. Recordatorios automáticos

- **Membresías:** una tarea revisa cada 15 minutos, pero solo crea avisos
  **desde las 8:00 de la mañana** (hora del gimnasio), para no enviar correos de madrugada.
- Solo la **última** membresía de cada persona (sin renovación pagada), no
  anulada y, si es ticketera, con entradas disponibles.
- **Las membresías de 7 días o menos no reciben recordatorios** (por ejemplo,
  el pase de un día). Aprobado el 2026-11-12.
- Si el servidor estuvo apagado el día exacto, el aviso sale apenas vuelva, con
  los días que realmente faltan; un aviso de "terminó" se envía hasta 3 días después.
- **Clases:** se crea el recordatorio cuando faltan las horas configuradas.
- Las reglas se configuran en `gym_settings` (migración V17), como las de la Etapa 9:

| Regla | Valor inicial | Rango |
|---|---|---|
| Primer aviso de vencimiento (días antes) | 3 | 1–30 |
| Segundo aviso de vencimiento (días antes) | 1 | 0–30 (0 = no enviar) |
| Recordatorio de clase (horas antes) | 2 | 0–24 (0 = no enviar) |
| Conservación de avisos (días) | 90 | 30–365 |

## 7. Contenido y privacidad

- Texto plano. El correo firma con el nombre del gimnasio de `gym_settings`.
- Nunca incluye documento de identidad, teléfono ni datos de salud.
  En los avisos de comunidad e instructores se usa el **alias**.
- Si dos personas tienen un bloqueo entre sí, no se generan avisos entre ellas.
- No se avisa a una persona de sus propias acciones (por ejemplo, comentar su propia publicación).
- Cada persona solo ve su propia bandeja; un aviso ajeno responde **404**.
- Los avisos se borran al cumplir el tiempo de conservación.

## 8. Endpoints previstos

| Método y ruta | Uso |
|---|---|
| `GET /api/v1/me/notifications?cursor=&unreadOnly=` | Mi bandeja, de 20 en 20, la más reciente primero |
| `GET /api/v1/me/notifications/unread-count` | Número de avisos sin leer |
| `POST /api/v1/me/notifications/{id}/read` | Marcar un aviso como leído |
| `POST /api/v1/me/notifications/read-all` | Marcar todos como leídos |
| `GET` · `PUT /api/v1/me/notification-preferences` | Ver y cambiar el correo por grupo |

## 9. Tareas

| Tarea | Contenido |
|---|---|
| 10.1 | Este diseño |
| 10.2 | V17, bandeja, preferencias y sus endpoints; primeros avisos: membresía registrada y anulada |
| 10.3 | Envío por correo con reintentos (bandeja de salida) |
| 10.4 | Recordatorios de vencimiento y aviso de membresía vencida |
| 10.5 | Avisos de clases grupales (cancelaciones) y recordatorio de clase |
| 10.6 | Avisos de clases personalizadas e instructores |
| 10.7 | Avisos de comunidad |
| 10.8 | Limpieza de avisos antiguos y cierre de la etapa |

## 10. Decisiones tomadas durante la implementación (2026-11-06 a 2026-11-25)

| Tema | Decisión |
|---|---|
| Orden de tareas | Los avisos de membresía registrada y anulada se adelantaron a la 10.2 para probar la bandeja con datos reales; clases se dividió en 10.5 (grupales) y 10.6 (personalizadas e instructores) |
| Cursor de páginas | `FeedCursor` pasó de `social` a `shared/pagination/PageCursor`: notificaciones no debe depender de comunidad |
| Tareas programadas | `@EnableScheduling` en `shared/config`; cada tarea se apaga con su propiedad. Envío de correos cada minuto, recordatorios de vencimiento cada 15 minutos (desde las 8:00), de clases cada 5 minutos, limpieza diaria a las 3:30 |
| Preferencia al enviar | La preferencia se revisa al crear el aviso y otra vez justo antes de enviar el correo: si la persona lo apagó en ese minuto, no le llega |
| Membresías cortas | Sin recordatorios para membresías de 7 días o menos, para la última membresía de cada persona y para ticketeras sin entradas |
| Recordatorio de clase | No se envía a quien reservó (o confirmó) cuando ya faltaba menos que el plazo; las clases personalizadas avisan al miembro y al instructor |
| Motivos internos | Anulación de membresía y retiro de un instructor: la otra parte recibe un texto neutro, sin el motivo interno |
| Anulación con reservas | Un solo aviso con el total de reservas canceladas, además del aviso de membresía anulada |
| Calificar | Al marcar una clase personalizada como realizada se invita a calificarla una sola vez, aunque se corrija el resultado |
| Comunidad | Una solicitud entre las mismas dos personas se avisa una vez; los comentarios no crean otro aviso mientras el autor tenga uno sin leer de esa publicación |
| Conservación | Se borra por lotes de 5.000, cada lote en su propia transacción |

## 11. Fuera de alcance

- Push al celular: Etapa 12 (app móvil).
- Proveedor real de correo: Etapa 16 (despliegue), verificando plan gratuito y límites.
- WhatsApp y SMS: módulos opcionales de pago.
- Avisos de pagos en línea: Etapa 11.
- Avisos masivos del gimnasio ("hoy cerramos temprano"): mejora posterior.
