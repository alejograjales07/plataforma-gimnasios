-- =====================================================================
-- V1: configuracion del gimnasio y sedes (Diseno 01)
-- Regla: una migracion aplicada NUNCA se modifica. Los cambios van en
-- una migracion nueva (V2, V3...).
-- =====================================================================

-- Configuracion del gimnasio de esta instalacion (un unico registro).
CREATE TABLE gym_settings (
    id             smallint     PRIMARY KEY DEFAULT 1,
    name           varchar(120) NOT NULL,
    legal_name     varchar(200),
    tax_id         varchar(30),
    timezone       varchar(50)  NOT NULL DEFAULT 'America/Bogota',
    country_code   char(2)      NOT NULL DEFAULT 'CO',
    currency       char(3)      NOT NULL DEFAULT 'COP',
    contact_email  varchar(254),
    contact_phone  varchar(30),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT gym_settings_single_row     CHECK (id = 1),
    CONSTRAINT gym_settings_name_not_blank CHECK (btrim(name) <> '')
);

-- Sedes del gimnasio.
CREATE TABLE branches (
    id          uuid         PRIMARY KEY DEFAULT uuidv7(),
    name        varchar(120) NOT NULL,
    slug        varchar(60)  NOT NULL,
    address     varchar(200),
    city        varchar(80),
    phone       varchar(30),
    status      varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT branches_status_valid   CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT branches_slug_format    CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT branches_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT branches_slug_uq        UNIQUE (slug)
);

-- Nombre de sede unico sin distinguir mayusculas ("Sede Sur" = "sede sur").
CREATE UNIQUE INDEX branches_name_lower_uq ON branches (lower(name));
