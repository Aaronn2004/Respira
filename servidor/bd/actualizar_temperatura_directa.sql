-- Aplicar sobre la base de Respira con copia de seguridad antes de actualizar la API.
ALTER TABLE medicion ADD COLUMN IF NOT EXISTS temperatura_directa TINYINT(1) NOT NULL DEFAULT 0;
