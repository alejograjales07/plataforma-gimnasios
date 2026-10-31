-- =====================================================================
-- V7: vinculacion presencial de cuentas (Diseno 03, seccion 8).
-- Una cuenta SIN fila en esta tabla esta pendiente de vinculacion.
-- La fila se crea cuando recepcion revisa el documento fisico y decide.
-- Nunca se vincula automaticamente por coincidencia de cedula.
-- =====================================================================

CREATE TABLE member_verifications (
    user_id             uuid          PRIMARY KEY REFERENCES users (id),
    status              varchar(15)   NOT NULL,
    -- Identificador del cliente en el software actual del gimnasio, si existe.
    external_client_id  varchar(60),
    reviewed_by         uuid          NOT NULL REFERENCES users (id),
    reviewed_at         timestamptz   NOT NULL,
    review_branch_id    uuid          NOT NULL REFERENCES branches (id),
    notes               varchar(500),
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT mv_status_valid CHECK (status IN ('VERIFIED', 'REJECTED')),
    -- Un rechazo siempre explica el motivo.
    CONSTRAINT mv_rejection_has_notes CHECK (status <> 'REJECTED' OR btrim(coalesce(notes, '')) <> ''),
    -- Nadie revisa su propia cuenta.
    CONSTRAINT mv_not_self_reviewed CHECK (reviewed_by <> user_id),
    CONSTRAINT mv_external_client_id_uq UNIQUE (external_client_id)
);

-- Las decisiones se corrigen (con auditoria), no se borran.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${app_user}') THEN
        EXECUTE format('REVOKE DELETE, TRUNCATE ON member_verifications FROM %I', '${app_user}');
    END IF;
END
$$;
