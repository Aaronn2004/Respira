<?php
require_once __DIR__ . '/../logica/ConfiguracionRecuperacion.php';
require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/mini_test.php';
require_once __DIR__ . '/proceso_prueba.php';

function entornoColaApi(array $cambios = []): array {
    $dir = directorioRecuperacionPrueba();
    $dsn = 'sqlite:' . $dir . '/datos.sqlite';
    $bd = crearBDPrueba($dsn);
    crearUsuario($bd, 'U-10001', 'vecino', 'persona@example.test', 'Anterior2026!');
    $cfg = array_merge(['activa' => true, 'modo' => 'prueba', 'publico' => realpath(__DIR__ . '/..'),
        'url' => 'https://respira.example.test/restablecer.html', 'limites_dir' => $dir, 'cola_dir' => $dir,
        'prueba_dir' => $dir, 'bd' => ['dsn_prueba' => $dsn]], $cambios);
    $archivo = $dir . '/config-privada.php';
    file_put_contents($archivo, "<?php\nreturn " . var_export($cfg, true) . ";\n");
    chmod($archivo, 0600);
    return [$dir, $dsn, $bd, $archivo];
}
function solicitarColaApi(string $base, string $email): array {
    $contexto = stream_context_create(['http' => ['method' => 'POST', 'ignore_errors' => true, 'timeout' => 5,
        'header' => "Content-Type: application/json\r\nHost: atacante.example",
        'content' => json_encode(['email' => $email])]]);
    $texto = file_get_contents($base . '/recuperaciones', false, $contexto);
    preg_match('/\s(\d{3})\s/', $http_response_header[0], $m);
    return [(int) $m[1], json_decode($texto, true)];
}
function ejecutarWorkerPrueba(string $archivo, string $activa = ''): array {
    $env = array_merge(getenv(), ['RESPIRA_RECUPERACION_CONFIG' => $archivo, 'RESPIRA_RECUPERACION_ACTIVA' => $activa]);
    $p = proc_open(array_merge(comandoPHPPrueba(), [__DIR__ . '/../bin/procesar_recuperaciones.php']),
        [0 => ['pipe', 'r'], 1 => ['pipe', 'w'], 2 => ['pipe', 'w']], $t, null, $env);
    fclose($t[0]);
    $out = stream_get_contents($t[1]); fclose($t[1]);
    $err = stream_get_contents($t[2]); fclose($t[2]);
    return [proc_close($p), $out, $err];
}
echo "RecuperacionColaApiTest\n";
prueba('HTTP local -> cola -> worker CLI -> mensaje privado HTML/texto, sin Gmail', function () {
    [$dir, $dsn, $bd, $archivo] = entornoColaApi();
    [$p, $base] = iniciarServidorPrueba($dsn, ['RESPIRA_RECUPERACION_CONFIG' => $archivo]);
    try {
        $a = solicitarColaApi($base, 'persona@example.test');
        igual([202, ['mensaje' => Recuperacion::MENSAJE]], $a);
        igual($a, solicitarColaApi($base, 'nadie@example.test'));
        igual(2, count(glob($dir . '/solicitud-*.json')));
        igual([], glob($dir . '/mensaje-*.json'));
        igual(0, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
        [$codigo, $out, $err] = ejecutarWorkerPrueba($archivo);
        igual(0, $codigo);
        igual('', $err);
        igual(['procesadas' => 2, 'fallos' => 0, 'descartadas' => 0], json_decode($out, true));
        $mensajes = glob($dir . '/mensaje-*.json');
        igual(1, count($mensajes));
        $m = json_decode(file_get_contents($mensajes[0]), true);
        cierto(strpos($m['texto'], 'https://respira.example.test/restablecer.html#token=') !== false);
        cierto(strpos($m['texto'], 'atacante.example') === false);
        cierto(strpos($m['html'], 'Restablecer contraseña') !== false);
        cierto(strpos($m['texto'], '60 minutos') !== false);
        $caduca = Base::msDeFechaBD($bd->query('SELECT caduca FROM token')->fetchColumn());
        cierto(abs($caduca - (time() * 1000 + Recuperacion::DURACION_TOKEN_MS)) < 5000);
        igual([], glob($dir . '/solicitud-*.json'));
        igual(0, json_decode(ejecutarWorkerPrueba($archivo)[1], true)['procesadas']);
    } finally { proc_terminate($p); proc_close($p); }
});
prueba('kill switch detiene API y worker sin consumir solicitudes pendientes', function () {
    [$dir, $dsn, , $archivo] = entornoColaApi();
    (new ColaRecuperacion($dir))->agregar('persona@example.test');
    [$p, $base] = iniciarServidorPrueba($dsn, ['RESPIRA_RECUPERACION_CONFIG' => $archivo, 'RESPIRA_RECUPERACION_ACTIVA' => '0']);
    try {
        igual(503, solicitarColaApi($base, 'persona@example.test')[0]);
        igual(0, ejecutarWorkerPrueba($archivo, '0')[0]);
        igual(1, count(glob($dir . '/solicitud-*.json')));
        igual([], glob($dir . '/mensaje-*.json'));
    } finally { proc_terminate($p); proc_close($p); }
});
prueba('SMTP sin credenciales: 503 idéntico, worker seguro y ninguna generación de tokens', function () {
    [$dir, $dsn, $bd, $archivo] = entornoColaApi(['modo' => 'smtp', 'smtp' => ['host' => 'smtp.example.test']]);
    [$p, $base] = iniciarServidorPrueba($dsn, ['RESPIRA_RECUPERACION_CONFIG' => $archivo]);
    try {
        $a = solicitarColaApi($base, 'persona@example.test');
        igual(503, $a[0]);
        igual($a, solicitarColaApi($base, 'nadie@example.test'));
        [$codigo, $out, $err] = ejecutarWorkerPrueba($archivo);
        igual(1, $codigo);
        igual('', $out);
        cierto(strpos($err, 'smtp.example.test') === false);
        igual(0, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
        igual([], glob($dir . '/solicitud-*.json'));
    } finally { proc_terminate($p); proc_close($p); }
});
resumen();
