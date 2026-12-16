# Diseño 10 – Pagos y acceso a la comunidad

- **Fecha:** 2026-12-14
- **Estado:** Aprobado (2026-12-14)
- **Etapa:** 11
- **Módulos:** `payments` (nuevo), `memberships`, `social`

## 1. Objetivo

1. Que un miembro pueda **comprar o renovar su membresía en línea** (en modo de
   pruebas mientras desarrollamos) y que la membresía se active sola, de forma
   segura, cuando la pasarela confirme el pago.
2. Que **recepción y administración registren los pagos hechos en el gimnasio**
   (efectivo, transferencia o datáfono), con el medio de pago, y puedan
   cuadrar la caja del día.
3. Que la **comunidad quede abierta** a los miembros con la mensualidad vencida
   (decisión del 2026-12-14, sección 9).

## 2. Alcance

- **Solo membresías.** Las clases personalizadas se siguen pagando directamente
  al instructor: cobrar por terceros trae obligaciones legales y tributarias.
- Solo pueden comprar en línea los **miembros vinculados** (cuenta verificada en
  recepción con el documento físico), igual que en recepción.
- El gimnasio decide qué planes se venden en línea: casilla **"Se vende en
  línea"** en cada plan, **apagada por defecto**.

## 3. Un registro para todos los pagos

Todo pago queda en una tabla `payments`, sin importar cómo entró:

| Canal | Medio | Quién lo registra |
|---|---|---|
| En el gimnasio | Efectivo, transferencia o datáfono | Recepción o administración (permiso `memberships.register` en la sede) |
| En línea | Lo que ofrezca la pasarela (tarjeta, PSE, Nequi…) | La confirmación de la pasarela |

- El **valor** siempre sale del precio del plan en el servidor; nunca lo envía la app.
- Una transferencia guarda su **referencia** (número del comprobante).
- **Anular** una membresía (Etapa 7) marca su pago como **reversado**; el pago
  nunca se borra.
- **Caja del día:** recepción y administración ven los pagos de su sede en un
  día, con totales por medio de pago y por empleado, para cuadrar el efectivo.
- Las membresías vendidas antes de esta etapa no tienen pago registrado; se
  muestran como "sin registro de pago".
- Una **carga manual** de una membresía antigua (fecha de inicio pasada o
  entradas ya usadas) no pide medio de pago ni entra a la caja de hoy: ese
  dinero se recibió en su momento.
- Técnica: la venta publica un evento (`MembershipRegisteredEvent`) dentro de
  su transacción y el módulo `payments` lo anota; anular publica
  `MembershipCancelledEvent` y el pago se reversa. Así `memberships` no
  depende de `payments`, y `payments` podrá crear membresías en línea.

## 4. Compra en línea

1. El miembro elige plan y **sede** (la sede resuelve el pendiente de la
   Etapa 9: las compras en línea aparecen en "por vencer" y en los indicadores).
2. El backend crea una **orden** con el precio del plan y la manda a la pasarela.
3. El miembro paga **en la página de la pasarela**. La app nunca recibe ni
   guarda datos de tarjetas.
4. La pasarela confirma. El backend valida la **firma**, el **monto**, la
   **moneda** y que la orden exista y siga pendiente.
5. Solo entonces se crea la membresía, con las mismas reglas de fechas de
   recepción (empieza hoy o al día siguiente del último día pagado).
6. Cada confirmación se procesa **una sola vez**, aunque llegue repetida.
7. Una orden sin pagar **vence a los 60 minutos**. Una tarea programada la
   marca como vencida cada 5 minutos.
8. El miembro puede **cancelar** su orden pendiente para empezar otra.
9. Si la pasarela aprueba un pago de una orden vencida o cancelada, **se
   respeta**: el dinero ya se recibió y la membresía se activa.
10. Avisos (grupo "membresía", sin montos):
    - aprobado: el aviso de siempre, "Tu membresía quedó registrada";
    - rechazado: "Tu pago no fue aprobado" (no se hizo ningún cobro);
    - monto distinto: "Estamos revisando tu pago" (la orden queda en `ERROR`).
11. Recepción y administración ven las compras en línea de su sede
    (`GET /api/v1/staff/payments/online-orders`), con el mismo permiso que la
    caja del día, para atender a quien dice "pagué y no se activó".

Para desarrollar en `localhost`, donde la pasarela no puede llamar al backend,
el estado del pago también se puede **consultar** a la pasarela cuando la
persona vuelve a la app.

## 5. Pasarelas intercambiables

Una interfaz `PaymentGateway` con dos adaptadores:

| Adaptador | Uso | Costo |
|---|---|---|
| **Simulada** | Página de pago de prueba servida por el propio backend, con "Aprobar" y "Rechazar". La usan las pruebas automáticas | Gratis, sin internet |
| **PayU (modo de pruebas)** | Integración real con credenciales y tarjetas de prueba públicas | Gratis, sin registro |

La pasarela de producción la elige el gimnasio (por ejemplo Wompi, que exige su
RUT y su cuenta bancaria). Cambiarla solo requiere un adaptador nuevo.

### PayU (Tarea 11.6)

- **Pago:** nuestra página `/pay/{id}` muestra el botón "Ir a pagar con PayU",
  que envía a PayU un formulario firmado (MD5 de
  `ApiKey~merchantId~referenceCode~amount~currency`, el algoritmo de los
  ejemplos de PayU; con SHA256 el sandbox respondió "Invalid Sign"). Se puede
  cambiar con `PAYU_SIGNATURE_ALGORITHM`. La referencia es el id de
  la orden. La tarjeta solo se escribe en la página de PayU.
- **Datos del comprador** (decisión del 2026-12-14): correo y nombre de la
  cuenta, y el teléfono solo si la persona lo registró. Nunca el documento.
- **Regreso:** PayU devuelve a la persona a `/pay/{id}/return`. El backend no
  confía en los datos que trae el navegador: **le pregunta a PayU** con la API
  de consultas (`ORDER_DETAIL_BY_REFERENCE_CODE`) y aplica el resultado por el
  mismo camino que cualquier confirmación.
- **Consultar desde la app:** `POST /api/v1/me/payment-orders/{id}/refresh`.
- **Vencimiento:** antes de vencer una orden de PayU se le pregunta. Si PayU no
  responde, la orden sigue pendiente y se pregunta en la siguiente vuelta:
  nunca se vence un pago que quizá se cobró.
- **Página de confirmación** (`POST /api/v1/payments/webhooks/payu`): valida el
  comercio y la firma (MD5 o SHA256 de
  `ApiKey~merchant_id~reference_sale~new_value~currency~state_pol`). Solo
  funciona con una dirección pública (despliegue); en `localhost` PayU no la
  puede llamar.
- **Credenciales:** por variables de entorno (`PAYU_*`). En desarrollo, las
  públicas del sandbox que PayU publica en su documentación (sin registro ni
  costo); están en `backend/.env.example`. Las del gimnasio nunca van al
  repositorio.
- **Pruebas automáticas:** no llaman a PayU; usan un doble de la API de
  consultas y los ejemplos de firma oficiales de PayU.
- **Estado de la prueba real (2026-12-15):** el sandbox público de PayU
  respondió "Invalid Sign" (`order_not_processed_by_sign`) incluso con el
  **ejemplo oficial de su manual** (`TestPayU`, 20000 COP, firma
  `7ee7cf808ce6a39b17481c54f2c57acc`). Nuestra firma coincide con los
  ejemplos oficiales, así que el problema está del lado del sandbox público.
  Pendiente: repetir la prueba más adelante, o con las credenciales de prueba
  de la cuenta propia del gimnasio cuando la abra. Mientras tanto, el flujo
  completo se prueba con la pasarela simulada.

## 6. Estados

- **Orden en línea:** `PENDING` → `APPROVED` / `DECLINED` / `EXPIRED` /
  `CANCELLED` / `ERROR`. Una orden `EXPIRED` o `CANCELLED` todavía puede pasar
  a `APPROVED` si la pasarela confirma el pago.
- **Pago:** `COMPLETED` → `REVERSED` (si se anula la membresía).

## 7. Seguridad

- Las credenciales de la pasarela van en variables de entorno, nunca en el
  repositorio (las de prueba de PayU son públicas, pero se tratan igual).
- La confirmación es pública (la llama la pasarela), así que se valida por firma
  y límite de solicitudes; una firma inválida responde 400 y queda en el registro.
- Se guarda el resumen de cada confirmación sin datos de tarjeta ni del pagador.
- Registrar un pago en el gimnasio y anularlo quedan en la auditoría.
- Un miembro solo ve sus propias órdenes (404 para las ajenas).

## 8. Tareas

| Tarea | Contenido |
|---|---|
| 11.1 | Este diseño |
| 11.2 | Comunidad abierta sin membresía vigente (con interruptor) |
| 11.3 | Pagos en el gimnasio: medio de pago, reversos y caja del día |
| 11.4 | Compra en línea de punta a punta con la pasarela simulada: planes en línea, órdenes, página de pago, confirmación firmada, activación de la membresía y registro del pago |
| 11.5 | Avisos de pago rechazado, vencimiento automático de órdenes, cancelar una orden y consultar su estado |
| 11.6 | PayU en modo de pruebas |
| 11.7 | Cierre de la etapa: revisión, documentación y fusión |

Nota (2026-12-14): la activación de la membresía se adelantó a la 11.4 para
probar la compra completa desde la primera entrega con la pasarela simulada.

## 9. Cambio en la comunidad (decisión del 2026-12-14)

La red social es un **incentivo para pagar, no una obligación** mientras los
miembros la adoptan:

- Entran a la comunidad **todos los miembros vinculados**, tengan o no la
  mensualidad al día.
- Se mantiene la vinculación: una cuenta que nunca fue verificada en recepción
  no entra (evita perfiles de personas ajenas al gimnasio).
- Se mantienen las restricciones de moderación y los bloqueos.
- Se agrega el interruptor **"La comunidad exige membresía vigente"** en la
  configuración del gimnasio, **apagado** por ahora. Cuando la red esté
  adoptada, el gimnasio lo enciende sin cambiar código.

## 10. Fuera de alcance

- Pagos de clases personalizadas y de productos.
- Pagos recurrentes o débito automático.
- Facturación electrónica (DIAN): la emite el sistema contable del gimnasio.
- Devoluciones de dinero por la pasarela (se hacen desde su panel).
