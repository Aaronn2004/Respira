-- Migración de MariaDB para una instalación existente. Aplicar una sola vez,
-- antes de actualizar la API, tras hacer copia de seguridad. El DDL hace
-- commit implícito. Si la instalación usa prefijo, usar aquí los nombres
-- físicos prefijados de las dos tablas, sin renombrarlas.
ALTER TABLE usuario ADD COLUMN correo_pendiente_desde DATETIME(3) NULL DEFAULT NULL;
ALTER TABLE token MODIFY COLUMN tipo ENUM('app','web','recuperar','verificar') NOT NULL;

-- Para una BD SQLite existente, aplicar solo el ADD COLUMN de arriba.
-- El esquema de pruebas ya traduce el ENUM a TEXT.
