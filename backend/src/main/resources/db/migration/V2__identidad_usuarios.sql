-- =====================================================================
-- V2: cuentas, datos privados, perfiles y aceptacion de politica de datos
-- (Diseno 01). Una migracion aplicada NUNCA se modifica.
-- =====================================================================

-- Cuentas: solo lo necesario para autenticar. Sin datos personales sensibles.
CREATE TABLE users (
    id                     uuid         PRIMARY KEY DEFAULT uuidv7(),
    email                  varchar(254) NOT NULL,
    password_hash          varchar(255) NOT NULL,
    email_verified_at      timestamptz,
    status                 varchar(30)  NOT NULL DEFAULT 'PENDING_VERIFICATION',
    failed_login_attempts  integer      NOT NULL DEFAULT 0,
    locked_until           timestamptz,
    last_login_at          timestamptz,
    created_at             timestamptz  NOT NULL DEFAULT now(),
    updated_at             timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT users_status_valid CHECK (status IN
        ('PENDING_VERIFICATION', 'ACTIVE', 'LOCKED', 'DISABLED', 'ANONYMIZED')),
    CONSTRAINT users_email_format CHECK (email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$'),
    CONSTRAINT users_failed_attempts_non_negative CHECK (failed_login_attempts >= 0)
);

-- Correo unico sin distinguir mayusculas.
CREATE UNIQUE INDEX users_email_lower_uq ON users (lower(email));

-- Datos personales: tabla separada para restringir su acceso.
CREATE TABLE user_private_data (
    user_id          uuid         PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    first_names      varchar(100) NOT NULL,
    last_names       varchar(100) NOT NULL,
    document_type    varchar(10)  NOT NULL,
    document_number  varchar(30)  NOT NULL,
    birth_date       date         NOT NULL,
    phone            varchar(16),
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT upd_document_type_valid CHECK (document_type IN ('CC', 'CE', 'PA', 'PPT')),
    CONSTRAINT upd_document_number_format CHECK (document_number ~ '^[A-Za-z0-9]{3,30}$'),
    CONSTRAINT upd_first_names_not_blank CHECK (btrim(first_names) <> ''),
    CONSTRAINT upd_last_names_not_blank CHECK (btrim(last_names) <> ''),
    CONSTRAINT upd_birth_date_reasonable CHECK (birth_date > DATE '1900-01-01'),
    -- Formato internacional E.164: + seguido de 7 a 15 digitos.
    CONSTRAINT upd_phone_e164 CHECK (phone IS NULL OR phone ~ '^\+[1-9][0-9]{6,14}$'),
    CONSTRAINT upd_document_uq UNIQUE (document_type, document_number)
);

-- Perfil visible para otros miembros.
CREATE TABLE profiles (
    user_id     uuid         PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    alias       varchar(30)  NOT NULL,
    photo_key   varchar(300),
    bio         varchar(300),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    -- Solo minusculas, numeros, "_" y "."; por eso basta un UNIQUE normal.
    CONSTRAINT profiles_alias_format CHECK (alias ~ '^[a-z0-9_.]{3,30}$'),
    CONSTRAINT profiles_alias_uq UNIQUE (alias)
);

-- Historial de aceptaciones de la politica de tratamiento de datos (Ley 1581).
CREATE TABLE data_policy_acceptances (
    id              uuid         PRIMARY KEY DEFAULT uuidv7(),
    user_id         uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    policy_version  varchar(20)  NOT NULL,
    accepted_at     timestamptz  NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT dpa_policy_version_not_blank CHECK (btrim(policy_version) <> '')
);

CREATE INDEX dpa_user_idx ON data_policy_acceptances (user_id);
