# ADR 0003 – Estrategia de producto: complemento del sistema existente

- **Fecha:** 2026-10-26
- **Estado:** Aceptada (provisional hasta conversar con el gimnasio de referencia)

## Contexto

Se descubrió que el gimnasio de referencia lanzó a finales de 2025 su propia app
(versión "2.0"), conectada aparentemente a un software de gestión de un
proveedor externo. Esa app ya ofrece: vencimiento del plan, historial de compras
y pagos, métodos de pago, perfil, **rutinas** con video y **métricas** corporales
(ver `docs/clientes/gimnasio-de-referencia.md`, sección 5.1).

No ofrece (aparentemente): red social privada, noticias oficiales por sede,
reservas de clases con cupos ni clases personalizadas con instructores externos.

Caminos evaluados:

| Camino | Descripción |
|---|---|
| A. Reemplazo total | Construir todo y convencer al gimnasio de abandonar su sistema. |
| **B. Complemento** | Aportar lo que su sistema no tiene; su software sigue siendo dueño de membresías y pagos. |
| C. Producto para otros gimnasios | Plataforma completa para gimnasios sin app; el gimnasio de referencia solo como guía. |

## Decisión

Se adopta el **camino B** como punto de partida, **sin descartar el C**:

1. El MVP para el gimnasio de referencia se centra en lo que su app no ofrece:
   **comunidad privada, noticias oficiales por sede, reservas de clases grupales
   con cupos y clases personalizadas con instructores internos y externos.**
2. Para el gimnasio de referencia, el **software actual del gimnasio es la fuente de verdad**
   de membresías y pagos, si existe una forma viable de integrarse (API o exportación).
3. El módulo `memberships` (Diseño 03) **se mantiene**: es necesario para
   gimnasios sin software (camino C) y como respaldo si la integración no es posible.
4. Rutinas y métricas **no** entran en el alcance mientras el gimnasio las tenga resueltas.

## Consecuencias

- La propuesta comercial al gimnasio de referencia será "sumar", no "reemplazar".
- Se priorizan los trabajos válidos para cualquier camino: autenticación,
  estructura del backend, base de datos local y backend mínimo.
- Se **pausan** el diseño detallado de pagos y de la integración hasta conocer
  el software del gimnasio y sus posibilidades de conexión.
- **Riesgo principal:** si el software del gimnasio no permite integrarse,
  recepción tendría que registrar membresías en dos sistemas, lo cual no es
  aceptable. Alternativas a evaluar entonces: importación periódica de una
  exportación de datos, o que el acceso a la comunidad dependa solo de la
  vinculación presencial con una fecha de vencimiento cargada en recepción.

## Pendiente para confirmar esta decisión

Respuestas a las preguntas estratégicas 12–16 de `docs/clientes/gimnasio-de-referencia.md`.
