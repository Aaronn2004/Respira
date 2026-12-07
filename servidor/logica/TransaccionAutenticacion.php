<?php
/** Serializa login y recuperación por usuario. No contiene reglas de negocio. */
final class TransaccionAutenticacion {
    public static function bloqueo(PDO $bd): string {
        return $bd->getAttribute(PDO::ATTR_DRIVER_NAME) === 'mysql' ? ' FOR UPDATE' : '';
    }

    public static function ejecutar(PDO $bd, callable $operacion) {
        // Estas operaciones necesitan controlar su commit y el orden de los bloqueos.
        if ($bd->inTransaction()) {
            throw new LogicException('La autenticación requiere una transacción independiente.');
        }
        $sqlite = $bd->getAttribute(PDO::ATTR_DRIVER_NAME) === 'sqlite';
        if ($sqlite) {
            $bd->exec('BEGIN IMMEDIATE');
        } else {
            $bd->beginTransaction();
        }
        try {
            $resultado = $operacion();
            $sqlite ? $bd->exec('COMMIT') : $bd->commit();
            return $resultado;
        } catch (Throwable $e) {
            $sqlite ? $bd->exec('ROLLBACK') : $bd->rollBack();
            throw $e;
        }
    }
}
