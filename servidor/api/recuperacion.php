<?php
require_once __DIR__ . '/../logica/Recuperacion.php';
require_once __DIR__ . '/../logica/ConfiguracionRecuperacion.php';

/** Compatibilidad con los tests locales de Fase 2; no usa el fallback mail(). */
function recuperacionDePrueba(): ?Recuperacion {
    $dsn = getenv('RESPIRA_DSN') ?: '';
    $directorio = getenv('RESPIRA_RECUPERACION_PRUEBA_DIR') ?: '';
    if (getenv('RESPIRA_RECUPERACION_MODO') !== 'prueba'
        || strpos($dsn, 'sqlite:') !== 0
        || !in_array($_SERVER['REMOTE_ADDR'] ?? '', ['127.0.0.1', '::1'], true)) {
        return null;
    }
    $dir = realpath($directorio);
    $web = realpath($_SERVER['DOCUMENT_ROOT'] ?? __DIR__ . '/..');
    if (!$dir || !$web || !is_dir($dir) || !is_writable($dir)) {
        throw new RuntimeException('Directorio privado de pruebas no disponible.');
    }
    $normalizar = function ($p) { return strtolower(str_replace('\\', '/', $p)) . '/'; };
    if (strpos($normalizar($dir), $normalizar($web)) === 0) {
        throw new RuntimeException('Los mensajes de prueba deben estar fuera del document root.');
    }
    $bd = new PDO($dsn);
    $bd->exec('PRAGMA foreign_keys = ON');
    $bd->exec('PRAGMA busy_timeout = 5000');
    $correo = new CorreoRecuperacionPrueba($dir);
    return new Recuperacion($bd, new LimiteRecuperacion($dir . '/limites.json'), $correo,
        getenv('RESPIRA_RECUPERACION_URL') ?: '', getenv('RESPIRA_PREFIJO') ?: '');
}

function atenderRecuperacion(string $ruta, string $metodo): void {
    if (!in_array($ruta, ['/recuperaciones', '/recuperaciones/validar', '/recuperaciones/restablecer'], true)) {
        responder(404, ['error' => 'Ruta de recuperación desconocida.']);
    }
    if ($metodo !== 'POST') {
        header('Allow: POST');
        responder(405, ['error' => 'Utiliza POST con un cuerpo JSON.']);
    }
    try {
        if (getenv('RESPIRA_RECUPERACION_ACTIVA') === '0') {
            $servicio = null;
        } else {
            // Configuración privada (variable de entorno) o bloque 'recuperacion' de api/config.php.
            $componentes = ConfiguracionRecuperacion::crear(ConfiguracionRecuperacion::leer());
            $servicio = $componentes[0] ?? null;
            if (!$servicio && !getenv('RESPIRA_RECUPERACION_CONFIG')) { $servicio = recuperacionDePrueba(); }
        }
    } catch (Throwable $e) {
        // Mismo 503 para todos los correos; no exponer errores de configuración.
        $servicio = null;
    }
    if (!$servicio) {
        responder(503, ['error' => 'La recuperación todavía no está disponible.']);
    }
    $c = cuerpo();
    // No convertir arrays/objetos en texto (avisos PHP podrían contaminar la respuesta).
    foreach ($c as $valor) {
        if (!is_string($valor)) {
            throw new DatosNoValidosException('Los campos deben ser texto.');
        }
    }
    // REMOTE_ADDR, nunca X-Forwarded-For suministrado por el cliente.
    $ip = $_SERVER['REMOTE_ADDR'] ?? 'desconocida';
    if ($ruta === '/recuperaciones') {
        $respuesta = $servicio->solicitar($c['email'] ?? '', $ip);
        // Envío inmediato: PHP-FPM cierra antes la respuesta 202, así que el tiempo de
        // respuesta es igual exista o no la cuenta. Sin FPM lo envía la tarea programada.
        if (isset($componentes[1]) && function_exists('fastcgi_finish_request')) {
            $cola = $componentes[1];
            register_shutdown_function(static function () use ($cola, $servicio) {
                fastcgi_finish_request();
                try { $cola->procesar([$servicio, 'procesarSolicitud']); } catch (Throwable $e) { }
            });
        }
        responder(202, $respuesta);
    }
    if ($ruta === '/recuperaciones/validar') {
        responder(200, $servicio->validar($c['token'] ?? '', $ip));
    }
    responder(200, $servicio->restablecer($c['token'] ?? '', $c['clave'] ?? '', $c['confirmacion'] ?? '', $ip));
}
