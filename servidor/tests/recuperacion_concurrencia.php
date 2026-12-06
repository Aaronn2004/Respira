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

foreach (['mismo token', 'dos tokens', 'login primero', 'reset primero',
    'alta: mismo token', 'alta: dos tokens', 'alta: login primero', 'alta: reset primero',
    'alta: frente a recuperacion', 'alta: despues de recuperacion',
    'alta: mismo token nuevo', 'alta: dos tokens nuevos'] as $nombre) {
    $alta = strpos($nombre, 'alta: ') === 0;
    $caso = $alta ? substr($nombre, 6) : $nombre;
    $nuevo = strpos($caso, 'nuevo') !== false;
    $caso = str_replace([' nuevos', ' nuevo'], '', $caso);
    prueba('concurrencia real ' . (defined('PRUEBA_MARIADB') ? 'MariaDB/InnoDB' : 'SQLite') . ': ' . $nombre, function () use ($caso, $alta, $nuevo) {
        [$bd, $r, $s, $c, $dir] = escenarioRecuperacion($alta ? 'trabajador' : 'vecino');
        $r->solicitar('persona@example.test', 'ip1');
        $r->solicitar('persona@example.test', 'ip1');
        $base = ['dsn' => defined('PRUEBA_MARIADB') ? dsnMariaDBPrueba() : 'sqlite:' . $dir . '/datos.sqlite', 'dir' => $dir, 'ahora' => $s->ahora,
            'token' => tokenDeMensaje($s), 'accion' => 'reset'];
        $tokensAlta = [];
        if ($alta) {
            for ($i = 0; $i < 2; $i++) {
                $tokensAlta[] = bin2hex(random_bytes(32));
                $bd->prepare("INSERT INTO token VALUES (?, 'U-10001', 'recuperar', ?)")
                    ->execute([$nuevo ? Restablecimiento::hashToken($tokensAlta[$i], Restablecimiento::ALTA) : Cuentas::hashToken($tokensAlta[$i]),
                        Base::fechaBD($s->ahora + Cuentas::ENLACE_ALTA_MS)]);
            }
            $base['accion'] = 'alta';
            $base['token'] = $tokensAlta[0];
        }
        $primero = array_merge($base, ['barrera' => 'UPDATE usuario']);
        $segundo = $base;
        if ($caso === 'dos tokens') { $segundo['token'] = $alta ? $tokensAlta[1] : tokenDeMensaje($s, 1); }
        if ($caso === 'frente a recuperacion') {
            $segundo['accion'] = 'reset'; $segundo['token'] = tokenDeMensaje($s);
        } elseif ($caso === 'despues de recuperacion') {
            $primero['accion'] = 'reset'; $primero['token'] = tokenDeMensaje($s);
        }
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
                : ($caso === 'reset primero' ? NoAutorizadoException::class
                    : ($segundo['accion'] === 'alta' ? NoEncontradoException::class : DatosNoValidosException::class));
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
