-- =====================================================================
-- V13: clases grupales (Diseno 07, seccion 2): tipos de clase, horarios
-- semanales por sede, sesiones concretas y reservas con cupos.
-- =====================================================================

CREATE TABLE class_types (
    id           uuid          PRIMARY KEY DEFAULT uuidv7(),
    name         varchar(60)   NOT NULL,
    description  varchar(500),
    is_active    boolean       NOT NULL DEFAULT true,
    created_at   timestamptz   NOT NULL DEFAULT now(),
    updated_at   timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT class_types_name_not_blank CHECK (btrim(name) <> '')
);

CREATE UNIQUE INDEX class_types_name_lower_uq ON class_types (lower(name));

-- Horario semanal que publica el gimnasio (p. ej. Rumbaterapia, lunes 19:00, Centro).
CREATE TABLE class_schedules (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    class_type_id        uuid          NOT NULL REFERENCES class_types (id),
    branch_id            uuid          NOT NULL REFERENCES branches (id),
    instructor_user_id   uuid          REFERENCES users (id),
    day_of_week          smallint      NOT NULL,
    start_time           time          NOT NULL,
    duration_minutes     smallint      NOT NULL,
    capacity             smallint      NOT NULL,
    valid_from           date          NOT NULL,
    valid_until          date,
    status               varchar(10)   NOT NULL DEFAULT 'ACTIVE',
    cancelled_at         timestamptz,
    cancelled_by         uuid          REFERENCES users (id),
    cancellation_reason  varchar(500),
    created_by           uuid          NOT NULL REFERENCES users (id),
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    -- 1 = lunes ... 7 = domingo (ISO 8601).
    CONSTRAINT cs_day_valid CHECK (day_of_week BETWEEN 1 AND 7),
    CONSTRAINT cs_duration_valid CHECK (duration_minutes BETWEEN 15 AND 240),
    CONSTRAINT cs_capacity_valid CHECK (capacity BETWEEN 1 AND 200),
    CONSTRAINT cs_validity_ordered CHECK (valid_until IS NULL OR valid_until >= valid_from),
    CONSTRAINT cs_status_valid CHECK (status IN ('ACTIVE', 'CANCELLED')),
    CONSTRAINT cs_cancellation_consistent CHECK (
        (status = 'CANCELLED') = (cancelled_at IS NOT NULL)
        AND (cancelled_at IS NULL) = (cancellation_reason IS NULL)),
    CONSTRAINT cs_reason_not_blank CHECK (cancellation_reason IS NULL OR btrim(cancellation_reason) <> '')
);

CREATE INDEX class_schedules_branch_idx ON class_schedules (branch_id) WHERE status = 'ACTIVE';

-- Cada ocurrencia concreta de un horario. Se generan para las proximas semanas.
CREATE TABLE class_sessions (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    schedule_id          uuid          NOT NULL REFERENCES class_schedules (id),
    class_type_id        uuid          NOT NULL REFERENCES class_types (id),
    branch_id            uuid          NOT NULL REFERENCES branches (id),
    instructor_user_id   uuid          REFERENCES users (id),
    starts_at            timestamptz   NOT NULL,
    ends_at              timestamptz   NOT NULL,
    capacity             smallint      NOT NULL,
    reserved_count       smallint      NOT NULL DEFAULT 0,
    status               varchar(10)   NOT NULL DEFAULT 'SCHEDULED',
    cancelled_at         timestamptz,
    cancelled_by         uuid          REFERENCES users (id),
    cancellation_reason  varchar(500),
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT sessions_time_ordered CHECK (ends_at > starts_at),
    CONSTRAINT sessions_capacity_valid CHECK (capacity BETWEEN 1 AND 200),
    -- Nunca mas reservas que cupos: ni siquiera con dos reservas simultaneas.
    CONSTRAINT sessions_no_overbooking CHECK (reserved_count BETWEEN 0 AND capacity),
    CONSTRAINT sessions_status_valid CHECK (status IN ('SCHEDULED', 'CANCELLED')),
    CONSTRAINT sessions_cancellation_consistent CHECK (
        (status = 'CANCELLED') = (cancelled_at IS NOT NULL)
        AND (cancelled_at IS NULL) = (cancellation_reason IS NULL)),
    -- Un horario no genera dos veces la misma sesion.
    CONSTRAINT sessions_schedule_start_uq UNIQUE (schedule_id, starts_at)
);

CREATE INDEX class_sessions_branch_start_idx ON class_sessions (branch_id, starts_at) WHERE status = 'SCHEDULED';

CREATE TABLE class_reservations (
    id                    uuid          PRIMARY KEY DEFAULT uuidv7(),
    session_id            uuid          NOT NULL REFERENCES class_sessions (id),
    user_id               uuid          NOT NULL REFERENCES users (id),
    status                varchar(20)   NOT NULL DEFAULT 'BOOKED',
    attendance            varchar(10),
    attendance_marked_by  uuid          REFERENCES users (id),
    attendance_marked_at  timestamptz,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    cancelled_at          timestamptz,
    CONSTRAINT reservations_status_valid CHECK (status IN ('BOOKED', 'CANCELLED_BY_MEMBER', 'CANCELLED_BY_GYM')),
    CONSTRAINT reservations_cancellation_consistent CHECK ((status = 'BOOKED') = (cancelled_at IS NULL)),
    CONSTRAINT reservations_attendance_valid CHECK (attendance IS NULL OR attendance IN ('ATTENDED', 'NO_SHOW')),
    -- Solo se marca asistencia de reservas vigentes, y siempre se registra quien y cuando.
    CONSTRAINT reservations_attendance_only_booked CHECK (attendance IS NULL OR status = 'BOOKED'),
    CONSTRAINT reservations_attendance_consistent CHECK (
        (attendance IS NULL) = (attendance_marked_at IS NULL)
        AND (attendance IS NULL) = (attendance_marked_by IS NULL))
);

-- Una reserva vigente por persona y sesion.
CREATE UNIQUE INDEX class_reservations_active_uq ON class_reservations (session_id, user_id) WHERE status = 'BOOKED';
CREATE INDEX class_reservations_user_idx ON class_reservations (user_id, status);

-- Nada de esto se borra: se cancela con motivo.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${app_user}') THEN
        EXECUTE format('REVOKE DELETE, TRUNCATE ON class_types, class_schedules, class_sessions, class_reservations FROM %I',
                       '${app_user}');
    END IF;
END
$$;
