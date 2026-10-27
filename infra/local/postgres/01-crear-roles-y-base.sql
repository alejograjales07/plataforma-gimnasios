-- =====================================================================
-- 01-crear-roles-y-base.sql
-- Crea la base de datos LOCAL de desarrollo y sus dos usuarios.
--
-- Ejecutar UNA vez como superusuario "postgres":
--   psql -U postgres -h localhost -f infra\local\postgres\01-crear-roles-y-base.sql
--
-- Es idempotente: si se ejecuta de nuevo, no duplica nada.
-- NO contiene contrasenas: se asignan despues con \password (ver docs).
--
-- Usuarios:
--   gym_migrator -> dueno de la base; lo usa Flyway para crear/modificar tablas.
--   gym_app      -> lo usa la aplicacion; solo lee y escribe datos
--                   (SELECT, INSERT, UPDATE, DELETE). No puede crear ni borrar tablas.
-- =====================================================================

\set ON_ERROR_STOP on

-- 1. Usuarios (sin contrasena todavia)
SELECT 'CREATE ROLE gym_migrator LOGIN'
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'gym_migrator') \gexec

SELECT 'CREATE ROLE gym_app LOGIN'
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'gym_app') \gexec

-- 2. Base de datos, propiedad de gym_migrator (hereda UTF8 de template1)
SELECT 'CREATE DATABASE gymplatform_dev OWNER gym_migrator'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'gymplatform_dev') \gexec

-- 3. Solo nuestros dos usuarios pueden conectarse a esta base
REVOKE CONNECT, TEMPORARY ON DATABASE gymplatform_dev FROM PUBLIC;
GRANT CONNECT ON DATABASE gymplatform_dev TO gym_migrator, gym_app;

-- 4. Permisos dentro de la base
\connect gymplatform_dev

-- El esquema "public" pertenece al dueno de la base (gym_migrator).
-- Nadie mas puede crear objetos en el.
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO gym_app;

-- Toda tabla o secuencia que cree gym_migrator (via Flyway) otorgara
-- automaticamente a gym_app solo los permisos de datos.
ALTER DEFAULT PRIVILEGES FOR ROLE gym_migrator IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO gym_app;
ALTER DEFAULT PRIVILEGES FOR ROLE gym_migrator IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO gym_app;

\echo 'Listo: base gymplatform_dev y usuarios gym_migrator y gym_app configurados.'
