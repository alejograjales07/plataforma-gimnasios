-- =====================================================================
-- V20: compra de membresias en linea (Diseno 10, secciones 4 a 7).
-- - membership_plans.sold_online: el gimnasio decide que planes se venden
--   en linea (apagado por defecto).
-- - payment_orders: una orden por intento de compra, con el precio fijado
--   en el servidor al crearla.
-- - payment_notifications: cada confirmacion recibida de la pasarela, sea
--   valida o no (para revisar problemas). Sin datos de tarjeta ni del pagador.
-- =====================================================================

ALTER TABLE membership_plans ADD COLUMN sold_online boolean NOT NULL DEFAULT false;

CREATE TABLE payment_orders (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    user_id              uuid          NOT NULL REFERENCES users (id),
    plan_id              uuid          NOT NULL REFERENCES membership_plans (id),
    -- Sede que eligio el miembro: sera la sede de venta (y la principal si el plan es de una sede).
    branch_id            uuid          NOT NULL REFERENCES branches (id),
    plan_name_snapshot   varchar(80)   NOT NULL,
    amount_cop           bigint        NOT NULL,
    currency             char(3)       NOT NULL DEFAULT 'COP',
    gateway              varchar(20)   NOT NULL,
    status               varchar(10)   NOT NULL DEFAULT 'PENDING',
    -- Huella (SHA-256) del enlace de pago; el enlace en si nunca se guarda.
    checkout_token_hash  varchar(64)   NOT NULL,
    gateway_reference    varchar(100),
    membership_id        uuid          UNIQUE REFERENCES memberships (id),
    failure_reason       varchar(100),
    created_at           timestamptz   NOT NULL DEFAULT now(),
    expires_at           timestamptz   NOT NULL,
    completed_at         timestamptz,
    CONSTRAINT orders_amount_positive CHECK (amount_cop > 0),
    CONSTRAINT orders_gateway_valid CHECK (gateway IN ('SIMULATED', 'PAYU')),
    CONSTRAINT orders_status_valid CHECK (status IN
        ('PENDING', 'APPROVED', 'DECLINED', 'EXPIRED', 'CANCELLED', 'ERROR')),
    CONSTRAINT orders_approved_has_membership CHECK ((status = 'APPROVED') = (membership_id IS NOT NULL)),
    CONSTRAINT orders_expiry_after_creation CHECK (expires_at > created_at)
);

-- Una sola orden pendiente por persona.
CREATE UNIQUE INDEX payment_orders_one_pending_uq ON payment_orders (user_id) WHERE status = 'PENDING';
CREATE INDEX payment_orders_user_idx ON payment_orders (user_id, created_at DESC);
CREATE INDEX payment_orders_pending_expiry_idx ON payment_orders (expires_at) WHERE status = 'PENDING';

CREATE TABLE payment_notifications (
    id               uuid          PRIMARY KEY DEFAULT uuidv7(),
    order_id         uuid          REFERENCES payment_orders (id),
    gateway          varchar(20)   NOT NULL,
    transaction_id   varchar(100),
    reported_status  varchar(20),
    amount_cop       bigint,
    currency         char(3),
    signature_valid  boolean       NOT NULL,
    -- Que hizo el backend: APPROVED, DECLINED, DUPLICATE, AMOUNT_MISMATCH, UNKNOWN_ORDER, INVALID_SIGNATURE...
    outcome          varchar(30)   NOT NULL,
    received_at      timestamptz   NOT NULL DEFAULT now()
);

CREATE INDEX payment_notifications_order_idx ON payment_notifications (order_id);

-- Nada de esto se borra.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${app_user}') THEN
        EXECUTE format('REVOKE DELETE, TRUNCATE ON payment_orders, payment_notifications FROM %I', '${app_user}');
    END IF;
END
$$;
