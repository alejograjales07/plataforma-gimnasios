-- =====================================================================
-- V10: publicaciones de miembros, comentarios y "me gusta" (Diseno 06,
-- secciones 4 y 5). Solo texto. Borrar es logico: el texto se conserva
-- para atender reportes.
-- =====================================================================

CREATE TABLE posts (
    id             uuid           PRIMARY KEY DEFAULT uuidv7(),
    author_id      uuid           NOT NULL REFERENCES users (id),
    body           varchar(1000)  NOT NULL,
    status         varchar(25)    NOT NULL DEFAULT 'VISIBLE',
    edited_at      timestamptz,
    hidden_at      timestamptz,
    hidden_by      uuid           REFERENCES users (id),
    hidden_reason  varchar(500),
    deleted_at     timestamptz,
    created_at     timestamptz    NOT NULL DEFAULT now(),
    updated_at     timestamptz    NOT NULL DEFAULT now(),
    CONSTRAINT posts_body_not_blank CHECK (btrim(body) <> ''),
    CONSTRAINT posts_status_valid CHECK (status IN ('VISIBLE', 'HIDDEN_BY_MODERATION', 'DELETED_BY_AUTHOR')),
    -- hidden_by es nulo si la oculto el sistema (3 reportes).
    CONSTRAINT posts_hidden_consistent CHECK (
        status <> 'HIDDEN_BY_MODERATION' OR (hidden_at IS NOT NULL AND hidden_reason IS NOT NULL)),
    CONSTRAINT posts_deleted_consistent CHECK (status <> 'DELETED_BY_AUTHOR' OR deleted_at IS NOT NULL)
);

-- Muro y limite diario: publicaciones de un autor por fecha.
CREATE INDEX posts_author_created_idx ON posts (author_id, created_at DESC);

CREATE TABLE comments (
    id             uuid          PRIMARY KEY DEFAULT uuidv7(),
    post_id        uuid          REFERENCES posts (id),
    news_id        uuid          REFERENCES news_posts (id),
    author_id      uuid          NOT NULL REFERENCES users (id),
    body           varchar(500)  NOT NULL,
    status         varchar(25)   NOT NULL DEFAULT 'VISIBLE',
    hidden_at      timestamptz,
    hidden_by      uuid          REFERENCES users (id),
    hidden_reason  varchar(500),
    deleted_at     timestamptz,
    created_at     timestamptz   NOT NULL DEFAULT now(),
    updated_at     timestamptz   NOT NULL DEFAULT now(),
    -- Un comentario pertenece a una publicacion O a una noticia, nunca a ambas.
    CONSTRAINT comments_one_target CHECK (num_nonnulls(post_id, news_id) = 1),
    CONSTRAINT comments_body_not_blank CHECK (btrim(body) <> ''),
    CONSTRAINT comments_status_valid CHECK (status IN ('VISIBLE', 'HIDDEN_BY_MODERATION', 'DELETED_BY_AUTHOR')),
    CONSTRAINT comments_hidden_consistent CHECK (
        status <> 'HIDDEN_BY_MODERATION' OR (hidden_at IS NOT NULL AND hidden_reason IS NOT NULL)),
    CONSTRAINT comments_deleted_consistent CHECK (status <> 'DELETED_BY_AUTHOR' OR deleted_at IS NOT NULL)
);

CREATE INDEX comments_post_idx ON comments (post_id, created_at) WHERE post_id IS NOT NULL;
CREATE INDEX comments_news_idx ON comments (news_id, created_at) WHERE news_id IS NOT NULL;
CREATE INDEX comments_author_created_idx ON comments (author_id, created_at);

-- "Me gusta" (una sola reaccion; las apps la muestran como mancuerna).
-- Quitarlo borra la fila: no es informacion que haga falta conservar.
CREATE TABLE likes (
    id          uuid         PRIMARY KEY DEFAULT uuidv7(),
    user_id     uuid         NOT NULL REFERENCES users (id),
    post_id     uuid         REFERENCES posts (id),
    news_id     uuid         REFERENCES news_posts (id),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT likes_one_target CHECK (num_nonnulls(post_id, news_id) = 1)
);

-- Un solo "me gusta" por persona y contenido.
CREATE UNIQUE INDEX likes_post_user_uq ON likes (post_id, user_id) WHERE post_id IS NOT NULL;
CREATE UNIQUE INDEX likes_news_user_uq ON likes (news_id, user_id) WHERE news_id IS NOT NULL;

-- Publicaciones y comentarios no se borran fisicamente (borrado logico).
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${app_user}') THEN
        EXECUTE format('REVOKE DELETE, TRUNCATE ON posts, comments FROM %I', '${app_user}');
    END IF;
END
$$;
