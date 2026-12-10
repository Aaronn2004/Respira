<?php
// Solo CLI/planificador. No crear una URL pública que ejecute este worker.
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }
ini_set('display_errors', '0');
ini_set('zend.exception_ignore_args', '1');
require_once __DIR__ . '/../logica/ConfiguracionRecuperacion.php';
try {
    $componentes = ConfiguracionRecuperacion::crear(ConfiguracionRecuperacion::leer());
    if ($componentes === null) { echo "Recuperación desactivada.\n"; exit(0); }
    [$servicio, $cola] = $componentes;
    $resultado = $cola->procesar([$servicio, 'procesarSolicitud']);
    // Solo contadores operativos; nunca destinatarios, enlaces, excepciones de transporte o tokens.
    echo json_encode($resultado) . "\n";
    exit($resultado['fallos'] > 0 ? 1 : 0);
} catch (Throwable $e) {
    fwrite(STDERR, "No se pudo procesar la recuperación. Revisa la configuración y los permisos privados.\n");
    exit(1);
}
