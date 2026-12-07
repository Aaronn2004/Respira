<?php
require_once __DIR__ . '/Recuperacion.php';
require_once __DIR__ . '/ColaRecuperacion.php';
require_once __DIR__ . '/CorreoRecuperacionSmtp.php';
require_once __DIR__ . '/CorreoRecuperacionPrueba.php';

/** Configuración independiente y privada; nunca usa Host ni api/config.php. */
final class ConfiguracionRecuperacion {
    public static function directorioPrivado(string $ruta, string $publico): string {
        $real = self::fueraDePublico($ruta, $publico);
        if (!empty($_SERVER['DOCUMENT_ROOT'])) { self::fueraDePublico($real, $_SERVER['DOCUMENT_ROOT']); }
        if (!is_dir($real) || !is_readable($real) || !is_writable($real)) {
            throw new RuntimeException('Directorio privado no disponible.');
        }
        return $real;
    }

    public static function fueraDePublico(string $ruta, string $publico): string {
        foreach ([$ruta, $publico] as $path) {
            if ($path === '' || !preg_match('~^(?:[a-zA-Z]:[\\\\/]|[\\\\/])~', $path)) {
                throw new RuntimeException('Se requiere una ruta absoluta explícita.');
            }
        }
        $real = realpath($ruta);
        $raiz = realpath($publico);
        if ($real === false || $raiz === false) { throw new RuntimeException('Ruta privada no disponible.'); }
        $normalizar = function ($p) { return strtolower(str_replace('\\', '/', $p)) . '/'; };
        if (strpos($normalizar($real), $normalizar($raiz)) === 0) {
            throw new RuntimeException('La configuración y los artefactos deben estar fuera del directorio público.');
        }
        return $real;
    }

    public static function leer(): array {
        if (getenv('RESPIRA_RECUPERACION_ACTIVA') === '0') { return ['activa' => false]; }
        $ruta = getenv('RESPIRA_RECUPERACION_CONFIG') ?: '';
        if ($ruta === '') { return ['activa' => false]; }
        $publico = ($_SERVER['DOCUMENT_ROOT'] ?? '') ?: __DIR__ . '/..';
        $ruta = self::fueraDePublico($ruta, $publico);
        if (!is_file($ruta) || !is_readable($ruta)) { throw new RuntimeException('Configuración privada no disponible.'); }
        $cfg = require $ruta;
        if (!is_array($cfg)) { throw new RuntimeException('Configuración no válida.'); }
        // El kill switch no permite activar por accidente un archivo marcado como desactivado.
        if (($cfg['activa'] ?? false) !== true) { return ['activa' => false]; }
        self::fueraDePublico($ruta, $cfg['publico'] ?? '');
        return $cfg;
    }

    /** Inyección de PDO/transporte/reloj solo para tests; la API utiliza la configuración privada. */
    public static function crear(array $cfg, ?PDO $bd = null, ?callable $correo = null, ?callable $reloj = null): ?array {
        if (($cfg['activa'] ?? false) !== true) { return null; }
        if (!in_array($cfg['modo'] ?? '', ['prueba', 'smtp'], true)) { throw new RuntimeException('Modo de recuperación no válido.'); }
        $publico = $cfg['publico'] ?? '';
        foreach (['limites_dir', 'cola_dir'] as $k) {
            $cfg[$k] = self::directorioPrivado($cfg[$k] ?? '', $publico);
        }
        $url = $cfg['url'] ?? '';
        if (parse_url($url, PHP_URL_SCHEME) !== 'https') { throw new RuntimeException('La URL autorizada debe utilizar HTTPS.'); }
        $pre = $cfg['bd']['prefijo'] ?? '';
        if (!preg_match('/^[a-zA-Z0-9_]*$/D', $pre)) { throw new RuntimeException('Prefijo no válido.'); }
        if ($cfg['modo'] === 'smtp') {
            // Validar antes de aceptar trabajos; no conecta a SMTP hasta procesar la cola.
            if (!extension_loaded('openssl') || !is_file(__DIR__ . '/../vendor/autoload.php')) {
                throw new RuntimeException('Faltan dependencias SMTP.');
            }
            $smtp = new CorreoRecuperacionSmtp($cfg['smtp'] ?? []);
            $correo = $correo ?? $smtp;
        } else {
            $dir = self::directorioPrivado($cfg['prueba_dir'] ?? '', $publico);
            $correo = $correo ?? new CorreoRecuperacionPrueba($dir);
        }
        $bd = $bd ?? self::conectar($cfg);
        $cola = new ColaRecuperacion($cfg['cola_dir'], $reloj);
        $servicio = new Recuperacion($bd, new LimiteRecuperacion($cfg['limites_dir'] . '/limites.json', $reloj), $correo,
            $url, $pre, $reloj, [$cola, 'agregar']);
        return [$servicio, $cola];
    }

    private static function conectar(array $cfg): PDO {
        $c = $cfg['bd'] ?? [];
        // Solo artefactos locales de los tests automatizados. Nunca es un DSN de producción.
        if ($cfg['modo'] === 'prueba' && isset($c['dsn_prueba']) && strpos($c['dsn_prueba'], 'sqlite:') === 0) {
            $bd = new PDO($c['dsn_prueba']);
            $bd->exec('PRAGMA foreign_keys = ON');
            $bd->exec('PRAGMA busy_timeout = 5000');
            return $bd;
        }
        foreach (['host', 'bd', 'usuario', 'clave'] as $k) {
            if (!isset($c[$k]) || !is_string($c[$k]) || $c[$k] === '') { throw new RuntimeException('Configuración MariaDB incompleta.'); }
        }
        $bd = new PDO("mysql:host={$c['host']};dbname={$c['bd']};charset=utf8mb4", $c['usuario'], $c['clave'],
            [PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION]);
        $bd->exec("SET time_zone = '+00:00'");
        return $bd;
    }
}
