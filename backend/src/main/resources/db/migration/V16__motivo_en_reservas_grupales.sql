-- =====================================================================
-- V16: motivo en las reservas grupales canceladas (Diseno 08, seccion 4).
-- Hasta ahora el motivo solo existia en la sesion (clase cancelada). Si el
-- gimnasio cancela una reserva por otra causa (por ejemplo, membresia
-- anulada), la persona debe poder ver por que.
-- =====================================================================

ALTER TABLE class_reservations
    ADD COLUMN cancellation_reason varchar(500),
    ADD CONSTRAINT reservations_reason_only_cancelled CHECK (cancellation_reason IS NULL OR status <> 'BOOKED'),
    ADD CONSTRAINT reservations_reason_not_blank CHECK (cancellation_reason IS NULL OR btrim(cancellation_reason) <> '');
