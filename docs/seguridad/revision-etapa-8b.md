# Revisión de seguridad — Etapa 8B (clases grupales, instructores y clases personalizadas)

Fecha: 2026-11-03 · Rama: `feat/etapa-8b-clases` · Diseño: [Diseño 07](../diseno/07-clases.md) · Complementa las revisiones de las etapas [6](revision-etapa-6.md), [7](revision-etapa-7.md) y [8](revision-etapa-8.md).

## 1. Controles implementados

| Área | Control | Dónde | Prueba automática |
|---|---|---|---|
| Administración de clases | Actividades, horarios, cancelaciones y reemplazos exigen `classes.manage` **en la sede**; un administrador de sede no toca otras sedes. Renombrar o desactivar una actividad (afecta a todas las sedes) exige alcance global | `ClassTypeService`, `ClassScheduleService`, `ClassSessionAdminService` | `ClassScheduleTests`, `ClassCancellationTests` |
| Instructores | Alta, aprobación, rechazo y revocación exigen `instructors.authorize` en la sede; **nadie decide sobre sí mismo**; el rol INSTRUCTOR solo llega con una autorización aprobada | `InstructorAuthorizationService`, `RoleAssignmentService` | `InstructorTests` |
| Revocación | Quita el rol en la sede, cancela franjas y reservas personalizadas futuras allí y deja las clases grupales "sin instructor"; todo con motivo y auditado con conteos | `InstructorAuthorizationService.revoke` | `InstructorTests` |
| Franjas y reservas propias | El instructor solo gestiona **sus** franjas y reservas, y solo publica donde tiene rol **y** autorización vigente; lo ajeno responde **404** | `InstructorSlotService`, `PersonalBookingService` | `InstructorSlotTests`, `PersonalBookingTests` |
| Reservas del miembro | Membresía vigente con acceso a la sede y **pagada hasta el día de la clase**; para grupales, además, plan con clases grupales (copia del plan al vender). Cada persona solo ve y cancela sus reservas (lo ajeno es 404) | `MembershipStatusService.requireGroupClassAccess` / `requirePersonalClassAccess` | `ClassReservationTests`, `PersonalBookingTests` |
| Sobreventa | El cupo (grupal) y la franja (personalizada) se toman con **un solo UPDATE condicionado**; además, restricciones en la base de datos (`sessions_no_overbooking`, índice único de reserva vigente por franja) | `ClassReservationService`, `PersonalBookingService`, V13–V14 | `ClassReservationConcurrencyTests`, `PersonalBookingConcurrencyTests`, `ClassesSchemaTests` |
| Doble clic | Las operaciones de una misma persona se serializan con bloqueos de transacción (`pg_advisory_xact_lock`): una sola reserva, un solo horario idéntico, una sola franja en el mismo horario | Servicios de `classes` | `ClassReservationConcurrencyTests` |
| Abuso | Máximo 3 reservas grupales y 3 personalizadas futuras por persona; 10 solicitudes de sede por día para instructores; ventanas de tiempo (7 días para reservar grupales, 60 para publicar franjas) | `ClassesProperties` y servicios | `ClassReservationTests`, `PersonalBookingTests` |
| Privacidad | Miembros ven instructores por **alias** y nombre profesional (nunca el id interno); listas de inscritos y agenda del instructor muestran solo alias y nombre, **nunca** documento, teléfono ni correo | `MemberIdentityService.rosterNamesOf`, registros internos `Row` | `ClassReservationTests`, `PersonalBookingTests`, `InstructorTests` |
| Calificaciones anónimas | Promedio visible solo con **3 o más** calificaciones; nadie (ni el instructor) ve la calificación de una clase en particular; una por clase realizada y **no se puede cambiar** | `InstructorRatingService` | `InstructorRatingTests` |
| Integridad del resultado | Una clase ya calificada no puede cambiar de resultado (evita borrar una mala calificación cambiando a "no asistió") | `PersonalBookingService.markOutcome` | `InstructorRatingTests` |
| Tareas automáticas seguras | El generador de sesiones espera si alguien cancela el horario (bloqueo compartido) y nunca duplica; las solicitudes no confirmadas a tiempo se cancelan solas | `ClassSessionGenerator`, `PersonalBookingJob` | `ClassSessionTests`, `PersonalBookingTests` |
| Nada se borra | La app no tiene `DELETE` sobre tablas de clases, reservas, franjas, calificaciones, perfiles ni autorizaciones de instructores: todo se cancela con motivo | V13–V14 | Verificación manual 8B.2 (`\dp`) |
| Auditoría | Actividades, horarios, cancelaciones, reemplazos de instructor y todas las decisiones sobre instructores quedan en `audit_logs` | Servicios de `classes` | Varias pruebas verifican el registro |
| Texto | Nombres, descripciones, motivos, notas y perfiles en texto plano con límites; SQL siempre parametrizado | `PlainText`, `JdbcTemplate` | Pruebas de validación |

## 2. Lecciones de esta etapa

- **Un token vencido se rechaza incluso en rutas públicas.** En la prueba manual, el registro respondió 401 porque el script enviaba el token vencido de otra cuenta. Es el comportamiento correcto de Spring Security. Se agregó `Salir` al script de ayuda, y las apps (Etapas 12 y 13) deben **no enviar** el token en rutas públicas y borrarlo al recibir 401.
- **Bloquear antes de leer para decidir.** En reservas, franjas y decisiones sobre instructores se bloquea la fila (o se usa un bloqueo por persona) antes de comprobar y escribir; las restricciones de la base de datos quedan como respaldo.
- **Las tareas automáticas deben respetar a las personas.** El generador de sesiones podía chocar con una cancelación simultánea; ahora espera con `FOR SHARE`.

## 3. Pendientes conocidos

| # | Pendiente | Cuándo |
|---|---|---|
| 1 | Si se **anula una membresía** o se **desactiva una sede**, las reservas futuras no se cancelan solas (hoy lo hace el personal) | Etapa 9 (administración) |
| 2 | Contacto entre instructor y miembro para acordar el pago: hoy solo alias y nombre (los datos privados no se comparten). Opciones: mensajería en la app o compartir el teléfono con autorización expresa | Decidir con el gimnasio |
| 3 | ¿La Ticketera descuenta una entrada al reservar o asistir a una clase? Hoy las reservas no consumen entradas | Decidir con el gimnasio |
| 4 | Lista de espera cuando una clase se llena | Mejora posterior |
| 5 | Avisos (clase cancelada, reserva confirmada, recordatorios, solicitud vencida) | Etapa 10 |
| 6 | Responsabilidad del gimnasio frente a instructores externos (acuerdos, seguros, datos personales) | El gimnasio, con asesoría legal, antes de instructores reales |
| 7 | Sin límite diario de franjas por instructor (acotado por la ventana de 60 días y la regla de no cruzarse) | Revisar si se ve abuso |
| 8 | Pendientes de etapas anteriores (HTTPS, CORS, 2FA para administradores, conservación de datos, etc.) | Ver revisiones de las etapas 6, 7 y 8 |
