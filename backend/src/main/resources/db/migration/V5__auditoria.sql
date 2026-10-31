-- =====================================================================
-- V5: registro de auditoria (Diseno 05, seccion 7).
-- Solo insercion: el usuario de la aplicacion NO puede modificar ni borrar.
-- =====================================================================

CREATE TABLE audit_logs (
    id             uuid         PRIMARY KEY DEFAULT uuidv7(),
    actor_user_id  uuid         REFERENCES users (id),
    action         varchar(60)  NOT NULL,
    entity_type    varchar(60)  NOT NULL,
    entity_id      uuid,
    branch_id      uuid         REFERENCES branches (id),
    before_data    jsonb,
    after_data     jsonb,
    ip_address     inet,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT audit_action_format CHECK (action ~ '^[A-Z][A-Z0-9_]*$')
);

CREATE INDEX audit_entity_idx ON audit_logs (entity_type, entity_id);
CREATE INDEX audit_actor_idx ON audit_logs (actor_user_id);
CREATE INDEX audit_created_idx ON audit_logs (created_at);

-- La auditoria solo admite INSERT y SELECT para la aplicacion.
-- Los permisos automaticos (ALTER DEFAULT PRIVILEGES) le dieron tambien
-- UPDATE y DELETE: se retiran aqui. Si el rol no existe (por ejemplo, en
-- las pruebas con Testcontainers), este bloque no hace nada.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${app_user}') THEN
        EXECUTE format('REVOKE UPDATE, DELETE, TRUNCATE ON audit_logs FROM %I', '${app_user}');
    END IF;
END
$$;
