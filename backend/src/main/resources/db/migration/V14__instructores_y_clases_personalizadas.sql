-- =====================================================================
-- V14: instructores, franjas disponibles, reservas de clases
-- personalizadas y calificaciones (Diseno 07, secciones 3 y 4).
-- El pago se acuerda fuera de la app, directamente con el instructor.
-- =====================================================================

-- Nombre profesional que muestra el perfil del instructor (opcional).
ALTER TABLE instructor_profiles
    ADD COLUMN display_name varchar(80),
    ADD CONSTRAINT ip_display_name_not_blank CHECK (display_name IS NULL OR btrim(display_name) <> '');

-- Franjas que publica el instructor.
CREATE TABLE instructor_slots (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    instructor_user_id   uuid          NOT NULL REFERENCES instructor_profiles (user_id),
    branch_id            uuid          NOT NULL REFERENCES branches (id),
    starts_at            timestamptz   NOT NULL,
    ends_at              timestamptz   NOT NULL,
    price_cop            bigint        NOT NULL,
    status               varchar(10)   NOT NULL DEFAULT 'OPEN',
    notes                varchar(300),
    cancelled_at         timestamptz,
    cancellation_reason  varchar(500),
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    -- Entre 15 minutos y 4 horas.
    CONSTRAINT slots_duration_valid CHECK (
        ends_at - starts_at BETWEEN interval '15 minutes' AND interval '4 hours'),
    CONSTRAINT slots_price_valid CHECK (price_cop BETWEEN 0 AND 10000000),
    CONSTRAINT slots_status_valid CHECK (status IN ('OPEN', 'BOOKED', 'CANCELLED')),
    CONSTRAINT slots_cancellation_consistent CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL)),
    -- Un instructor nunca esta en dos franjas a la vez (las canceladas no cuentan).
    CONSTRAINT slots_no_overlap EXCLUDE USING gist (
        instructor_user_id WITH =,
        tstzrange(starts_at, ends_at, '[)') WITH &&
    ) WHERE (status <> 'CANCELLED')
);

CREATE INDEX instructor_slots_open_idx ON instructor_slots (branch_id, starts_at) WHERE status = 'OPEN';

CREATE TABLE personal_bookings (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    slot_id              uuid          NOT NULL REFERENCES instructor_slots (id),
    member_id            uuid          NOT NULL REFERENCES users (id),
    instructor_user_id   uuid          NOT NULL REFERENCES instructor_profiles (user_id),
    -- Tarifa al momento de reservar (referencia; el pago es directo con el instructor).
    price_cop_snapshot   bigint        NOT NULL,
    status               varchar(25)   NOT NULL DEFAULT 'REQUESTED',
    confirmed_at         timestamptz,
    outcome_at           timestamptz,
    cancelled_at         timestamptz,
    cancelled_by         uuid          REFERENCES users (id),
    cancellation_reason  varchar(500),
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pb_status_valid CHECK (status IN ('REQUESTED', 'CONFIRMED', 'COMPLETED', 'NO_SHOW',
        'CANCELLED_BY_MEMBER', 'CANCELLED_BY_INSTRUCTOR', 'CANCELLED_BY_GYM')),
    CONSTRAINT pb_not_self CHECK (member_id <> instructor_user_id),
    CONSTRAINT pb_price_non_negative CHECK (price_cop_snapshot >= 0),
    CONSTRAINT pb_confirmed_consistent CHECK (
        status NOT IN ('CONFIRMED', 'COMPLETED', 'NO_SHOW') OR confirmed_at IS NOT NULL),
    CONSTRAINT pb_outcome_consistent CHECK ((status IN ('COMPLETED', 'NO_SHOW')) = (outcome_at IS NOT NULL)),
    CONSTRAINT pb_cancellation_consistent CHECK ((status LIKE 'CANCELLED%') = (cancelled_at IS NOT NULL)),
    -- Si cancela el instructor o el gimnasio, siempre se explica por que.
    CONSTRAINT pb_cancellation_reason CHECK (
        status NOT IN ('CANCELLED_BY_INSTRUCTOR', 'CANCELLED_BY_GYM')
        OR btrim(coalesce(cancellation_reason, '')) <> '')
);

-- Una sola reserva vigente (no cancelada) por franja.
CREATE UNIQUE INDEX personal_bookings_slot_active_uq ON personal_bookings (slot_id)
    WHERE status NOT LIKE 'CANCELLED%';
CREATE INDEX personal_bookings_member_idx ON personal_bookings (member_id, created_at DESC);
CREATE INDEX personal_bookings_instructor_idx ON personal_bookings (instructor_user_id, status);

-- Calificacion de 1 a 5 mancuernas, una por clase realizada.
CREATE TABLE instructor_ratings (
    booking_id          uuid          PRIMARY KEY REFERENCES personal_bookings (id),
    member_id           uuid          NOT NULL REFERENCES users (id),
    instructor_user_id  uuid          NOT NULL REFERENCES instructor_profiles (user_id),
    score               smallint      NOT NULL,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT ratings_score_valid CHECK (score BETWEEN 1 AND 5)
);

CREATE INDEX instructor_ratings_instructor_idx ON instructor_ratings (instructor_user_id);

-- Historial: no se borra. (Tambien se protegen perfiles y autorizaciones de V3.)
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${app_user}') THEN
        EXECUTE format('REVOKE DELETE, TRUNCATE ON instructor_slots, personal_bookings, instructor_ratings, '
                       || 'instructor_profiles, instructor_authorizations FROM %I', '${app_user}');
    END IF;
END
$$;
