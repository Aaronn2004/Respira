<?php
/** Procesos de prueba sin shell, portables a Windows. No lee la configuración de la aplicación. */
function comandoPHPPrueba(): array {
    $cmd = [PHP_BINARY];
    if (php_ini_loaded_file() === false) {
        $cmd = array_merge($cmd, ['-n', '-d', 'extension_dir=' . ini_get('extension_dir')]);
        if (PHP_OS_FAMILY !== 'Windows') {
            $cmd = array_merge($cmd, ['-d', 'extension=pdo']);
        }
        $cmd = array_merge($cmd, ['-d', 'extension=pdo_sqlite', '-d', 'extension=mbstring', '-d', 'extension=openssl']);
        if (extension_loaded('pdo_mysql')) { $cmd = array_merge($cmd, ['-d', 'extension=pdo_mysql']); }
    }
    return array_merge($cmd, ['-d', 'zend.exception_ignore_args=1']);
}

function iniciarServidorPrueba(string $dsn, array $extras = []): array {
    if (strpos($dsn, 'sqlite:') !== 0) {
        throw new RuntimeException('Este servidor de pruebas solo admite SQLite aislado.');
    }
    $socket = stream_socket_server('tcp://127.0.0.1:0', $errno, $error);
    if (!$socket) {
        throw new RuntimeException('No se pudo reservar un puerto local.');
    }
    $direccion = stream_socket_get_name($socket, false);
    fclose($socket);
    $cmd = array_merge(comandoPHPPrueba(), ['-S', $direccion, '-t', realpath(__DIR__ . '/..')]);
    $nulo = PHP_OS_FAMILY === 'Windows' ? 'NUL' : '/dev/null';
    // Fuerza aislamiento incluso si el entorno del desarrollador tiene variables de producción.
    $env = array_merge(getenv(), ['RESPIRA_DSN' => $dsn, 'RESPIRA_PREFIJO' => '', 'RESPIRA_SIMULACION' => '0',
        'RESPIRA_RECUPERACION_MODO' => '', 'RESPIRA_RECUPERACION_CONFIG' => '', 'RESPIRA_RECUPERACION_ACTIVA' => '',
        'RESPIRA_CORREO_ARCHIVO' => $nulo, 'RESPIRA_ENLACES_LIMITES_DIR' => directorioRecuperacionPrueba()], $extras);
    $proceso = proc_open($cmd, [0 => ['pipe', 'r'], 1 => ['file', $nulo, 'w'], 2 => ['file', $nulo, 'w']], $pipes, null, $env);
    if (!is_resource($proceso)) {
        throw new RuntimeException('No se pudo iniciar PHP local.');
    }
    fclose($pipes[0]);
    for ($i = 0; $i < 100; $i++) {
        $socket = @stream_socket_client('tcp://' . $direccion, $errno, $error, 0.1);
        if ($socket) {
            fclose($socket);
            return [$proceso, 'http://' . $direccion . '/api/index.php'];
        }
        usleep(20000);
    }
    proc_terminate($proceso);
    proc_close($proceso);
    throw new RuntimeException('PHP local no respondió.');
}

function directorioRecuperacionPrueba(): string {
    $dir = sys_get_temp_dir() . '/respira-recuperacion-' . bin2hex(random_bytes(12));
    if (!mkdir($dir, 0700)) {
        throw new RuntimeException('No se pudo preparar el directorio aislado.');
    }
    // Solo los artefactos directos de este directorio creado por esta ejecución.
    register_shutdown_function(function () use ($dir) {
        foreach (glob($dir . '/*') as $f) {
            if (is_file($f)) {
                @unlink($f);
            }
        }
        @rmdir($dir);
    });
    return $dir;
}
