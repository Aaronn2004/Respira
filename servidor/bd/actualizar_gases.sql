-- ==============================================================
-- Fichero:     actualizar_gases.sql
-- Descripción: Añade los gases simulados NO2, SO2 y CO (historias GAS-01..05).
--              Solo amplía el tipo de medición: no borra ni cambia datos.
--              Repetible. Ejecutar en phpMyAdmin de Plesk una vez.
--              Los gases no tienen sensor: solo los genera Simulador.php
--              (origen 'simulado'). Las alertas siguen siendo o3/temp/ruido.
-- ==============================================================
SET NAMES utf8mb4;

ALTER TABLE medicion MODIFY tipo ENUM('o3','temp','ruido','no2','so2','co') NOT NULL
  COMMENT 'no2, so2 y co solo simulados';
ALTER TABLE medicion MODIFY valor DOUBLE NOT NULL
  COMMENT 'o3 en ppm, temp en grados C, ruido en dB, no2 y so2 en ug/m3, co en mg/m3';
