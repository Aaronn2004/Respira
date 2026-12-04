<?php
require_once __DIR__ . '/../logica/Recuperacion.php';
require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/mini_test.php';
require_once __DIR__ . '/proceso_prueba.php';

$dir = directorioRecuperacionPrueba();
$dsn = 'sqlite:' . $dir . '/datos.sqlite';
$bd = crearBDPrueba($dsn);
crearUsuario($bd, 'U-10001', 'vecino', 'persona@example.test', 'Anterior2026!');
$cfg = ['RESPIRA_RECUPERACION_MODO' => 'prueba', 'RESPIRA_RECUPERACION_PRUEBA_DIR' => $dir,
    'RESPIRA_RECUPERACION_URL' => 'http://127.0.0.1:5500/restablecer.html'];
[$proceso, $base] = iniciarServidorPrueba($dsn, $cfg);

function peticionRecuperacion(string $ruta, array $datos = [], array $headers = [], string $metodo = 'POST'): array {
    global $base;
    $op = ['http' => ['method' => $metodo, 'ignore_errors' => true, 'timeout' => 5,
        'header' => implode("\r\n", array_merge(['Content-Type: application/json'], $headers)),
        'content' => json_encode($datos)]];
    $respuesta = file_get_contents($base . $ruta, false, stream_context_create($op));
    preg_match('/\s(\d{3})\s/', $http_response_header[0], $m);
    return [(int) $m[1], json_decode($respuesta, true)];
}

echo "RecuperacionApiTest\n";
try {
    prueba('HTTP 202 genérico, no secretos, sin simulador y URL independiente de Host', function () use ($dir, $bd) {
        $antes = (int) $bd->query('SELECT COUNT(*) FROM medicion')->fetchColumn();
        $a = peticionRecuperacion('/recuperaciones', ['email' => 'persona@example.test'], ['Host: atacante.example']);
        $b = peticionRecuperacion('/recuperaciones', ['email' => 'nadie@example.test']);
        igual([202, ['mensaje' => Recuperacion::MENSAJE]], $a);
        igual($a, $b);
        $mensajes = glob($dir . '/mensaje-*.json');
        igual(1, count($mensajes));
        $correo = json_decode(file_get_contents($mensajes[0]), true);
        cierto(strpos($correo['texto'], 'http://127.0.0.1:5500/restablecer.html#token=') !== false);
        cierto(strpos($correo['texto'], 'atacante.example') === false);
        igual($antes, (int) $bd->query('SELECT COUNT(*) FROM medicion')->fetchColumn());
    });
    prueba('HTTP validación no consume, error de clave, reset, reutilización y sesiones revocadas', function () use ($dir, $bd) {
        $correo = json_decode(file_get_contents(glob($dir . '/mensaje-*.json')[0]), true);
        preg_match('/#token=([a-f0-9]{64})/', $correo['texto'], $m);
        $token = $m[1];
        [, $login] = peticionRecuperacion('/sesiones', ['email' => 'persona@example.test', 'clave' => 'Anterior2026!']);
        igual([200, ['valido' => true]], peticionRecuperacion('/recuperaciones/validar', ['token' => $token]));
        igual([200, ['valido' => true]], peticionRecuperacion('/recuperaciones/validar', ['token' => $token]));
        [$estado, $error] = peticionRecuperacion('/recuperaciones/restablecer', ['token' => $token, 'clave' => 'corta', 'confirmacion' => 'otra']);
        igual(400, $estado);
        cierto(isset($error['errores']['clave'], $error['errores']['confirmacion']));
        $datos = ['token' => $token, 'clave' => 'NuevaSegura2027!', 'confirmacion' => 'NuevaSegura2027!'];
        igual([200, ['ok' => true]], peticionRecuperacion('/recuperaciones/restablecer', $datos));
        igual(400, peticionRecuperacion('/recuperaciones/restablecer', $datos)[0]);
        igual(400, peticionRecuperacion('/recuperaciones/validar', ['token' => $token])[0]);
        igual(401, peticionRecuperacion('/yo', [], ['X-Respira-Token: ' . $login['token']], 'GET')[0]);
        igual(401, peticionRecuperacion('/sesiones', ['email' => 'persona@example.test', 'clave' => 'Anterior2026!'])[0]);
        igual(201, peticionRecuperacion('/sesiones', ['email' => 'persona@example.test', 'clave' => 'NuevaSegura2027!'])[0]);
        // Caracterización de un riesgo EXISTENTE, no comportamiento nuevo de recuperación:
        // /mediciones admite anónimos incluso si se presenta una sesión revocada.
        $z = json_decode(file_get_contents(__DIR__ . '/zonas_prueba.json'), true)['central'];
        $medicion = ['nodo' => 'RSP-4F7K', 'tipo' => 11, 'valor' => 0.045,
            'medida_en' => time() * 1000, 'lat' => $z[0], 'lng' => $z[1]];
        [$codigo, $resultado] = peticionRecuperacion('/mediciones', ['mediciones' => [$medicion]], ['X-Respira-Token: ' . $login['token']]);
        igual(201, $codigo, 'riesgo: acepta la medición sin identidad');
        igual(1, $resultado['guardadas']);
        igual(null, $bd->query('SELECT portador_id FROM medicion')->fetchColumn());
    });
    prueba('HTTP formato, token incorrecto, métodos y rutas', function () {
        igual(400, peticionRecuperacion('/recuperaciones', ['email' => 'incorrecto'])[0]);
        igual(400, peticionRecuperacion('/recuperaciones', ['email' => ['array']])[0]);
        igual(400, peticionRecuperacion('/recuperaciones/validar', ['token' => 'incorrecto'])[0]);
        igual(405, peticionRecuperacion('/recuperaciones/validar', [], [], 'GET')[0]);
        igual(404, peticionRecuperacion('/recuperaciones/no-existe')[0]);
    });
    prueba('HTTP 429 persistente, sin confiar en X-Forwarded-For', function () {
        for ($i = 0; $i < 3; $i++) {
            igual(202, peticionRecuperacion('/recuperaciones', ['email' => 'limite@example.test'])[0]);
        }
        igual(429, peticionRecuperacion('/recuperaciones', ['email' => 'limite@example.test'], ['X-Forwarded-For: 192.0.2.1'])[0]);
    });
} finally {
    proc_terminate($proceso);
    proc_close($proceso);
}
prueba('modo prueba desactivado: 503 sin leer config privada ni crear tokens', function () use ($dsn, $bd) {
    global $base;
    [$p, $base] = iniciarServidorPrueba($dsn);
    $antes = (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn();
    try {
        igual(503, peticionRecuperacion('/recuperaciones', ['email' => 'persona@example.test'])[0]);
        igual($antes, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
    } finally { proc_terminate($p); proc_close($p); }
});
$bd = null;
resumen();
