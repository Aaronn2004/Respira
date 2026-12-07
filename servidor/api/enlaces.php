<?php
require_once __DIR__ . '/../logica/ConfiguracionRecuperacion.php';

/** Guardián común de las rutas de alta (legada y POST), independiente del kill switch de recuperación.
 * No confía en X-Forwarded-For. Falta de almacenamiento privado => cierre seguro.
 * No crea directorios ni lee la configuración privada de recuperación.
 */
function limitarEnlaceAlta(string $token, array $cfg, string $ip): void {
    try {
        $ruta = getenv('RESPIRA_ENLACES_LIMITES_DIR') ?: ($cfg['enlaces_limites_dir'] ?? '');
        if (!is_string($ruta) || $ruta === '') { throw new RuntimeException(); }
        $dir = ConfiguracionRecuperacion::directorioPrivado($ruta, __DIR__ . '/..');
        $limite = new LimiteRecuperacion($dir . '/enlaces-limites.json');
        $limite->exigir([
            ['enlace-ip:' . $ip, 30, 15 * 60000],
            ['enlace-token:' . Cuentas::hashToken($token), 10, 15 * 60000],
        ]);
    } catch (DemasiadasException $e) {
        throw $e;
    } catch (Throwable $e) {
        responder(503, ['error' => 'El servicio de enlaces no está disponible temporalmente.']);
    }
}
