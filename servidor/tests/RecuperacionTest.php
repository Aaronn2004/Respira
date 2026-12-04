<?php
require_once __DIR__ . '/../logica/Recuperacion.php';
require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/mini_test.php';
require_once __DIR__ . '/proceso_prueba.php';

function escenarioRecuperacion(string $rol = 'vecino', ?callable $emisor = null): array {
    $dir = directorioRecuperacionPrueba();
    $bd = crearBDPrueba('sqlite:' . $dir . '/datos.sqlite');
    $bd->exec('PRAGMA foreign_keys = ON');
    $bd->exec('PRAGMA busy_timeout = 5000');
    crearUsuario($bd, 'U-10001', $rol, 'persona@example.test', 'Anterior2026!');
    $estado = (object) ['ahora' => 1800000000000, 'mensajes' => []];
    $reloj = function () use ($estado) { return $estado->ahora; };
    $correo = $emisor ?? function ($para, $asunto, $texto) use ($estado) {
        $estado->mensajes[] = [$para, $asunto, $texto];
        return true;
    };
    $limite = new LimiteRecuperacion($dir . '/limites.json', $reloj);
    $r = new Recuperacion($bd, $limite, $correo, 'https://respira.example.test/restablecer', '', $reloj);
    return [$bd, $r, $estado, new Cuentas($bd, '', $reloj), $dir];
}

function tokenDeMensaje(object $estado, int $indice = 0): string {
    if (!preg_match('/#token=([a-f0-9]{64})/', $estado->mensajes[$indice][2] ?? '', $m)) {
        throw new Exception('El emisor de prueba no recibió un enlace válido.');
    }
    return $m[1];
}

echo "RecuperacionTest\n";
prueba('correo conocido y desconocido: misma respuesta; hash, enlace fiable y TTL de 60 minutos', function () {
    [$bd, $r, $s] = escenarioRecuperacion();
    $a = $r->solicitar(' PERSONA@EXAMPLE.TEST ', 'ip1');
    igual($a, $r->solicitar('desconocido@example.test', 'ip1'));
    igual(['mensaje' => Recuperacion::MENSAJE], $a);
    igual(1, count($s->mensajes));
    $t = tokenDeMensaje($s);
    $fila = $bd->query('SELECT * FROM token')->fetch(PDO::FETCH_ASSOC);
    cierto(hash_equals(Recuperacion::hashToken($t), $fila['token_hash']), 'solo hash del propósito almacenado');
    igual(Base::fechaBD($s->ahora + Base::HORA_MS), $fila['caduca']);
    cierto(strpos($s->mensajes[0][2], 'https://respira.example.test/restablecer#token=') !== false);
    igual(['valido' => true], $r->validar($t, 'ip1'));
    igual(['valido' => true], $r->validar($t, 'ip1'));
    igual(1, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
});

foreach (['vecino', 'trabajador', 'admin', 'tecnico', 'reparto'] as $rol) {
    prueba('restablecer ' . $rol . ': conserva perfil, revoca todos los tokens y cambia el acceso', function () use ($rol) {
        [$bd, $r, $s, $c] = escenarioRecuperacion($rol);
        $cliente = in_array($rol, Cuentas::ROLES_APP, true) ? 'app' : 'web';
        $antes = $c->usuarioPorId('U-10001');
        $sesion = $c->iniciarSesion('persona@example.test', 'Anterior2026!', $cliente)['token'];
        $r->solicitar('persona@example.test', 'ip1');
        $r->solicitar('persona@example.test', 'ip1');
        $t = tokenDeMensaje($s);
        igual(['ok' => true], $r->restablecer($t, 'NuevaSegura2027!', 'NuevaSegura2027!', 'ip1'));
        igual(null, $c->usuarioDeSesion($sesion));
        igual(0, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
        lanza(DatosNoValidosException::class, function () use ($r, $t) { $r->restablecer($t, 'OtraSegura2028!', 'OtraSegura2028!', 'ip1'); });
        lanza(DatosNoValidosException::class, function () use ($r, $s) { $r->validar(tokenDeMensaje($s, 1), 'ip1'); });
        lanza(NoAutorizadoException::class, function () use ($c, $cliente) { $c->iniciarSesion('persona@example.test', 'Anterior2026!', $cliente); });
        $despues = $c->usuarioPorId('U-10001');
        unset($antes['clave_hash'], $despues['clave_hash']);
        igual($antes, $despues, 'solo cambia clave_hash');
        igual($rol, $c->iniciarSesion('persona@example.test', 'NuevaSegura2027!', $cliente)['usuario']['rol']);
        $otro = $cliente === 'app' ? 'web' : 'app';
        lanza(ProhibidoException::class, function () use ($c, $otro) { $c->iniciarSesion('persona@example.test', 'NuevaSegura2027!', $otro); });
    });
}

prueba('token incorrecto, inexistente, de sesión y caducado: mismo error; caduca exactamente a los 60 min', function () {
    [$bd, $r, $s, $c] = escenarioRecuperacion();
    $r->solicitar('persona@example.test', 'ip1');
    $t = tokenDeMensaje($s);
    $sesion = $c->iniciarSesion('persona@example.test', 'Anterior2026!', 'app')['token'];
    foreach (['', 'incorrecto', str_repeat('a', 64), $sesion] as $incorrecto) {
        $e = lanza(DatosNoValidosException::class, function () use ($r, $incorrecto) { $r->validar($incorrecto, 'ip1'); });
        igual(Recuperacion::TOKEN_INVALIDO, $e->getMessage());
    }
    $s->ahora += Base::HORA_MS - 1;
    igual(true, $r->validar($t, 'ip1')['valido']);
    $s->ahora++;
    lanza(DatosNoValidosException::class, function () use ($r, $t) { $r->validar($t, 'ip1'); });
    lanza(DatosNoValidosException::class, function () use ($r, $t) { $r->restablecer($t, 'NuevaSegura2027!', 'NuevaSegura2027!', 'ip1'); });
});

prueba('política de clave por rol, confirmación y errores no consumen el enlace', function () {
    foreach (['vecino', 'trabajador'] as $rol) {
        [$bd, $r, $s] = escenarioRecuperacion($rol);
        $r->solicitar('persona@example.test', 'ip1');
        $t = tokenDeMensaje($s);
        $malas = ['', 'corta', str_repeat('a', 73), "Valida123\0"];
        if ($rol !== 'vecino') {
            $malas = array_merge($malas, ['LargaSinNumeros', '123456789012', 'persona12345']);
        }
        foreach ($malas as $clave) {
            $e = lanza(ErroresDeCamposException::class, function () use ($r, $t, $clave) { $r->restablecer($t, $clave, $clave, 'ip1'); });
            cierto(isset($e->errores['clave']));
        }
        $e = lanza(ErroresDeCamposException::class, function () use ($r, $t) { $r->restablecer($t, 'Valida2027!', 'distinta', 'ip1'); });
        cierto(isset($e->errores['confirmacion']));
        igual(true, $r->validar($t, 'ip1')['valido']);
    }
});

prueba('rollback: fallo al revocar no cambia contraseña ni consume token o sesión', function () {
    [$bd, $r, $s, $c] = escenarioRecuperacion();
    $sesion = $c->iniciarSesion('persona@example.test', 'Anterior2026!', 'app')['token'];
    $r->solicitar('persona@example.test', 'ip1');
    $t = tokenDeMensaje($s);
    $bd->exec("CREATE TRIGGER fallo_revocar BEFORE DELETE ON token BEGIN SELECT RAISE(ABORT, 'fallo de prueba'); END");
    lanza(PDOException::class, function () use ($r, $t) { $r->restablecer($t, 'NuevaSegura2027!', 'NuevaSegura2027!', 'ip1'); });
    cierto(password_verify('Anterior2026!', $c->usuarioPorId('U-10001')['clave_hash']));
    igual(true, $r->validar($t, 'ip1')['valido']);
    cierto($c->usuarioDeSesion($sesion) !== null);
});

prueba('emisor false/excepción: respuesta genérica, conserva contraseña, sesión y enlaces previos', function () {
    foreach ([false, true] as $excepcion) {
        [$bd, $r, $s, $c, $dir] = escenarioRecuperacion();
        $r->solicitar('persona@example.test', 'ip1');
        $anterior = tokenDeMensaje($s);
        $sesion = $c->iniciarSesion('persona@example.test', 'Anterior2026!', 'app')['token'];
        $fallido = new Recuperacion($bd, new LimiteRecuperacion($dir . '/fallo.json'), function () use ($excepcion) {
            if ($excepcion) { throw new RuntimeException('Transporte de prueba fallido'); }
            return false;
        }, 'https://respira.example.test/restablecer', '', function () use ($s) { return $s->ahora; });
        igual(['mensaje' => Recuperacion::MENSAJE], $fallido->solicitar('persona@example.test', 'ip1'));
        igual(1, (int) $bd->query("SELECT COUNT(*) FROM token WHERE tipo='recuperar'")->fetchColumn());
        igual(true, $r->validar($anterior, 'ip1')['valido']);
        cierto($c->usuarioDeSesion($sesion) !== null);
        cierto(password_verify('Anterior2026!', $c->usuarioPorId('U-10001')['clave_hash']));
    }
});

prueba('límite por correo: conocido/desconocido, cambio de IP, persistencia y ventana móvil', function () {
    foreach (['persona@example.test', 'nadie@example.test'] as $email) {
        [$bd, $r, $s, $c, $dir] = escenarioRecuperacion();
        for ($i = 0; $i < 3; $i++) { $r->solicitar($email, 'ip' . $i); }
        lanza(DemasiadasException::class, function () use ($r, $email) { $r->solicitar($email, 'otra-ip'); });
        $otra = new LimiteRecuperacion($dir . '/limites.json', function () use ($s) { return $s->ahora; });
        lanza(DemasiadasException::class, function () use ($otra, $email) { $otra->exigir([['solicitud-email:' . $email, 3, Base::HORA_MS]]); });
        $s->ahora += Base::HORA_MS;
        igual(['mensaje' => Recuperacion::MENSAJE], $r->solicitar($email, 'otra-ip'));
        $archivo = file_get_contents($dir . '/limites.json');
        cierto(strpos($archivo, $email) === false && strpos($archivo, 'otra-ip') === false);
    }
});

prueba('límite por IP y límite compartido de validar/restablecer', function () {
    [, $r] = escenarioRecuperacion();
    for ($i = 0; $i < 10; $i++) { $r->solicitar('nadie' . $i . '@example.test', 'ip1'); }
    lanza(DemasiadasException::class, function () use ($r) { $r->solicitar('otra@example.test', 'ip1'); });
    for ($i = 0; $i < 10; $i++) {
        lanza(DatosNoValidosException::class, function () use ($r) { $r->validar(str_repeat('a', 64), 'ip2'); });
    }
    lanza(DemasiadasException::class, function () use ($r) { $r->restablecer(str_repeat('a', 64), 'x', 'x', 'ip3'); });
    for ($i = 0; $i < 30; $i++) {
        lanza(DatosNoValidosException::class, function () use ($r, $i) { $r->validar(hash('sha256', (string) $i), 'ip4'); });
    }
    lanza(DemasiadasException::class, function () use ($r) { $r->validar(str_repeat('b', 64), 'ip4'); });
});

prueba('almacenamiento de límites corrupto/no disponible: falla cerrado', function () {
    $dir = directorioRecuperacionPrueba();
    file_put_contents($dir . '/roto.json', '{roto');
    file_put_contents($dir . '/vacio.json', '');
    foreach ([$dir . '/roto.json', $dir . '/vacio.json', $dir . '/no-existe/datos'] as $f) {
        $l = new LimiteRecuperacion($f);
        lanza(ErrorDeAlmacenamientoException::class, function () use ($l) { $l->exigir([['ip', 3, 1000]]); });
    }
});

prueba('URL fiable: rechaza HTTP remoto, credenciales, query y fragmento', function () {
    [$bd, , , , $dir] = escenarioRecuperacion();
    foreach (['http://example.test/reset', 'https://u:p@example.test/reset', 'https://example.test/reset?q=1', 'https://example.test/#x'] as $url) {
        lanza(InvalidArgumentException::class, function () use ($bd, $dir, $url) {
            new Recuperacion($bd, new LimiteRecuperacion($dir . '/url.json'), function () { return true; }, $url);
        });
    }
});

prueba('propósitos separados: recuperación de cualquier rol nunca entra por enlaces de alta', function () {
    foreach (['vecino', 'trabajador', 'admin', 'tecnico', 'reparto'] as $rol) {
        [$bd, $r, $s, $c] = escenarioRecuperacion($rol);
        $r->solicitar('persona@example.test', 'ip1');
        $token = tokenDeMensaje($s);
        cierto(Recuperacion::hashToken($token) !== Cuentas::hashToken($token));
        igual(['estado' => 'no_valido'], $c->verEnlace($token));
        lanza(NoEncontradoException::class, function () use ($c, $token) { $c->usarEnlace($token, 'NuevaSegura2027!'); });
        igual(true, $r->validar($token, 'ip1')['valido']);
        cierto(password_verify('Anterior2026!', $c->usuarioPorId('U-10001')['clave_hash']));
    }
});

prueba('enlace legado de trabajador: conserva formato/48 h, rechaza consumo público y caduca en el límite exacto', function () {
    [$bd, $r, $s, $c] = escenarioRecuperacion('trabajador');
    $t = bin2hex(random_bytes(32));
    $bd->prepare("INSERT INTO token VALUES (?, 'U-10001', 'recuperar', ?)")
        ->execute([Cuentas::hashToken($t), Base::fechaBD($s->ahora + Cuentas::ENLACE_ALTA_MS)]);
    lanza(DatosNoValidosException::class, function () use ($r, $t) { $r->validar($t, 'ip1'); });
    lanza(DatosNoValidosException::class, function () use ($r, $t) { $r->restablecer($t, 'NuevaSegura2027!', 'NuevaSegura2027!', 'ip1'); });
    $s->ahora += Cuentas::ENLACE_ALTA_MS - 1;
    igual('valido', $c->verEnlace($t)['estado']);
    $s->ahora++;
    igual('caducado', $c->verEnlace($t)['estado']);
    lanza(ConflictoException::class, function () use ($c, $t) { $c->usarEnlace($t, 'NuevaSegura2027!'); });
});

prueba('enlace legado: la caducidad se vuelve a comprobar dentro de la transacción', function () {
    [$bd, , $s] = escenarioRecuperacion('trabajador');
    $t = bin2hex(random_bytes(32));
    $bd->prepare("INSERT INTO token VALUES (?, 'U-10001', 'recuperar', ?)")
        ->execute([Cuentas::hashToken($t), Base::fechaBD($s->ahora + Cuentas::ENLACE_ALTA_MS)]);
    $lecturas = 0;
    $c = new Cuentas($bd, '', function () use ($s, &$lecturas) {
        return $s->ahora + ($lecturas++ === 0 ? 0 : Cuentas::ENLACE_ALTA_MS);
    });
    lanza(ConflictoException::class, function () use ($c, $t) { $c->usarEnlace($t, 'NuevaSegura2027!'); });
    cierto(password_verify('Anterior2026!', $c->usuarioPorId('U-10001')['clave_hash']));
    igual(1, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
});

prueba('enlace legado: no acepta otros roles ni sesiones; rollback conserva clave y tokens', function () {
    [$bd, $r, $s, $c] = escenarioRecuperacion('trabajador');
    $sesion = $c->iniciarSesion('persona@example.test', 'Anterior2026!', 'app')['token'];
    igual('no_valido', $c->verEnlace($sesion)['estado']);
    $t = bin2hex(random_bytes(32));
    $bd->prepare("INSERT INTO token VALUES (?, 'U-10001', 'recuperar', ?)")
        ->execute([Cuentas::hashToken($t), Base::fechaBD($s->ahora + Cuentas::ENLACE_ALTA_MS)]);
    $bd->exec("UPDATE usuario SET rol='vecino' WHERE id='U-10001'");
    igual('no_valido', $c->verEnlace($t)['estado']);
    $bd->exec("UPDATE usuario SET rol='trabajador' WHERE id='U-10001'");
    $bd->exec("CREATE TRIGGER bloquear_borrado BEFORE DELETE ON token BEGIN SELECT RAISE(ABORT, 'fallo de prueba'); END");
    lanza(PDOException::class, function () use ($c, $t) { $c->usarEnlace($t, 'NuevaSegura2027!'); });
    igual('valido', $c->verEnlace($t)['estado']);
    cierto($c->usuarioDeSesion($sesion) !== null);
    cierto(password_verify('Anterior2026!', $c->usuarioPorId('U-10001')['clave_hash']));
});

prueba('alta: fallo del emisor mantiene cuenta activa, rol, enlace y correo_enviado=false', function () {
    [$bd, $r, $s, , $dir] = escenarioRecuperacion();
    crearUsuario($bd, 'A-0001', 'admin', 'admin@example.test', 'Admin2026!');
    $c = new Cuentas($bd, '', function () use ($s) { return $s->ahora; }, function () { return false; });
    $alta = $c->altaTrabajador($c->usuarioPorId('A-0001'), 'Persona Municipal', 'trabajador@example.test',
        '123456', 'Movilidad', 'Inicial2026!', null, 'https://respira.example.test/web');
    igual(false, $alta['correo_enviado']);
    igual('trabajador', $c->iniciarSesion('trabajador@example.test', 'Inicial2026!', 'app')['usuario']['rol']);
    igual(1, (int) $bd->query("SELECT COUNT(*) FROM empleado")->fetchColumn());
    igual(1, (int) $bd->query("SELECT COUNT(*) FROM token WHERE tipo='recuperar'")->fetchColumn());
});

// Los casos concurrentes ejecutan dos procesos PHP y conexiones SQLite independientes.
require __DIR__ . '/recuperacion_concurrencia.php';
resumen();
