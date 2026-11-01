-- =====================================================================
-- V8: membresias (Diseno 03, secciones 3 y 5).
-- Cada compra o renovacion es una fila nueva. Las fechas son de
-- calendario en la zona horaria del gimnasio; end_date es inclusiva.
-- =====================================================================

-- Permite combinar "mismo usuario" (=) con "rangos que se cruzan" (&&)
-- en una restriccion de exclusion. Extension incluida en PostgreSQL y
-- marcada como confiable: el dueno de la base puede instalarla.
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE memberships (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    user_id              uuid          NOT NULL REFERENCES users (id),
    plan_id              uuid          NOT NULL REFERENCES membership_plans (id),
    -- Sede donde se vendio (recepcion). Nula en pagos en linea o importaciones.
    sold_at_branch_id    uuid          REFERENCES branches (id),
    -- Sede del cliente cuando el plan es HOME_BRANCH.
    home_branch_id       uuid          REFERENCES branches (id),
    -- Copia de las condiciones al momento de la compra: cambiar el plan
    -- despues no altera lo que el cliente ya pago.
    plan_name_snapshot   varchar(80)   NOT NULL,
    price_cop_snapshot   bigint        NOT NULL,
    plan_snapshot        jsonb         NOT NULL,
    start_date           date          NOT NULL,
    end_date             date          NOT NULL,
    visits_included      smallint,
    visits_used          smallint      NOT NULL DEFAULT 0,
    origin               varchar(15)   NOT NULL,
    payment_reference    varchar(100),
    registered_by        uuid          REFERENCES users (id),
    cancelled_at         timestamptz,
    cancelled_by         uuid          REFERENCES users (id),
    cancellation_reason  varchar(500),
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT m_dates_ordered CHECK (end_date >= start_date),
    CONSTRAINT m_price_non_negative CHECK (price_cop_snapshot >= 0),
    CONSTRAINT m_snapshot_is_object CHECK (jsonb_typeof(plan_snapshot) = 'object'),
    CONSTRAINT m_origin_valid CHECK (origin IN ('RECEPTION', 'ONLINE_PAYMENT', 'IMPORT')),
    -- Lo registrado en recepcion siempre dice donde y quien.
    CONSTRAINT m_reception_traceable CHECK (
        origin <> 'RECEPTION' OR (sold_at_branch_id IS NOT NULL AND registered_by IS NOT NULL)),
    -- Entradas: solo ticketeras; nunca se usan mas de las incluidas.
    CONSTRAINT m_visits_consistent CHECK (
        (visits_included IS NULL AND visits_used = 0)
        OR (visits_included > 0 AND visits_used BETWEEN 0 AND visits_included)),
    -- Una anulacion siempre dice cuando, quien y por que.
    CONSTRAINT m_cancellation_consistent CHECK (
        (cancelled_at IS NULL) = (cancelled_by IS NULL)
        AND (cancelled_at IS NULL) = (cancellation_reason IS NULL)),
    CONSTRAINT m_cancellation_reason_not_blank CHECK (
        cancellation_reason IS NULL OR btrim(cancellation_reason) <> ''),
    -- Defensa en profundidad: aunque el servicio ya lo valida, la base de
    -- datos impide dos membresias vigentes del mismo cliente con fechas
    -- que se crucen. Las anuladas no cuentan.
    CONSTRAINT m_no_overlap EXCLUDE USING gist (
        user_id WITH =,
        daterange(start_date, end_date, '[]') WITH &&
    ) WHERE (cancelled_at IS NULL)
);

CREATE INDEX memberships_user_start_idx ON memberships (user_id, start_date DESC);

-- Las membresias no se borran: se anulan con motivo y auditoria.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${app_user}') THEN
        EXECUTE format('REVOKE DELETE, TRUNCATE ON memberships FROM %I', '${app_user}');
    END IF;
END
$$;
