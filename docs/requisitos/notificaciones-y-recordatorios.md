# Requisitos – Notificaciones y recordatorios

- **Fecha:** 2026-10-24
- **Estado:** Fase 1 implementada en la Etapa 10 (bandeja y correo; ver
  [Diseño 09](../diseno/09-notificaciones.md)). Push en la Etapa 12. WhatsApp/SMS
  sujetos a viabilidad.
- **Módulo:** `notifications`

## 1. Objetivo

Avisar a los clientes sobre eventos relevantes, en especial el **vencimiento de
su mensualidad**. Ejemplo de mensaje:

> "Recuerda que mañana se vence tu mensualidad en [NOMBRE DEL GIMNASIO]."

## 2. Eventos a notificar (preliminar)

- Mensualidad próxima a vencer (por ejemplo, 3 días y 1 día antes) y vencida.
- Confirmación de pago y renovación.
- Cambios o cancelaciones de clases y de reservas.
- Nuevas clases y noticias oficiales de la sede.
- Solicitudes de amistad y actividad social relevante.

## 3. Canales por fases

| Fase | Canal | Costo | Estado |
|---|---|---|---|
| 1 | Notificaciones dentro de la app | Gratis | Planificado (etapa de notificaciones) |
| 1 | Notificaciones push al celular | Gratis (verificar condiciones del proveedor al implementar) | Planificado |
| 1 | Correo electrónico | Gratis en volúmenes bajos según proveedor; verificar | Planificado |
| 2 | **WhatsApp** | De pago | Futuro, **módulo opcional** si es viable |
| 2 | **SMS** | De pago | Futuro, **módulo opcional** si es viable |

## 4. WhatsApp: condiciones conocidas (verificar al implementar)

- Solo mediante la vía oficial: **WhatsApp Business Platform (Cloud API)** de Meta.
- Desde julio de 2025, Meta cobra por mensaje. Un recordatorio enviado por el
  gimnasio sin que el cliente haya escrito antes es una plantilla de utilidad
  con costo. No existe nivel gratuito.
- Requiere cuenta de Meta Business del gimnasio, número registrado, plantillas
  aprobadas por Meta y **consentimiento expreso** del cliente.
- El costo lo asume el gimnasio que contrate el módulo.
- **Prohibido:** librerías no oficiales que automatizan WhatsApp Web. Violan los
  términos de servicio y exponen el número del gimnasio a bloqueo.

## 5. SMS: por investigar

Comparar proveedores con cobertura en Colombia: precio por mensaje, registro de
remitente, requisitos regulatorios y consentimiento.

## 6. Previsiones de diseño

- El teléfono se guarda en formato internacional **E.164** (Diseño 01).
- El módulo `notifications` se diseñará con **canales intercambiables**: agregar
  WhatsApp o SMS no debe exigir cambios en los módulos que generan eventos.
- Cada canal de pago se activa por **configuración de la instalación** (ADR 0002).
- Se registrará el **consentimiento por canal** con fecha y versión.
