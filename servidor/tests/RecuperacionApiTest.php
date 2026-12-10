<?php
require_once __DIR__ . '/../logica/Recuperacion.php';
require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/mini_test.php';
require_once __DIR__ . '/proceso_prueba.php';

$dir = directorioRecuperacionPrueba();
$dsn = 'sqlite:' . $dir . '/datos.sqlite';
$bd = crearBDPrueba($dsn);
crearUsuario($bd, 'U-10001', 'vecino', 'persona@example.test', '12345678');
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
        $accesoAnterior = ['email' => 'persona@example.test', 'clave' => '12345678'];
        [$estado, $login] = peticionRecuperacion('/sesiones', $accesoAnterior);
        igual(201, $estado, 'la clave de una cuenta existente sigue funcionando');
        igual([200, ['valido' => true]], peticionRecuperacion('/recuperaciones/validar', ['token' => $token]));
        igual([200, ['valido' => true]], peticionRecuperacion('/recuperaciones/validar', ['token' => $token]));
        [$estado, $error] = peticionRecuperacion('/recuperaciones/restablecer', ['token' => $token, 'clave' => 'corta', 'confirmacion' => 'otra']);
        igual(400, $estado);
        cierto(isset($error['errores']['clave'], $error['errores']['confirmacion']));
        foreach (['abcdefghij', 'PERSONA1234'] as $clave) {
            [$estado, $error] = peticionRecuperacion('/recuperaciones/restablecer',
                ['token' => $token, 'clave' => $clave, 'confirmacion' => $clave]);
            igual(400, $estado);
            cierto(isset($error['errores']['clave']));
        }
        igual(400, peticionRecuperacion('/recuperaciones/restablecer', ['token' => $token,
            'clave' => 1.234567890123e100, 'confirmacion' => '1.234567890123E+100'])[0]);
        igual(201, peticionRecuperacion('/sesiones', $accesoAnterior)[0], 'los intentos rechazados conservan la clave');
        $datos = ['token' => $token, 'clave' => 'NuevaSegura2027!', 'confirmacion' => 'NuevaSegura2027!'];
        igual([200, ['ok' => true]], peticionRecuperacion('/recuperaciones/restablecer', $datos));
        igual(400, peticionRecuperacion('/recuperaciones/restablecer', $datos)[0]);
        igual(400, peticionRecuperacion('/recuperaciones/validar', ['token' => $token])[0]);
        igual(401, peticionRecuperacion('/yo', [], ['X-Respira-Token: ' . $login['token']], 'GET')[0]);
        igual(401, peticionRecuperacion('/sesiones', $accesoAnterior)[0]);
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
    prueba('HTTP: recuperación de trabajador rechazada por enlaces; enlace legado rechazado por recuperación', function () use ($bd, $dir) {
        crearUsuario($bd, 'T-0001', 'trabajador', 'trabajador@example.test', 'Anterior2026!');
        igual(202, peticionRecuperacion('/recuperaciones', ['email' => 'trabajador@example.test'])[0]);
        $token = null;
        foreach (glob($dir . '/mensaje-*.json') as $f) {
            $m = json_decode(file_get_contents($f), true);
            if ($m['para'] === 'trabajador@example.test') {
                preg_match('/#token=([a-f0-9]{64})/', $m['texto'], $coincide); $token = $coincide[1];
            }
        }
        cierto(is_string($token));
        igual([200, ['estado' => 'no_valido']], peticionRecuperacion('/enlaces/' . $token, [], [], 'GET'));
        igual(404, peticionRecuperacion('/enlaces/' . $token, ['clave' => 'NuevaSegura2027!'])[0]);
        igual(200, peticionRecuperacion('/recuperaciones/validar', ['token' => $token])[0]);
        $viejo = bin2hex(random_bytes(32));
        $bd->prepare("INSERT INTO token VALUES (?, 'T-0001', 'recuperar', ?)")
            ->execute([Cuentas::hashToken($viejo), Base::fechaBD((int) (microtime(true) * 1000) + Cuentas::ENLACE_ALTA_MS)]);
        igual(400, peticionRecuperacion('/recuperaciones/restablecer', ['token' => $viejo, 'clave' => 'NuevaSegura2027!', 'confirmacion' => 'NuevaSegura2027!'])[0]);
        igual(400, peticionRecuperacion('/enlaces/' . $viejo, ['clave' => ['no-texto']])[0]);
        igual(200, peticionRecuperacion('/enlaces/' . $viejo, ['clave' => 'NuevaSegura2027!'])[0]);
        igual(400, peticionRecuperacion('/recuperaciones/validar', ['token' => $token])[0], 'revoca también el otro flujo');
    });
    prueba('HTTP: enlaces limitados por token; GET y POST comparten presupuesto', function () {
        $t = str_repeat('b', 64);
        for ($i = 0; $i < 10; $i++) {
            igual($i % 2 ? 404 : 200, peticionRecuperacion('/enlaces/' . $t, ['clave' => 'NuevaSegura2027!'], [], $i % 2 ? 'POST' : 'GET')[0]);
        }
        igual(429, peticionRecuperacion('/enlaces/' . $t, [], ['X-Forwarded-For: 192.0.2.1'], 'GET')[0]);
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
prueba('HTTP: límite por IP en enlaces incluso rotando tokens y X-Forwarded-For', function () use ($dsn) {
    global $base;
    [$p, $base] = iniciarServidorPrueba($dsn);
    try {
        for ($i = 0; $i < 30; $i++) {
            igual(200, peticionRecuperacion('/enlaces/' . hash('sha256', 'ficticio-' . $i), [], [], 'GET')[0]);
        }
        igual(429, peticionRecuperacion('/enlaces/' . str_repeat('c', 64), [], ['X-Forwarded-For: 192.0.2.1'], 'GET')[0]);
    } finally { proc_terminate($p); proc_close($p); }
});
$bd = null;
foreach (['', realpath(__DIR__ . '/..')] as $rutaInsegura) {
    prueba('enlaces sin directorio privado seguro: 503, no fallback sin límite', function () use ($dsn, $rutaInsegura) {
        global $base;
        [$p, $base] = iniciarServidorPrueba($dsn, ['RESPIRA_ENLACES_LIMITES_DIR' => $rutaInsegura]);
        try {
            foreach (['GET', 'POST'] as $metodo) {
                igual(503, peticionRecuperacion('/enlaces/' . str_repeat('a', 64), ['clave' => 'NuevaSegura2027!'], [], $metodo)[0]);
            }
        } finally { proc_terminate($p); proc_close($p); }
    });
}
resumen();
