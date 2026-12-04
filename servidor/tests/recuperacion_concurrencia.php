<?php
function trabajadorRecuperacion(array $datos): array {
    $cmd = array_merge(comandoPHPPrueba(), [__DIR__ . '/recuperacion_worker.php']);
    $p = proc_open($cmd, [0 => ['pipe', 'r'], 1 => ['pipe', 'w'], 2 => ['pipe', 'w']], $tubos);
    if (!is_resource($p)) { throw new Exception('No se pudo iniciar el trabajador'); }
    stream_set_timeout($tubos[1], 10);
    fwrite($tubos[0], json_encode($datos) . "\n");
    igual('LISTO', trim(fgets($tubos[1]) ?: 'sin respuesta'));
    fwrite($tubos[0], "continuar\n");
    igual('EJECUTANDO', trim(fgets($tubos[1]) ?: 'sin respuesta'));
    return [$p, $tubos];
}

foreach (['mismo token', 'dos tokens', 'login primero', 'reset primero'] as $caso) {
    prueba('concurrencia real SQLite: ' . $caso, function () use ($caso) {
        [$bd, $r, $s, $c, $dir] = escenarioRecuperacion();
        $r->solicitar('persona@example.test', 'ip1');
        $r->solicitar('persona@example.test', 'ip1');
        $base = ['dsn' => 'sqlite:' . $dir . '/datos.sqlite', 'dir' => $dir, 'ahora' => $s->ahora,
            'token' => tokenDeMensaje($s), 'accion' => 'reset'];
        $primero = array_merge($base, ['barrera' => 'UPDATE usuario']);
        $segundo = $base;
        if ($caso === 'dos tokens') { $segundo['token'] = tokenDeMensaje($s, 1); }
        if ($caso === 'login primero') {
            $primero['accion'] = 'login';
            $primero['barrera'] = 'INSERT INTO token';
        } elseif ($caso === 'reset primero') {
            $segundo['accion'] = 'login';
        }
        $trabajadores = [];
        try {
            $trabajadores[] = trabajadorRecuperacion($primero);
            [$p1, $t1] = $trabajadores[0];
            igual('BLOQUEADO', trim(fgets($t1[1]) ?: 'sin barrera'));
            $trabajadores[] = trabajadorRecuperacion($segundo);
            [$p2, $t2] = $trabajadores[1];
            usleep(100000);
            cierto(proc_get_status($p2)['running'], 'segunda operación espera el bloqueo');
            fwrite($t1[0], "liberar\n");
            igual('OK', trim(fgets($t1[1]) ?: 'sin resultado'));
            $esperado = $caso === 'login primero' ? 'OK'
                : ($caso === 'reset primero' ? NoAutorizadoException::class : DatosNoValidosException::class);
            igual($esperado, trim(fgets($t2[1]) ?: 'sin resultado'));
            igual(0, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn(), 'ninguna sesión antigua sobrevive');
            cierto(password_verify('NuevaSegura2027!', $c->usuarioPorId('U-10001')['clave_hash']));
        } finally {
            foreach ($trabajadores as [$p, $tubos]) {
                foreach ($tubos as $tubo) { fclose($tubo); }
                if (proc_get_status($p)['running']) { proc_terminate($p); }
                proc_close($p);
            }
        }
    });
}
