# Revisión de seguridad — Etapa 10 (notificaciones)

Fecha: 2026-11-25 · Rama: `feat/etapa-10-notificaciones` · Diseño: [Diseño 09](../diseno/09-notificaciones.md) · Complementa las revisiones de las etapas [6](revision-etapa-6.md) a [9](revision-etapa-9.md).

## 1. Controles implementados

| Área | Control | Dónde | Prueba automática |
|---|---|---|---|
| Bandeja | Cada consulta filtra por la persona autenticada; un aviso ajeno responde 404, igual que uno inexistente. Páginas de 20 con cursor | `NotificationInboxService` | `NotificationInboxTests` |
| Contenido | Texto plano; nunca documento, teléfono, precio pagado ni datos de salud. Al instructor se le muestra el alias del miembro y al miembro el nombre visible del instructor | `*Notices`, `PersonalClassNotifier`, `CommunityNotifier` | Pruebas de cada tipo de aviso |
| Motivos internos | El miembro no ve el motivo interno de la anulación de su membresía ni el del retiro de un instructor; el instructor no sabe por qué se canceló una clase por la membresía del miembro | `MembershipNotices`, `PersonalClassNotifier` | `PersonalClassNotificationTests`, `NotificationInboxTests` |
| Consentimiento | Correo por grupo, encendido o apagado por la persona; cada cambio guarda la fecha y queda en la auditoría con el valor anterior y el nuevo. No se envía publicidad | `NotificationPreferenceService` | `NotificationInboxTests` |
| Destinatarios | Solo cuentas activas con el correo verificado; la preferencia se vuelve a revisar justo antes de enviar | `EmailDeliveryService` | `EmailDeliveryTests` |
| Entrega confiable | Bandeja de salida en la base de datos: el aviso se crea en la misma transacción que la operación; el envío ocurre fuera de ella, con reintentos (1, 5, 15, 60 y 240 min) y `FOR UPDATE SKIP LOCKED` para que dos instancias no envíen el mismo correo | `Notifier`, `EmailDeliveryService` | `EmailDeliveryTests` |
| Registros | Los registros solo guardan conteos y el tipo de error; nunca direcciones de correo ni contenido | `EmailDeliveryJob`, `EmailDeliveryService` | Revisión de código |
| Códigos de un solo uso | Los correos de cuenta (verificación, recuperación) no pasan por la bandeja de salida: sus enlaces nunca se guardan en la base de datos | `IdentityEmailListener` (sin cambios) | `EmailVerificationTests`, `PasswordTests` |
| Avisos repetidos | Clave única para los automáticos (recordatorios, invitación a calificar, solicitudes de amistad); los comentarios no crean otro aviso mientras haya uno sin leer | `Notifier`, `CommunityNotifier` | Varias |
| Conservación | Los avisos se borran al cumplir el plazo del gimnasio (90 días por defecto, de 30 a 365) | `NotificationRetentionService` | `NotificationRetentionTests` |

## 2. Lecciones de esta etapa

- **Las pruebas que guardan datos de verdad deben borrar también lo que se crea como efecto secundario.** Al agregar los avisos, la limpieza de las pruebas de concurrencia falló (los avisos impedían borrar a las personas) y los datos que quedaron dañaron otras 20 pruebas. Ahora toda limpieza borra avisos y preferencias antes que las cuentas.
- **Las franjas de un instructor no se pueden cruzar**, ni siquiera en las pruebas: la restricción de la base de datos funciona.
- **`git commit --amend -m` reemplaza todo el mensaje**, incluidas las líneas de atribución.

## 3. Pendientes conocidos

| # | Pendiente | Cuándo |
|---|---|---|
| 1 | Push al celular (Expo; en iPhone exige la cuenta de desarrollador de Apple, que es de pago) | Etapa 12 |
| 2 | Proveedor real de correo, con SPF/DKIM y límites de envío verificados | Etapa 16 |
| 3 | Enlace para darse de baja del correo desde el propio correo (hoy se hace en la app) | Con la web (Etapa 13) |
| 4 | Panel para ver correos fallidos (hoy solo en la base de datos y en los registros) | Mejora posterior |
| 5 | Avisos de pagos en línea | Etapa 11 |
| 6 | Revisar con asesoría legal los textos y el registro de consentimiento antes de usar datos reales | Antes de datos reales |
