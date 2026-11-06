-- =====================================================================
-- V15: reglas de clases y de recepcion editables desde el panel
-- (Diseno 08, seccion 3) y permiso de indicadores (seccion 7).
-- Los valores por defecto son los que antes estaban en application.yaml.
-- =====================================================================

ALTER TABLE gym_settings
    ADD COLUMN class_booking_window_days     smallint NOT NULL DEFAULT 7,
    ADD COLUMN class_cancel_before_hours     smallint NOT NULL DEFAULT 2,
    ADD COLUMN max_active_reservations       smallint NOT NULL DEFAULT 3,
    ADD COLUMN class_sessions_ahead_weeks    smallint NOT NULL DEFAULT 2,
    ADD COLUMN personal_cancel_before_hours  smallint NOT NULL DEFAULT 12,
    ADD COLUMN instructor_slots_ahead_days   smallint NOT NULL DEFAULT 60,
    ADD COLUMN rating_window_days            smallint NOT NULL DEFAULT 30,
    ADD COLUMN expiring_soon_days            smallint NOT NULL DEFAULT 7,
    ADD CONSTRAINT gs_booking_window_range       CHECK (class_booking_window_days BETWEEN 1 AND 30),
    ADD CONSTRAINT gs_cancel_before_range        CHECK (class_cancel_before_hours BETWEEN 0 AND 72),
    ADD CONSTRAINT gs_max_active_range           CHECK (max_active_reservations BETWEEN 1 AND 20),
    ADD CONSTRAINT gs_sessions_ahead_range       CHECK (class_sessions_ahead_weeks BETWEEN 1 AND 8),
    ADD CONSTRAINT gs_personal_cancel_range      CHECK (personal_cancel_before_hours BETWEEN 0 AND 168),
    ADD CONSTRAINT gs_slots_ahead_range          CHECK (instructor_slots_ahead_days BETWEEN 7 AND 180),
    ADD CONSTRAINT gs_rating_window_range        CHECK (rating_window_days BETWEEN 1 AND 90),
    ADD CONSTRAINT gs_expiring_soon_range        CHECK (expiring_soon_days BETWEEN 1 AND 60);

-- Indicadores del gimnasio (solo conteos, sin datos de personas).
INSERT INTO permissions (code, description) VALUES
    ('reports.read', 'Ver indicadores del gimnasio o de su sede');

INSERT INTO role_permissions (role_code, permission_code) VALUES
    ('BRANCH_ADMIN', 'reports.read'),
    ('GYM_ADMIN',    'reports.read');
