-- =====================================================================
-- V11: amistades y bloqueos (Diseno 06, seccion 6). Entre miembros de
-- cualquier sede. Rechazar, cancelar o eliminar una amistad borra la fila.
-- =====================================================================

CREATE TABLE friendships (
    id            uuid         PRIMARY KEY DEFAULT uuidv7(),
    requester_id  uuid         NOT NULL REFERENCES users (id),
    addressee_id  uuid         NOT NULL REFERENCES users (id),
    status        varchar(10)  NOT NULL DEFAULT 'PENDING',
    created_at    timestamptz  NOT NULL DEFAULT now(),
    responded_at  timestamptz,
    CONSTRAINT friendships_not_self CHECK (requester_id <> addressee_id),
    CONSTRAINT friendships_status_valid CHECK (status IN ('PENDING', 'ACCEPTED')),
    CONSTRAINT friendships_response_consistent CHECK ((status = 'ACCEPTED') = (responded_at IS NOT NULL))
);

-- Un solo vinculo por pareja, sin importar quien lo inicio (A->B equivale a B->A).
CREATE UNIQUE INDEX friendships_pair_uq
    ON friendships (LEAST(requester_id, addressee_id), GREATEST(requester_id, addressee_id));
CREATE INDEX friendships_requester_idx ON friendships (requester_id, status);
CREATE INDEX friendships_addressee_idx ON friendships (addressee_id, status);

CREATE TABLE user_blocks (
    blocker_id  uuid         NOT NULL REFERENCES users (id),
    blocked_id  uuid         NOT NULL REFERENCES users (id),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (blocker_id, blocked_id),
    CONSTRAINT user_blocks_not_self CHECK (blocker_id <> blocked_id)
);

CREATE INDEX user_blocks_blocked_idx ON user_blocks (blocked_id);
