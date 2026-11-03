# Gimnasio de referencia (cliente potencial)

> El producto es **genérico**: sirve para cualquier gimnasio. Este documento recoge
> la investigación de un gimnasio real que se usa como **referencia** de negocio
> (sedes, planes, precios y horarios) y al que se le podría presentar una propuesta.
> No es un encargo del gimnasio. Por eso el resto de la documentación no lo nombra.

- **Ciudad:** Armenia, Quindío (Colombia)
- **Fuente:** publicaciones públicas en Instagram y su página de enlaces (consultadas el 2026-10-26)
- **Uso de este documento:** referencia de negocio y base para la futura
  configuración de marca y los datos de demostración. **No contiene datos de clientes.**

> Los precios y horarios pueden cambiar: confirmarlos con el gimnasio antes de cargarlos.

## 1. Sedes

| Sede | Dirección |
|---|---|
| Sede Centro | Cl. 16 #12-30, Armenia, Quindío |
| Sede Sur | Cra. 19 #49-14, Armenia, Quindío |
| Tercera sede | Próxima apertura (por confirmar nombre y dirección) |

## 2. Horario de atención publicado (jornada continua)

| Días | Horario |
|---|---|
| Lunes a jueves | 5:00 a. m. – 10:00 p. m. |
| Viernes | 5:00 a. m. – 9:00 p. m. |
| Sábado | 8:00 a. m. – 3:00 p. m. |
| Domingo | 8:00 a. m. – 2:00 p. m. |
| Festivos | 8:00 a. m. – 4:00 p. m. |

Por confirmar: si el horario es igual en todas las sedes.

## 3. Planes y precios 2026 (publicidad "Precios 2026", recibida el 2026-11-02)

**Los precios dependen de la sede.** En la plataforma se modela como un plan por
sede (`SELECTED_BRANCHES` con esa sede), sin cambios de código.

| Plan | Duración | Sede Centro | Sede Sur | Clases grupales |
|---|---|---|---|---|
| Mensualidad | 1 mes | 99.900 | 80.000 | ✅ sin costo extra |
| Quincena | 15 días | 65.000 | 50.000 | ✅ |
| Semana | 7 días | 50.000 | 40.000 | ✅ |
| Clase (pase de un día) | 1 día | 15.000 | 11.000 | ❌ **no incluye** |
| Semestral | 6 meses | 539.000 | 432.000 | ✅ (+ obsequio) |
| Anual | 12 meses | 959.000 | 768.000 | ✅ (+ obsequio) |
| **Plan Ultra** | 1 mes | 120.000 (ambas sedes) | | ✅ + 4 invitados al mes (2 por sede) + obsequio |
| Ticketera | 15 entradas en 30 días | 70.000 | | Por confirmar |

Todos (salvo el pase de un día) incluyen: acceso total a la sede, máquinas y zona
de pesas, horarios amplios y apoyo de entrenador; los de un mes o más, además,
"app de rutinas" (la app actual del gimnasio).

## 4. Clases grupales publicadas (horario semanal)

| Día | Clase | Sede | Hora |
|---|---|---|---|
| Lunes | Rumbaterapia | Centro | 7:00 p. m. |
| Martes | Abdomen | Centro | 6:30 p. m. |
| Martes | Spinning | Centro | 8:00 a. m. |
| Martes | Spinning | Sur | 7:00 p. m. |
| Miércoles | Boxeo | Centro | 7:00 p. m. |
| Jueves | Crossfit | Centro | 7:30 a. m. |
| Jueves | Spinning | Centro | 7:00 p. m. |
| Viernes | Crossfit | Centro | 12:15 p. m. |
| Viernes | Rumbaterapia | Sur | 7:00 p. m. |

Implicaciones para el diseño de clases: clases **recurrentes semanales** por sede,
y horarios especiales en **festivos**.

## 5. Canales actuales del gimnasio

- Instagram y TikTok.
- Página de enlaces con: Contáctanos, Comunidad, **Feedback (buzón de sugerencias
  virtual)** y ubicación de cada sede en mapas.
- **App propia del gimnasio, versión "2.0"** (ver sección 5.1).

Ideas derivadas (no priorizadas): buzón de sugerencias dentro de la app; botón
"cómo llegar" por sede que abra el mapa.

### 5.1 App actual del gimnasio, versión "2.0" (lanzada a finales de 2025)

Fuente: video promocional del gimnasio en TikTok (2025-12-24). Acceso exclusivo
para miembros activos.

| Función observada | Detalle |
|---|---|
| Inicio y calendario | Contenido no detallado en el video |
| Métricas | Cálculo de porcentaje de grasa y masa muscular según peso y estatura |
| Rutinas | Por nivel (nuevo, intermedio, avanzado) y día de la semana; cada ejercicio con video, explicación de la técnica, series y repeticiones |
| Compras | Historial de compras y tiquetes de pago (número de tiquete consecutivo, productos, forma de pago) |
| Métodos de pago | Sección presente; detalle desconocido |
| Perfil | Foto, plan, fecha de vencimiento, tiempo en el gimnasio, número de compras |

Indicios técnicos:
- Los tiquetes consecutivos y el conteo de compras sugieren un **software de
  gestión (caja y clientes)** del que la app es la cara móvil.
- El selector junto al nombre de la app sugiere una **plataforma de un
  proveedor** que atiende a varios gimnasios.

No tiene (aparentemente): red social privada, noticias oficiales por sede,
reservas de clases con cupos, clases personalizadas con instructores externos.

Observación de privacidad: el video público muestra documento de identidad y
teléfono de un cliente. No se registran aquí. Puede plantearse al gimnasio, con
tacto, como recomendación de protección de datos.

## 6. Preguntas pendientes para el gimnasio

### 6.0 Respondidas (2026-10-31)

| # | Respuesta |
|---|---|
| 1 | **Mes calendario.** Quien paga el 13 tiene acceso hasta el 12 del mes siguiente y vuelve a pagar el 13. Quien paga el 31-oct tiene acceso hasta el 30-nov y vuelve a pagar el 1-dic. |
| 3 (parcial) | La ticketera se activa **el día de la compra** y dura 30 días contando ese día (comprada el 31-oct → último día 29-nov). Siguen pendientes: ingresos el mismo día, sedes y clases grupales. |
| 7 | **Sin días de gracia.** |
| 2 y 5 | Ver tabla de la sección 3: precios por sede y **todos los planes incluyen clases grupales excepto el pase de un día** (2026-11-02). |
| — | Todos los planes empiezan el día de la compra, no desde el primer ingreso. |
| — | **Pago anticipado:** no se pierden días; el nuevo período empieza al día siguiente del vencimiento (vence 30-nov, paga el 25-nov → nuevo mes desde el 1-dic). |

### 6.1 Por responder

1. ¿El plan mensual es **mes calendario** o **30 días**?
2. ¿Precio y nombre del **plan normal**? ¿Qué otros planes ofrecen (trimestral, anual, estudiantes, parejas)?
3. **Ticketera:** ¿la activación es el día de la compra o el del primer ingreso?
   ¿Dos ingresos el mismo día consumen dos entradas? ¿Sirve en todas las sedes?
   ¿Incluye clases grupales?
4. **Plan Ultra:** ¿incluirá la tercera sede?
5. ¿El plan normal **incluye clases grupales** o se pagan aparte?
6. ¿Permiten **congelar** la membresía? ¿Cuántos días y con qué condiciones?
7. ¿Dan **días de gracia** después del vencimiento?
8. ¿Cómo registran hoy a sus clientes y **controlan la entrada** (software, Excel, cuaderno)?
9. ¿Qué **app de rutinas** usan actualmente?
10. ¿Qué datos piden a los **invitados** del Plan Ultra?
11. ¿El horario de atención es igual en todas las sedes?

### 6.2 Preguntas estratégicas (prioritarias, ver ADR 0003)

12. ¿Qué **software** usan para caja y clientes? ¿Quién es el **proveedor** de su app actual?
13. ¿Cuánto pagan por él? ¿Están satisfechos? ¿Qué le falta?
14. ¿Permite **exportar datos** o tiene **API** para conectarse con otros sistemas?
15. ¿Les interesa una **comunidad privada**, **reservas de clases con cupos** y
    **clases personalizadas** con instructores externos?
16. ¿Cómo manejan hoy los **cupos** de las clases grupales?

### 6.3 Surgidas en la Etapa 8B (clases)

17. **Ticketera y clases:** ¿reservar o asistir a una clase grupal descuenta una entrada?
18. **Instructor y miembro:** para acordar el pago de una clase personalizada, ¿basta con verse en el
    gimnasio, o quieren mensajes en la app o compartir el teléfono (con autorización del miembro)?
19. **Instructores externos:** ¿qué acuerdo firman con el gimnasio (responsabilidad, seguros, datos personales)?
