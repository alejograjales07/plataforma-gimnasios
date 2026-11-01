-- =====================================================================
-- V12: reportes de contenido y restricciones de usuarios (Diseno 06,
-- seccion 9). Toda accion de moderacion se audita ademas en audit_logs.
-- =====================================================================

CREATE TABLE content_reports (
    id                uuid          PRIMARY KEY DEFAULT uuidv7(),
    reporter_id       uuid          NOT NULL REFERENCES users (id),
    post_id           uuid          REFERENCES posts (id),
    comment_id        uuid          REFERENCES comments (id),
    reported_user_id  uuid          REFERENCES users (id),
    reason            varchar(20)   NOT NULL,
    details           varchar(500),
    status            varchar(10)   NOT NULL DEFAULT 'OPEN',
    resolved_by       uuid          REFERENCES users (id),
    resolved_at       timestamptz,
    resolution_note   varchar(500),
    created_at        timestamptz   NOT NULL DEFAULT now(),
    -- Se reporta una publicacion, un comentario O un usuario.
    CONSTRAINT reports_one_target CHECK (num_nonnulls(post_id, comment_id, reported_user_id) = 1),
    CONSTRAINT reports_not_self CHECK (reported_user_id IS NULL OR reported_user_id <> reporter_id),
    CONSTRAINT reports_reason_valid CHECK (reason IN ('SPAM', 'HARASSMENT', 'INAPPROPRIATE', 'OTHER')),
    CONSTRAINT reports_status_valid CHECK (status IN ('OPEN', 'RESOLVED', 'DISMISSED')),
    CONSTRAINT reports_resolution_consistent CHECK (
        (status = 'OPEN') = (resolved_at IS NULL)
        AND (resolved_at IS NULL) = (resolved_by IS NULL))
);

-- Una persona no reporta dos veces lo mismo mientras el reporte siga abierto.
CREATE UNIQUE INDEX reports_open_post_uq ON content_reports (post_id, reporter_id)
    WHERE status = 'OPEN' AND post_id IS NOT NULL;
CREATE UNIQUE INDEX reports_open_comment_uq ON content_reports (comment_id, reporter_id)
    WHERE status = 'OPEN' AND comment_id IS NOT NULL;
CREATE UNIQUE INDEX reports_open_user_uq ON content_reports (reported_user_id, reporter_id)
    WHERE status = 'OPEN' AND reported_user_id IS NOT NULL;
CREATE INDEX reports_status_idx ON content_reports (status, created_at);
CREATE INDEX reports_reporter_idx ON content_reports (reporter_id, created_at);

-- Restriccion temporal: puede leer, pero no publicar, comentar, dar
-- "me gusta" ni enviar solicitudes.
CREATE TABLE user_restrictions (
    id                uuid          PRIMARY KEY DEFAULT uuidv7(),
    user_id           uuid          NOT NULL REFERENCES users (id),
    restricted_until  timestamptz   NOT NULL,
    reason            varchar(500)  NOT NULL,
    created_by        uuid          NOT NULL REFERENCES users (id),
    created_at        timestamptz   NOT NULL DEFAULT now(),
    lifted_at         timestamptz,
    lifted_by         uuid          REFERENCES users (id),
    CONSTRAINT restrictions_reason_not_blank CHECK (btrim(reason) <> ''),
    CONSTRAINT restrictions_until_after_creation CHECK (restricted_until > created_at),
    CONSTRAINT restrictions_not_self CHECK (created_by <> user_id),
    CONSTRAINT restrictions_lift_consistent CHECK ((lifted_at IS NULL) = (lifted_by IS NULL))
);

CREATE INDEX restrictions_active_idx ON user_restrictions (user_id) WHERE lifted_at IS NULL;

-- Reportes y restricciones son historial de moderacion: no se borran.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${app_user}') THEN
        EXECUTE format('REVOKE DELETE, TRUNCATE ON content_reports, user_restrictions FROM %I', '${app_user}');
    END IF;
END
$$;
