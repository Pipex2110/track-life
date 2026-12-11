-- Life Track 0.21.0-dev — PostgreSQL
-- Los timestamps en milisegundos (epoch) superan 2^31 y NO caben en INTEGER.
-- Bases creadas con versiones <= 0.20.0-dev tienen estas columnas como INTEGER:
-- los resúmenes de viaje y los puntos de ruta fallaban al guardarse.
-- Es idempotente: se puede ejecutar más de una vez. Haz un respaldo antes (pg_dump).
BEGIN;
ALTER TABLE trip_summaries    ALTER COLUMN start_time_ms    TYPE BIGINT;
ALTER TABLE trip_summaries    ALTER COLUMN end_time_ms      TYPE BIGINT;
ALTER TABLE trip_route_points ALTER COLUMN recorded_at_ms   TYPE BIGINT;
COMMIT;
