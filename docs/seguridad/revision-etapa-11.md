# Revisión de seguridad — Etapa 11 (pagos)

Fecha: 2026-12-15 · Rama: `feat/etapa-11-pagos` · Diseño: [Diseño 10](../diseno/10-pagos.md) · Complementa las revisiones de las etapas [6](revision-etapa-6.md) a [10](revision-etapa-10.md).

## 1. Controles implementados

| Área | Control | Dónde | Prueba automática |
|---|---|---|---|
| Precio | El precio lo fija el servidor con el plan; la app solo envía plan y sede. La confirmación debe traer el mismo monto y moneda de la orden, o la orden queda en `ERROR` y no se activa nada | `PaymentOrderService`, `PaymentConfirmationService` | `OnlinePurchaseTests` |
| Firma de las confirmaciones | Simulada: HMAC-SHA256. PayU: MD5 o SHA256 de los campos que define PayU, comparada en tiempo constante y con el comercio correcto. Una confirmación sin firma válida responde 400, queda anotada y nunca cambia una orden | `SimulatedGateway`, `PayuGateway`, `PaymentWebhookService` | `OnlinePurchaseTests`, `PayuGatewayTests`, `PayuPaymentTests` |
| No confiar en el navegador | Al volver de PayU, el backend consulta el estado a PayU (servidor a servidor); los datos de la dirección de regreso se ignoran | `PaymentStatusService`, `CheckoutController` | `PayuPaymentTests` |
| Una sola vez | La orden se bloquea (`FOR UPDATE`) al confirmar; una confirmación repetida se anota como `DUPLICATE`; `payments.membership_id` y `payment_orders.membership_id` son únicos | `PaymentConfirmationService`, V19, V20 | `OnlinePurchaseTests`, `PayuPaymentTests` |
| Dinero recibido | Un pago aprobado se respeta aunque la orden estuviera vencida o cancelada. Una orden de PayU no se vence sin preguntarle antes; si PayU no responde, sigue pendiente | `PaymentConfirmationService`, `PaymentStatusService` | `OnlinePurchaseTests`, `OnlineOrderLifecycleTests`, `PayuPaymentTests` |
| Enlace de pago | Código aleatorio de 256 bits; solo se guarda su huella SHA-256 y solo se entrega al crear la orden. Un código inválido responde "no encontrado", sin revelar si la orden existe | `PaymentOrderService` | `OnlinePurchaseTests` |
| Datos de tarjeta | Nunca pasan por el sistema: se escriben en la página de la pasarela | `PayuGateway` | Revisión de código |
| Datos del comprador | A PayU solo van correo, nombre y teléfono (si existe); nunca el documento. No se escriben en los registros | `MemberIdentityService.payerOf`, `Payer` | `PayuPaymentTests`, `PayuGatewayTests` |
| Credenciales | Por variables de entorno; vacías = PayU deshabilitado. En el repositorio solo están las públicas del sandbox, documentadas como tales | `application.yaml`, `.env.example` | Revisión de código |
| Pasarela simulada | Apagada por defecto; solo el perfil local y las pruebas la encienden | `application*.yaml` | `OnlinePurchaseTests` |
| Permisos | Cada miembro ve y cancela solo sus órdenes (404 para las ajenas). Caja del día y compras en línea: `memberships.register` en la sede. Venta en línea de un plan: `plans.manage`, con auditoría | `PaymentOrderService`, `DailyCashService`, `OnlineOrderReviewService`, `PlanAdminService` | `DeskPaymentTests`, `OnlineOrderLifecycleTests`, `OnlinePurchaseTests` |
| Pagos en recepción | Medio de pago obligatorio; transferencia con referencia; quién recibió el pago queda registrado; anular la membresía reversa el pago (no se borra) | `MembershipSalesService`, `PaymentRecorder` | `DeskPaymentTests` |
| Nada se borra | `REVOKE DELETE` sobre `payments`, `payment_orders` y `payment_notifications` para el usuario de la aplicación | V19, V20 | Revisión de código |
| Inundación | Límite de 120 confirmaciones por minuto por IP en las páginas de confirmación; una sola orden pendiente por persona | `RateLimitFilter`, índice parcial de V20 | `RateLimitTests`, `OnlinePurchaseTests` |
| Avisos | Pago rechazado y pago en revisión, sin montos ni referencias de la pasarela | `PaymentNotices` | `OnlineOrderLifecycleTests` |
| Páginas HTML | Sin scripts ni recursos externos; todo texto escapado; las cabeceras de seguridad de Spring (sin caché, sin marcos) aplican | `CheckoutPages` | `PayuGatewayTests` (escape) |

## 2. Lecciones de esta etapa

- **El sandbox de un tercero puede fallar aunque nuestro código esté bien.** PayU respondió "Invalid Sign" incluso con el ejemplo oficial de su manual. Comprobar nuestra firma contra los ejemplos publicados (y dejarlos como pruebas automáticas) permitió separar "nuestro error" de "su error" sin adivinar.
- **Las pruebas no deben depender de internet.** La API de consultas de PayU es una interfaz que las pruebas reemplazan; así un sandbox caído no rompe el proyecto.
- **No se deja una transacción abierta mientras se espera a un tercero.** La consulta a PayU ocurre fuera de la transacción; solo la confirmación la abre.

## 3. Pendientes conocidos

| # | Pendiente | Cuándo |
|---|---|---|
| 1 | Prueba real con PayU: repetir con el sandbox público o con las credenciales de prueba de la cuenta del gimnasio | Cuando el sandbox responda o el gimnasio abra su cuenta |
| 2 | Si `registerOnline` fallara después de un pago aprobado (caso muy raro: un cruce de fechas simultáneo), la confirmación se deshace y la pasarela la reintenta; falta un estado `ERROR` explícito para ese caso | Mejora posterior |
| 3 | La página de regreso (`/pay/{id}/return`) consulta a la pasarela en cada visita a una orden abierta; falta un límite propio para peticiones GET | Antes del despliegue (Etapa 15) |
| 4 | Devoluciones de dinero en línea (hoy se anulan en recepción y se devuelven por fuera del sistema) | Fuera de alcance (Diseño 10, sección 10) |
| 5 | Elegir la pasarela de producción y revisar comisiones, contrato y uso comercial con el gimnasio | Antes de datos reales |
| 6 | Revisar con asesoría legal el envío de datos del comprador a la pasarela y la política de datos | Antes de datos reales |
