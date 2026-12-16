-- =====================================================================
-- V19: registro unico de pagos (Diseno 10, seccion 3).
-- Un pago por membresia: en el gimnasio (efectivo, transferencia o
-- datafono) o en linea. Nunca se borra: si se anula la membresia, el pago
-- queda REVERSED con motivo, fecha y responsable.
-- =====================================================================

CREATE TABLE payments (
    id               uuid          PRIMARY KEY DEFAULT uuidv7(),
    membership_id    uuid          NOT NULL UNIQUE REFERENCES memberships (id),
    user_id          uuid          NOT NULL REFERENCES users (id),
    -- Sede donde se recibio el pago (en linea: la sede que eligio el miembro).
    branch_id        uuid          REFERENCES branches (id),
    channel          varchar(10)   NOT NULL,
    method           varchar(20)   NOT NULL,
    amount_cop       bigint        NOT NULL,
    -- Numero del comprobante de la transferencia o referencia de la pasarela.
    reference        varchar(100),
    -- Empleado que recibio el dinero (nulo en linea).
    received_by      uuid          REFERENCES users (id),
    paid_at          timestamptz   NOT NULL,
    status           varchar(10)   NOT NULL DEFAULT 'COMPLETED',
    reversed_at      timestamptz,
    reversed_by      uuid          REFERENCES users (id),
    reversal_reason  varchar(500),
    created_at       timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT payments_channel_valid CHECK (channel IN ('DESK', 'ONLINE')),
    CONSTRAINT payments_method_valid CHECK (method IN ('CASH', 'TRANSFER', 'CARD', 'ONLINE')),
    CONSTRAINT payments_status_valid CHECK (status IN ('COMPLETED', 'REVERSED')),
    CONSTRAINT payments_amount_positive CHECK (amount_cop >= 0),
    CONSTRAINT payments_desk_consistent CHECK (
        channel <> 'DESK'
        OR (method IN ('CASH', 'TRANSFER', 'CARD') AND received_by IS NOT NULL AND branch_id IS NOT NULL)),
    CONSTRAINT payments_online_consistent CHECK (channel <> 'ONLINE' OR (method = 'ONLINE' AND received_by IS NULL)),
    CONSTRAINT payments_transfer_has_reference CHECK (
        method <> 'TRANSFER' OR btrim(coalesce(reference, '')) <> ''),
    CONSTRAINT payments_reversal_consistent CHECK (
        (status = 'REVERSED') = (reversed_at IS NOT NULL)
        AND (reversed_at IS NULL) = (reversal_reason IS NULL))
);

-- Caja del dia: pagos de una sede en un rango de horas.
CREATE INDEX payments_branch_paid_idx ON payments (branch_id, paid_at);
CREATE INDEX payments_user_idx ON payments (user_id);

-- Los pagos no se borran: se reversan con motivo.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${app_user}') THEN
        EXECUTE format('REVOKE DELETE, TRUNCATE ON payments FROM %I', '${app_user}');
    END IF;
END
$$;
