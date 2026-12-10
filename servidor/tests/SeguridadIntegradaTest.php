<?php
require_once __DIR__ . '/../logica/ConfiguracionRecuperacion.php';
require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/mini_test.php';
require_once __DIR__ . '/proceso_prueba.php';

function entornoIntegrado(): array {
    $dir = directorioRecuperacionPrueba();
    $bd = crearBDPrueba('sqlite:' . $dir . '/datos.sqlite');
    crearUsuario($bd, 'T-0001', 'trabajador', 'persona@example.test', 'Anterior2026!');
    $s = (object) ['ahora' => 1800000000000, 'mensajes' => []];
    $reloj = function () use ($s) { return $s->ahora; };
    $cola = new ColaRecuperacion($dir, $reloj);
    $r = new Recuperacion($bd, new LimiteRecuperacion($dir . '/limites.json', $reloj),
        function ($para, $asunto, $texto) use ($s) { $s->mensajes[] = $texto; return true; },
        'https://example.test/reset', '', $reloj, [$cola, 'agregar']);
    return [$dir, $bd, $s, $cola, $r, new Cuentas($bd, '', $reloj)];
}
function insertarEnlaceIntegrado(PDO $bd, string $proposito, int $ahora, bool $legado = false): string {
    $t = bin2hex(random_bytes(32));
    $bd->prepare("INSERT INTO token VALUES (?, 'T-0001', 'recuperar', ?)")
        ->execute([$legado ? Cuentas::hashToken($t) : Restablecimiento::hashToken($t, $proposito), Base::fechaBD($ahora + Base::HORA_MS)]);
    return $t;
}
function httpIntegrado(string $base, string $ruta, array $datos = [], string $metodo = 'POST'): array {
    $r = file_get_contents($base . $ruta, false, stream_context_create(['http' => [
        'method' => $metodo, 'ignore_errors' => true, 'timeout' => 5,
        'header' => 'Content-Type: application/json', 'content' => json_encode($datos)]]));
    preg_match('/\s(\d{3})\s/', $http_response_header[0], $m);
    return [(int) $m[1], json_decode($r, true)];
}

foreach ([Restablecimiento::ALTA, Restablecimiento::RECUPERACION] as $proposito) {
    prueba('cola anterior a consumo ' . $proposito . ': no vuelve a emitir; solicitud nueva sí', function () use ($proposito) {
        [, $bd, $s, $cola, $r, $c] = entornoIntegrado();
        $r->solicitar('persona@example.test', 'ip');
        $t = insertarEnlaceIntegrado($bd, $proposito, $s->ahora);
        if ($proposito === Restablecimiento::ALTA) { $c->usarEnlace($t, 'NuevaSegura2027!'); }
        else { $r->restablecer($t, 'NuevaSegura2027!', 'NuevaSegura2027!', 'ip'); }
        igual(1, $cola->procesar([$r, 'procesarSolicitud'])['procesadas']);
        igual([], $s->mensajes);
        igual(0, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
        $r->solicitar('persona@example.test', 'ip');
        $cola->procesar([$r, 'procesarSolicitud']);
        igual(1, count($s->mensajes));
    });
}
prueba('trabajo ya retirado por worker también comprueba versión dentro del bloqueo', function () {
    [$dir, $bd, $s, , $r, $c] = entornoIntegrado();
    $r->solicitar('persona@example.test', 'ip');
    $f = glob($dir . '/solicitud-*.json')[0]; $job = json_decode(file_get_contents($f), true); unlink($f);
    $c->usarEnlace(insertarEnlaceIntegrado($bd, Restablecimiento::ALTA, $s->ahora), 'NuevaSegura2027!');
    cierto($r->procesarSolicitud($job['email'], $job['version']));
    igual([], $s->mensajes);
    igual(0, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
});
prueba('cola histórica sin versión y cuenta creada después de solicitar: no emiten enlaces', function () {
    [$dir, $bd, $s, $cola, $r] = entornoIntegrado();
    file_put_contents($dir . '/solicitud-historica.json', json_encode(['email' => 'persona@example.test', 'creada' => $s->ahora]));
    igual(1, $cola->procesar([$r, 'procesarSolicitud'])['descartadas']);
    $r->solicitar('nueva@example.test', 'ip');
    crearUsuario($bd, 'U-10001', 'vecino', 'nueva@example.test', 'Anterior2026!');
    $cola->procesar([$r, 'procesarSolicitud']);
    igual([], $s->mensajes);
});
prueba('nuevo hash de alta, legado y recuperación: propósito fijo, sesiones no aceptadas', function () {
    [, $bd, $s, , $r, $c] = entornoIntegrado();
    $session = $c->iniciarSesion('persona@example.test', 'Anterior2026!', 'app')['token'];
    foreach ([false, true] as $legado) {
        $t = insertarEnlaceIntegrado($bd, Restablecimiento::ALTA, $s->ahora, $legado);
        igual(['valido' => true], $c->validarEnlace($t));
        lanza(DatosNoValidosException::class, function () use ($r, $t) { $r->validar($t, 'ip'); });
    }
    $t = insertarEnlaceIntegrado($bd, Restablecimiento::RECUPERACION, $s->ahora);
    lanza(NoEncontradoException::class, function () use ($c, $t) { $c->validarEnlace($t); });
    lanza(NoEncontradoException::class, function () use ($c, $session) { $c->validarEnlace($session); });
    lanza(DatosNoValidosException::class, function () use ($r, $session) { $r->validar($session, 'ip'); });
});

prueba('HTTP POST sin token en ruta ni perfil; mantiene antigua Web y contratos de error', function () {
    [$dir, $bd] = entornoIntegrado();
    $ahora = (int) (microtime(true) * 1000);
    $t = insertarEnlaceIntegrado($bd, Restablecimiento::ALTA, $ahora);
    [$p, $base] = iniciarServidorPrueba('sqlite:' . $dir . '/datos.sqlite');
    try {
        igual([200, ['valido' => true]], httpIntegrado($base, '/enlaces/validar', ['token' => $t]));
        igual('valido', httpIntegrado($base, '/enlaces/' . $t, [], 'GET')[1]['estado']);
        igual(1, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
        igual(405, httpIntegrado($base, '/enlaces/validar', [], 'GET')[0]);
        igual(400, httpIntegrado($base, '/enlaces/validar', ['token' => []])[0]);
        igual(400, httpIntegrado($base, '/enlaces/restablecer', ['token' => $t, 'clave' => 'Anterior2026!'])[0]);
        igual(400, httpIntegrado($base, '/enlaces/restablecer', ['token' => $t, 'clave' => 1.234567890123e100])[0]);
        igual(400, httpIntegrado($base, '/enlaces/' . $t, ['clave' => 1.234567890123e100])[0]);
        foreach (['/enlaces/restablecer', '/enlaces/' . $t] as $ruta) {
            [$codigo, $error] = httpIntegrado($base, $ruta, ['token' => $t, 'clave' => 'PERSONA1234']);
            igual([400, 'clave'], [$codigo, $error['campo']]);
        }
        igual([200, ['ok' => true]], httpIntegrado($base, '/enlaces/restablecer', ['token' => $t, 'clave' => 'NuevaSegura2027!']));
        igual(404, httpIntegrado($base, '/enlaces/' . $t, ['clave' => 'OtraSegura2028!'])[0]);
        $rec = insertarEnlaceIntegrado($bd, Restablecimiento::RECUPERACION, $ahora);
        igual(404, httpIntegrado($base, '/enlaces/restablecer', ['token' => $rec, 'clave' => 'OtraSegura2028!', 'proposito' => 'recuperacion'])[0]);
        igual(503, httpIntegrado($base, '/recuperaciones/validar', ['token' => $rec])[0]);
    } finally { proc_terminate($p); proc_close($p); }
});
prueba('HTTP alternar ruta legada y dos rutas JSON no multiplica el presupuesto del token', function () {
    [$dir, $bd] = entornoIntegrado();
    $t = insertarEnlaceIntegrado($bd, Restablecimiento::ALTA, (int) (microtime(true) * 1000));
    [$p, $base] = iniciarServidorPrueba('sqlite:' . $dir . '/datos.sqlite');
    try {
        for ($i = 0; $i < 10; $i++) {
            if ($i % 3 === 0) { $respuesta = httpIntegrado($base, '/enlaces/' . $t, [], 'GET'); $codigo = 200; }
            elseif ($i % 3 === 1) { $respuesta = httpIntegrado($base, '/enlaces/validar', ['token' => $t]); $codigo = 200; }
            else { $respuesta = httpIntegrado($base, '/enlaces/restablecer', ['token' => $t, 'clave' => 'corta']); $codigo = 400; }
            igual($codigo, $respuesta[0]);
        }
        igual(429, httpIntegrado($base, '/enlaces/' . $t, ['clave' => 'NuevaSegura2027!'])[0]);
        igual(429, httpIntegrado($base, '/enlaces/restablecer', ['token' => $t, 'clave' => 'NuevaSegura2027!'])[0]);
        igual(1, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
    } finally { proc_terminate($p); proc_close($p); }
});
prueba('directorios privados: rechaza vacío, relativo, archivo, público y document root activo', function () {
    $dir = directorioRecuperacionPrueba(); $publico = realpath(__DIR__ . '/..');
    igual(realpath($dir), ConfiguracionRecuperacion::directorioPrivado($dir, $publico));
    file_put_contents($dir . '/archivo', 'ficticio');
    foreach (['', '.', $dir . '/ausente', $dir . '/archivo', $publico] as $ruta) {
        lanza(RuntimeException::class, function () use ($ruta, $publico) { ConfiguracionRecuperacion::directorioPrivado($ruta, $publico); });
    }
    $previo = $_SERVER['DOCUMENT_ROOT'] ?? null;
    try {
        $_SERVER['DOCUMENT_ROOT'] = $dir;
        lanza(RuntimeException::class, function () use ($dir, $publico) { ConfiguracionRecuperacion::directorioPrivado($dir, $publico); });
    } finally {
        if ($previo === null) { unset($_SERVER['DOCUMENT_ROOT']); } else { $_SERVER['DOCUMENT_ROOT'] = $previo; }
    }
});
prueba('preflight CLI sin BD/SMTP: dependencias, escritura y bloqueo; no deja artefactos', function () {
    if (!extension_loaded('pdo_mysql')) { throw new Exception('Ejecutar esta suite también con pdo_mysql para preflight'); }
    $dir = directorioRecuperacionPrueba();
    foreach ([[$dir, 0], [realpath(__DIR__ . '/..'), 1]] as [$ruta, $esperado]) {
        $cmd = array_merge(comandoPHPPrueba(), [__DIR__ . '/../bin/comprobar_seguridad.php',
            '--publico=' . realpath(__DIR__ . '/..'), '--limites=' . $ruta, '--cola=' . $ruta]);
        $p = proc_open($cmd, [0 => ['pipe', 'r'], 1 => ['pipe', 'w'], 2 => ['pipe', 'w']], $t);
        fclose($t[0]); $out = stream_get_contents($t[1]); stream_get_contents($t[2]); fclose($t[1]); fclose($t[2]);
        igual($esperado, proc_close($p));
        if ($esperado === 0) { igual(false, json_decode($out, true)['bd_smtp_web_verificados']); }
    }
    igual([], glob($dir . '/preflight-*'));
});
resumen();
