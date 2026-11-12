-- =====================================================================
-- V17: notificaciones (Diseno 09).
-- - notifications: bandeja de cada persona dentro de la app.
-- - notification_deliveries: bandeja de salida por canal (hoy, correo).
-- - notification_preferences: correo encendido o apagado por grupo; la
--   fecha de cada cambio es el registro de consentimiento.
-- - gym_settings: reglas de recordatorios y conservacion.
-- =====================================================================

ALTER TABLE gym_settings
    ADD COLUMN membership_reminder_first_days   smallint NOT NULL DEFAULT 3,
    ADD COLUMN membership_reminder_second_days  smallint NOT NULL DEFAULT 1,
    ADD COLUMN class_reminder_hours             smallint NOT NULL DEFAULT 2,
    ADD COLUMN notification_retention_days      smallint NOT NULL DEFAULT 90,
    ADD CONSTRAINT gs_reminder_first_range   CHECK (membership_reminder_first_days BETWEEN 1 AND 30),
    ADD CONSTRAINT gs_reminder_second_range  CHECK (membership_reminder_second_days BETWEEN 0 AND 30),
    ADD CONSTRAINT gs_reminder_order         CHECK (membership_reminder_second_days < membership_reminder_first_days),
    ADD CONSTRAINT gs_class_reminder_range   CHECK (class_reminder_hours BETWEEN 0 AND 24),
    ADD CONSTRAINT gs_retention_range        CHECK (notification_retention_days BETWEEN 30 AND 365);

CREATE TABLE notifications (
    id          uuid          PRIMARY KEY DEFAULT uuidv7(),
    user_id     uuid          NOT NULL REFERENCES users (id),
    category    varchar(30)   NOT NULL,
    type        varchar(60)   NOT NULL,
    title       varchar(120)  NOT NULL,
    body        varchar(1000) NOT NULL,
    -- Identificadores para que la app abra la pantalla correcta. Nunca datos privados.
    data        jsonb         NOT NULL DEFAULT '{}'::jsonb,
    -- Evita duplicados de los avisos automaticos (por ejemplo, un recordatorio).
    dedup_key   varchar(200),
    created_at  timestamptz   NOT NULL DEFAULT now(),
    read_at     timestamptz,
    CONSTRAINT notifications_category_valid CHECK (category IN
        ('MEMBERSHIP', 'CLASS_CHANGES', 'CLASS_REMINDERS', 'INSTRUCTOR', 'COMMUNITY')),
    CONSTRAINT notifications_title_not_blank CHECK (length(btrim(title)) > 0),
    CONSTRAINT notifications_body_not_blank  CHECK (length(btrim(body)) > 0),
    CONSTRAINT notifications_data_object     CHECK (jsonb_typeof(data) = 'object')
);

CREATE UNIQUE INDEX notifications_dedup_key_uq ON notifications (dedup_key);
CREATE INDEX notifications_user_recent_idx ON notifications (user_id, created_at DESC, id DESC);
CREATE INDEX notifications_user_unread_idx ON notifications (user_id) WHERE read_at IS NULL;
CREATE INDEX notifications_created_idx ON notifications (created_at);

CREATE TABLE notification_deliveries (
    id               uuid          PRIMARY KEY DEFAULT uuidv7(),
    notification_id  uuid          NOT NULL REFERENCES notifications (id) ON DELETE CASCADE,
    channel          varchar(20)   NOT NULL,
    status           varchar(20)   NOT NULL DEFAULT 'PENDING',
    attempts         smallint      NOT NULL DEFAULT 0,
    next_attempt_at  timestamptz,
    -- Solo el tipo de error, nunca el mensaje completo (podria traer el correo).
    last_error       varchar(100),
    sent_at          timestamptz,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT deliveries_channel_valid  CHECK (channel IN ('EMAIL')),
    CONSTRAINT deliveries_status_valid   CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'SKIPPED')),
    CONSTRAINT deliveries_attempts_range CHECK (attempts BETWEEN 0 AND 20),
    CONSTRAINT deliveries_pending_has_time CHECK (status <> 'PENDING' OR next_attempt_at IS NOT NULL),
    CONSTRAINT deliveries_sent_has_time  CHECK (status <> 'SENT' OR sent_at IS NOT NULL),
    CONSTRAINT deliveries_one_per_channel UNIQUE (notification_id, channel)
);

CREATE INDEX deliveries_pending_idx ON notification_deliveries (next_attempt_at) WHERE status = 'PENDING';

CREATE TABLE notification_preferences (
    user_id        uuid         NOT NULL REFERENCES users (id),
    category       varchar(30)  NOT NULL,
    email_enabled  boolean      NOT NULL,
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, category),
    CONSTRAINT preferences_category_valid CHECK (category IN
        ('MEMBERSHIP', 'CLASS_CHANGES', 'CLASS_REMINDERS', 'INSTRUCTOR', 'COMMUNITY'))
);
