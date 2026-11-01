-- =====================================================================
-- V6: planes de membresia (Diseno 03, secciones 2 y 9).
-- Reglas confirmadas con el gimnasio (2026-10-31):
--   * Todo plan empieza el dia de la compra (no desde el primer ingreso).
--   * Sin dias de gracia por defecto.
--   * Un plan "de 30 dias" se define con duration_unit = DAYS y valor 30;
--     un plan mensual usa MONTHS (mes calendario).
-- =====================================================================

-- Dias adicionales despues del vencimiento en los que la membresia sigue
-- activa. Imperial Gym: 0.
ALTER TABLE gym_settings
    ADD COLUMN grace_days smallint NOT NULL DEFAULT 0,
    ADD CONSTRAINT gym_settings_grace_days_range CHECK (grace_days BETWEEN 0 AND 30);

-- Productos que vende el gimnasio (Mensual, Plan Ultra, Ticketera...).
-- Los planes no se borran: se desactivan.
CREATE TABLE membership_plans (
    id                      uuid          PRIMARY KEY DEFAULT uuidv7(),
    code                    varchar(40)   NOT NULL,
    name                    varchar(80)   NOT NULL,
    description             varchar(1000),
    plan_type               varchar(15)   NOT NULL,
    duration_unit           varchar(10)   NOT NULL,
    duration_value          smallint      NOT NULL,
    visits_included         smallint,
    branch_access           varchar(20)   NOT NULL,
    includes_group_classes  boolean       NOT NULL DEFAULT false,
    price_cop               bigint        NOT NULL,
    is_active               boolean       NOT NULL DEFAULT true,
    sort_order              smallint      NOT NULL DEFAULT 0,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT mp_code_format CHECK (code ~ '^[A-Z0-9]+(_[A-Z0-9]+)*$'),
    CONSTRAINT mp_code_uq UNIQUE (code),
    CONSTRAINT mp_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT mp_plan_type_valid CHECK (plan_type IN ('TIME_BASED', 'VISIT_PACK')),
    CONSTRAINT mp_duration_valid CHECK (
        (duration_unit = 'MONTHS' AND duration_value BETWEEN 1 AND 24)
        OR (duration_unit = 'DAYS' AND duration_value BETWEEN 1 AND 366)),
    -- Solo las ticketeras (VISIT_PACK) tienen numero de entradas.
    CONSTRAINT mp_visits_consistent CHECK ((plan_type = 'VISIT_PACK') = (visits_included IS NOT NULL)),
    CONSTRAINT mp_visits_range CHECK (visits_included IS NULL OR visits_included BETWEEN 1 AND 1000),
    CONSTRAINT mp_branch_access_valid CHECK (branch_access IN ('HOME_BRANCH', 'ALL_BRANCHES', 'SELECTED_BRANCHES')),
    CONSTRAINT mp_price_non_negative CHECK (price_cop >= 0)
);

-- Nombre de plan unico sin distinguir mayusculas.
CREATE UNIQUE INDEX membership_plans_name_lower_uq ON membership_plans (lower(name));

-- Sedes incluidas en un plan con branch_access = SELECTED_BRANCHES.
-- Esta tabla si admite DELETE: editar el plan reemplaza su lista de sedes.
CREATE TABLE membership_plan_branches (
    plan_id    uuid  NOT NULL REFERENCES membership_plans (id),
    branch_id  uuid  NOT NULL REFERENCES branches (id),
    PRIMARY KEY (plan_id, branch_id)
);

CREATE INDEX mpb_branch_idx ON membership_plan_branches (branch_id);

-- Los planes no se borran (las membresias guardan referencia a ellos).
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${app_user}') THEN
        EXECUTE format('REVOKE DELETE, TRUNCATE ON membership_plans FROM %I', '${app_user}');
    END IF;
END
$$;
