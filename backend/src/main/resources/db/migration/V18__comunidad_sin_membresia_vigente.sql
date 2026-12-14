-- =====================================================================
-- V18: la comunidad queda abierta a los miembros vinculados aunque su
-- mensualidad este vencida (Diseno 10, seccion 9; decision 2026-12-14).
-- El gimnasio puede volver a exigir membresia vigente con este
-- interruptor, sin cambiar codigo.
-- =====================================================================

ALTER TABLE gym_settings
    ADD COLUMN community_requires_active_membership boolean NOT NULL DEFAULT false;
