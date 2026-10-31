-- =====================================================================
-- V3: roles, permisos, asignaciones e instructores (Diseno 02 y 03).
-- Los roles y permisos son datos del PRODUCTO (iguales en toda
-- instalacion), por eso se cargan aqui. No hay datos de ningun gimnasio.
-- =====================================================================

CREATE TABLE roles (
    code        varchar(30)  PRIMARY KEY,
    name        varchar(60)  NOT NULL,
    scope_type  varchar(10)  NOT NULL,
    rank        smallint     NOT NULL,
    CONSTRAINT roles_scope_type_valid CHECK (scope_type IN ('GLOBAL', 'BRANCH'))
);

CREATE TABLE permissions (
    code         varchar(60)  PRIMARY KEY,
    description  varchar(200) NOT NULL
);

CREATE TABLE role_permissions (
    role_code        varchar(30) NOT NULL REFERENCES roles (code),
    permission_code  varchar(60) NOT NULL REFERENCES permissions (code),
    PRIMARY KEY (role_code, permission_code)
);

CREATE TABLE user_roles (
    id          uuid         PRIMARY KEY DEFAULT uuidv7(),
    user_id     uuid         NOT NULL REFERENCES users (id),
    role_code   varchar(30)  NOT NULL REFERENCES roles (code),
    branch_id   uuid         REFERENCES branches (id),
    granted_by  uuid         REFERENCES users (id),
    granted_at  timestamptz  NOT NULL DEFAULT now(),
    revoked_by  uuid         REFERENCES users (id),
    revoked_at  timestamptz,
    CONSTRAINT user_roles_revocation_consistent CHECK (revoked_by IS NULL OR revoked_at IS NOT NULL)
);

-- Un mismo rol vigente no puede repetirse para la misma persona y sede.
-- NULLS NOT DISTINCT: tampoco se repiten los roles globales (branch_id nulo).
CREATE UNIQUE INDEX user_roles_active_uq
    ON user_roles (user_id, role_code, branch_id) NULLS NOT DISTINCT
    WHERE revoked_at IS NULL;

CREATE INDEX user_roles_user_active_idx ON user_roles (user_id) WHERE revoked_at IS NULL;

CREATE TABLE instructor_profiles (
    user_id           uuid          PRIMARY KEY REFERENCES users (id),
    instructor_type   varchar(10)   NOT NULL,
    specialties       varchar(300),
    professional_bio  varchar(1000),
    created_at        timestamptz   NOT NULL DEFAULT now(),
    updated_at        timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT instructor_type_valid CHECK (instructor_type IN ('INTERNAL', 'EXTERNAL'))
);

CREATE TABLE instructor_authorizations (
    id                  uuid          PRIMARY KEY DEFAULT uuidv7(),
    instructor_user_id  uuid          NOT NULL REFERENCES instructor_profiles (user_id),
    branch_id           uuid          NOT NULL REFERENCES branches (id),
    status              varchar(10)   NOT NULL DEFAULT 'PENDING',
    requested_at        timestamptz   NOT NULL DEFAULT now(),
    decided_by          uuid          REFERENCES users (id),
    decided_at          timestamptz,
    reason              varchar(500),
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT ia_status_valid CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'REVOKED')),
    -- Rechazar o revocar exige un motivo.
    CONSTRAINT ia_reason_required CHECK (status NOT IN ('REJECTED', 'REVOKED') OR btrim(coalesce(reason, '')) <> '')
);

-- Una sola solicitud pendiente o aprobada por instructor y sede.
CREATE UNIQUE INDEX ia_open_uq ON instructor_authorizations (instructor_user_id, branch_id)
    WHERE status IN ('PENDING', 'APPROVED');

-- ---------------------------------------------------------------------
-- Datos del producto: roles
-- ---------------------------------------------------------------------
INSERT INTO roles (code, name, scope_type, rank) VALUES
    ('MEMBER',       'Miembro',                'GLOBAL',  10),
    ('INSTRUCTOR',   'Instructor',             'BRANCH',  20),
    ('RECEPTIONIST', 'Recepcion',              'BRANCH',  30),
    ('MODERATOR',    'Moderador',              'GLOBAL',  40),
    ('BRANCH_ADMIN', 'Administrador de sede',  'BRANCH',  50),
    ('GYM_ADMIN',    'Administrador general',  'GLOBAL', 100);

-- ---------------------------------------------------------------------
-- Datos del producto: permisos (Diseno 02, seccion 3, y Diseno 03, seccion 10)
-- ---------------------------------------------------------------------
INSERT INTO permissions (code, description) VALUES
    ('profile.self.manage',            'Ver y editar su propio perfil y datos'),
    ('members.private.read',           'Ver datos privados de clientes'),
    ('members.link',                   'Vincular una cuenta con un registro del gimnasio'),
    ('memberships.manual_adjust',      'Registrar renovaciones manuales y corregir fechas'),
    ('memberships.register',           'Registrar una membresia pagada en recepcion'),
    ('checkins.register',              'Registrar ingresos e invitados'),
    ('news.publish',                   'Publicar noticias oficiales en nombre del gimnasio'),
    ('classes.manage',                 'Crear, modificar y cancelar clases grupales'),
    ('classes.attendees.read',         'Ver inscritos de una clase'),
    ('instructor.availability.manage', 'Gestionar su disponibilidad y reservas personalizadas'),
    ('instructors.authorize',          'Aprobar, rechazar o revocar instructores'),
    ('moderation.manage',              'Revisar reportes, ocultar contenido y restringir usuarios'),
    ('staff.roles.assign',             'Asignar y revocar roles de personal'),
    ('branches.manage',                'Crear y editar sedes'),
    ('plans.manage',                   'Crear y editar planes de membresia'),
    ('gym.settings.manage',            'Editar la configuracion del gimnasio'),
    ('audit.read',                     'Consultar el registro de auditoria');

-- ---------------------------------------------------------------------
-- Matriz rol -> permiso
-- ---------------------------------------------------------------------
INSERT INTO role_permissions (role_code, permission_code)
SELECT r.code, 'profile.self.manage' FROM roles r;

INSERT INTO role_permissions (role_code, permission_code)
SELECT r.role_code, p.permission_code
FROM (VALUES ('RECEPTIONIST'), ('BRANCH_ADMIN'), ('GYM_ADMIN')) AS r(role_code)
CROSS JOIN (VALUES ('members.private.read'), ('members.link'), ('memberships.manual_adjust'),
                   ('memberships.register'), ('checkins.register'), ('classes.attendees.read'))
     AS p(permission_code);

INSERT INTO role_permissions (role_code, permission_code)
SELECT r.role_code, p.permission_code
FROM (VALUES ('BRANCH_ADMIN'), ('GYM_ADMIN')) AS r(role_code)
CROSS JOIN (VALUES ('news.publish'), ('classes.manage'), ('instructors.authorize'),
                   ('staff.roles.assign')) AS p(permission_code);

INSERT INTO role_permissions (role_code, permission_code) VALUES
    ('INSTRUCTOR', 'classes.attendees.read'),
    ('INSTRUCTOR', 'instructor.availability.manage'),
    ('MODERATOR',  'moderation.manage'),
    ('GYM_ADMIN',  'moderation.manage'),
    ('GYM_ADMIN',  'branches.manage'),
    ('GYM_ADMIN',  'plans.manage'),
    ('GYM_ADMIN',  'gym.settings.manage'),
    ('GYM_ADMIN',  'audit.read');
