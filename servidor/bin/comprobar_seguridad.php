<?php
/** Preflight sin BD, SMTP ni lectura de configuración privada. No publicar como endpoint. */
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }
require_once __DIR__ . '/../logica/ConfiguracionRecuperacion.php';
$opciones = getopt('', ['publico:', 'limites:', 'cola:']);
try {
    if (PHP_VERSION_ID < 80200) { throw new RuntimeException('Se requiere PHP 8.2 o posterior.'); }
    foreach (['pdo_mysql', 'openssl', 'mbstring'] as $extension) {
        if (!extension_loaded($extension)) { throw new RuntimeException('Falta extensión: ' . $extension); }
    }
    require_once __DIR__ . '/../vendor/autoload.php';
    $rutas = ['limites' => $opciones['limites'] ?? ''];
    if (isset($opciones['cola'])) { $rutas['cola'] = $opciones['cola']; }
    foreach ($rutas as $ruta) {
        $dir = ConfiguracionRecuperacion::directorioPrivado($ruta, $opciones['publico'] ?? '');
        // Prueba efectiva con el usuario CLI: archivo único, sin tocar colas/contadores existentes.
        $prueba = $dir . '/preflight-' . bin2hex(random_bytes(12));
        $f = @fopen($prueba, 'x+b');
        if (!$f) { throw new RuntimeException('No se puede escribir en el directorio privado.'); }
        try {
            @chmod($prueba, 0600);
            if (!flock($f, LOCK_EX | LOCK_NB) || fwrite($f, 'qa') !== 2 || !fflush($f)) {
                throw new RuntimeException('Fallo de escritura/bloqueo privado.');
            }
            rewind($f);
            if (stream_get_contents($f) !== 'qa') { throw new RuntimeException('Fallo de lectura privada.'); }
        } finally { flock($f, LOCK_UN); fclose($f); unlink($prueba); }
    }
    echo json_encode(['ok' => true, 'php' => PHP_VERSION, 'phpmailer' => \PHPMailer\PHPMailer\PHPMailer::VERSION,
        'directorios' => array_keys($rutas), 'bd_smtp_web_verificados' => false], JSON_UNESCAPED_UNICODE) . "\n";
} catch (Throwable $e) {
    // No publicar rutas, DSN ni mensajes arbitrarios de bibliotecas.
    fwrite(STDERR, "Preflight fallido: revisar dependencias y directorios con el usuario de despliegue.\n");
    exit(1);
}
