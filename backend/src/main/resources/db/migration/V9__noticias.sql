-- =====================================================================
-- V9: noticias oficiales del gimnasio (Diseno 06, seccion 3).
-- Siempre generales: las ven todos los miembros activos. La sede es solo
-- una etiqueta informativa (por ejemplo, la sede de una clase nueva).
-- =====================================================================

CREATE TABLE news_posts (
    id                 uuid           PRIMARY KEY DEFAULT uuidv7(),
    branch_id          uuid           REFERENCES branches (id),
    title              varchar(120)   NOT NULL,
    body               varchar(2000)  NOT NULL,
    -- MANUAL: la publico una persona. CLASS_OPENED: la genero el sistema.
    source             varchar(20)    NOT NULL DEFAULT 'MANUAL',
    source_ref         uuid,
    published_by       uuid           REFERENCES users (id),
    status             varchar(15)    NOT NULL DEFAULT 'PUBLISHED',
    withdrawn_at       timestamptz,
    withdrawn_by       uuid           REFERENCES users (id),
    withdrawal_reason  varchar(500),
    created_at         timestamptz    NOT NULL DEFAULT now(),
    updated_at         timestamptz    NOT NULL DEFAULT now(),
    CONSTRAINT news_title_not_blank CHECK (btrim(title) <> ''),
    CONSTRAINT news_body_not_blank CHECK (btrim(body) <> ''),
    CONSTRAINT news_source_valid CHECK (source IN ('MANUAL', 'CLASS_OPENED')),
    -- Las automaticas dicen que las origino; las manuales, quien las publico.
    CONSTRAINT news_source_ref_consistent CHECK ((source = 'MANUAL') = (source_ref IS NULL)),
    CONSTRAINT news_manual_has_publisher CHECK (source <> 'MANUAL' OR published_by IS NOT NULL),
    CONSTRAINT news_status_valid CHECK (status IN ('PUBLISHED', 'WITHDRAWN')),
    -- Retirar exige fecha y motivo (withdrawn_by es nulo si la retiro el sistema).
    CONSTRAINT news_withdrawal_consistent CHECK (
        (status = 'WITHDRAWN') = (withdrawn_at IS NOT NULL)
        AND (withdrawn_at IS NULL) = (withdrawal_reason IS NULL)),
    CONSTRAINT news_withdrawal_reason_not_blank CHECK (
        withdrawal_reason IS NULL OR btrim(withdrawal_reason) <> ''),
    -- Una noticia automatica por origen: nunca se duplica.
    CONSTRAINT news_source_uq UNIQUE (source, source_ref)
);

-- Inicio: noticias publicadas, de la mas reciente a la mas antigua.
CREATE INDEX news_published_idx ON news_posts (created_at DESC, id DESC) WHERE status = 'PUBLISHED';
-- Limite diario de noticias por empleado.
CREATE INDEX news_publisher_idx ON news_posts (published_by, created_at);

-- Las noticias no se borran: se retiran con motivo.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${app_user}') THEN
        EXECUTE format('REVOKE DELETE, TRUNCATE ON news_posts FROM %I', '${app_user}');
    END IF;
END
$$;
