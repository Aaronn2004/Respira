-- ==============================================================
-- Fichero:     actualizar_puntos_minuto.sql
-- Descripción: Mapa de puntos por minuto (11/12/2026).
--              - medicion.zona_id admite NULL: se guardan también las
--                mediciones de la calle cerca de las zonas.
--              - nodo.fin_recorrido: cuándo la app pulsó «Terminar».
--              No borra ni cambia datos. Repetible.
-- ==============================================================
SET NAMES utf8mb4;

ALTER TABLE medicion MODIFY zona_id VARCHAR(32) NULL
  COMMENT 'la calcula el servidor (en que area cae el punto). NULL: calle cerca de las zonas';
ALTER TABLE nodo ADD COLUMN IF NOT EXISTS fin_recorrido DATETIME(3) NULL
  COMMENT 'UTC: cuando la app pulso Terminar; desde entonces su recorrido sale en el mapa' AFTER incidencia;
