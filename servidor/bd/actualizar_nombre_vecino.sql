-- ==============================================================
-- Quita usuario.nombre_vecino (columna calculada con índice único).
-- El PHP comprueba ahora directamente usuario.nombre de los vecinos.
-- Aplicar DESPUÉS de subir el PHP nuevo. Se puede repetir sin problema.
-- ==============================================================
ALTER TABLE usuario DROP INDEX IF EXISTS usuario_nombre_vecino;
ALTER TABLE usuario DROP COLUMN IF EXISTS nombre_vecino;
