# Requisitos – Clases grupales y clases personalizadas

- **Fecha:** 2026-10-24
- **Estado:** Borrador (requisitos aprobados; reglas comerciales pendientes)
- **Módulos involucrados:** `classes`, `gym-management`, `social`, `payments`,
  `notifications`, `identity`

## 1. Sección de clases

La app tendrá una sección de **Clases** con dos subsecciones:

1. **Clases grupales** (incluidas en la membresía según el plan).
2. **Clases personalizadas** (con costo adicional).

## 2. Clases grupales

Actividades como baile, aeróbicos, spinning, entrenamiento funcional u otras.

- Cada sesión tiene: sede, tipo de clase, fecha, hora, duración, instructor,
  capacidad máxima y reglas de reserva y cancelación.
- Los usuarios consultan clases y cupos disponibles, reservan y cancelan dentro
  de los plazos definidos.
- El backend impide sobrecupos mediante transacciones y control de concurrencia.
- Los administradores crean, modifican y cancelan sesiones y consultan inscritos.
- Mejora posterior: lista de espera.

### 2.1 Anuncio automático en el inicio

- Cuando se **abre una nueva clase** (un nuevo tipo de actividad o una nueva
  programación publicada), el sistema genera automáticamente una **noticia
  oficial** que aparece en la pantalla de inicio de los usuarios.
- La noticia se asocia a la(s) sede(s) correspondientes; cada usuario ve las de
  sus sedes.
- La genera el backend como consecuencia de la acción del administrador; no la
  crea la app cliente.
- Para evitar saturar el inicio, se definirá qué cambios generan noticia (por
  ejemplo, una nueva clase sí; cada sesión semanal repetida no).
- Si la clase se cancela, la noticia debe actualizarse o retirarse.

## 3. Clases personalizadas

Sesiones individuales o de grupo reducido con un instructor, con **costo adicional**.

### 3.1 Instructores

- Pueden ser **instructores del gimnasio** o **instructores externos**.
- Un instructor externo solo puede operar si el gimnasio lo **autoriza**:
  1. El instructor se registra y solicita trabajar en una o varias sedes del gimnasio.
  2. Un administrador con permiso aprueba o rechaza la solicitud.
  3. El gimnasio puede **revocar** la autorización en cualquier momento; la
     acción queda auditada.
- Un instructor puede estar autorizado en varias sedes del mismo gimnasio. Si
  trabaja también con otro gimnasio, tendrá una cuenta independiente en la
  instalación de ese gimnasio (ver ADR 0002).
- Perfil público del instructor: nombre visible, foto, especialidades, biografía,
  sedes donde atiende y tarifas. Sus datos privados no se exponen.

### 3.2 Disponibilidad y reservas

- Cada instructor publica sus **horarios disponibles** (franjas por fecha, hora y sede).
- Los usuarios navegan por los instructores, ven su disponibilidad y **reservan**
  una franja.
- El backend impide que una misma franja se reserve dos veces y que un instructor
  tenga reservas superpuestas.
- La reserva solo se **confirma** tras verificar el pago con el proveedor (o según
  la política que se defina; ver pendientes).
- Cancelación por parte del usuario o del instructor según políticas definidas,
  con notificación a la otra parte.

## 4. Reglas generales

- Todas las reglas (permisos, cupos, autorizaciones, pagos) se validan en el
  backend, nunca solo en la interfaz.
- Cada gimnasio funciona en una instalación independiente (ver ADR 0002);
  dentro de ella, clases, instructores y reservas se organizan por sede.
- Acciones administrativas (autorizar/revocar instructores, cancelar clases) quedan auditadas.

## 5. Entidades preliminares (a refinar en la Etapa 2)

- `class_types`, `class_sessions`, `reservations` (clases grupales).
- `instructors` (perfil del instructor, interno o externo).
- `instructor_authorizations` (sede, estado, aprobado por, fechas).
- `instructor_availability` (franjas publicadas).
- `personal_bookings` (reservas de clases personalizadas y su estado).
- `personal_booking_payments` (referencias al proveedor de pagos; nunca datos de tarjeta).
- Rol nuevo: **instructor**, con permisos acotados a su propia agenda.

## 6. Decisiones pendientes (resolver antes de las etapas de clases y pagos)

1. ¿Quién **cobra** la clase personalizada: el gimnasio, el instructor o la plataforma?
2. ¿El gimnasio recibe una **comisión** por clases de instructores externos?
3. Si el dinero va al instructor externo, ¿se requiere **dividir pagos**? Verificar
   qué pasarelas disponibles en Colombia lo permiten, costos e implicaciones
   legales y tributarias.
4. ¿Se exige **membresía activa** para reservar una clase personalizada?
5. Políticas de **cancelación, no asistencia y reembolso**.
6. ¿Pueden los usuarios **calificar** a los instructores? (posible mejora posterior)
7. ¿Qué sucede con las reservas futuras si se **revoca** la autorización de un instructor?
8. Qué responsabilidad asume el gimnasio frente a los instructores externos
   (acuerdos, seguros, tratamiento de datos personales).
