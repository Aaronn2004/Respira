<?php
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }

require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/mini_test.php';
require_once __DIR__ . '/proceso_prueba.php';
require_once __DIR__ . '/verificacion_concurrencia.php';
require_once __DIR__ . '/../api/verificaciones.php';

function entornoVerificacion(): array {
    $dir = directorioRecuperacionPrueba();
    $bd = crearBDPrueba('sqlite:' . $dir . '/datos.sqlite');
    $s = (object) ['ahora' => 1800000000000, 'mensajes' => [], 'envia' => true, 'duranteEnvio' => null];
    $reloj = static fn() => $s->ahora;
    $c = new Cuentas($bd, '', $reloj);
    $u = $c->registrar('vecina', 'vecina@example.test', 'Validacion2026!', true);
    $v = new VerificacionCorreo($bd, '', $dir, 'https://example.test/respira/web',
        function ($para, $asunto, $texto, $html) use ($s): bool {
            $s->mensajes[] = compact('para', 'asunto', 'texto', 'html');
            if ($s->duranteEnvio !== null) {
                ($s->duranteEnvio)();
            }
            return $s->envia;
        }, $reloj);
    return [$v, $c, $bd, $s, $u, $dir, $reloj];
}

echo "VerificacionCorreoTest\n";
prueba('URL web explícita, HTTPS en producción y solo loopback en pruebas', function () {
    igual('https://example.test/respira/web', urlWebVerificacion('https://example.test/respira/web/', false));
    igual('http://127.0.0.1:5500/web', urlWebVerificacion('http://127.0.0.1:5500/web/', true));
    foreach (['http://example.test', 'https://usuario@example.test', 'https://example.test/#x',
        'https://example.test/?x', 'javascript:alert(1)', 'http://127.0.0.1:5500', ''] as $url) {
        igual(null, urlWebVerificacion($url, false), 'URL de producción rechazada');
    }
    igual(null, urlWebVerificacion('https://example.test/web', true));
});
prueba('a las 24 horas exactas caduca; el reenvío crea un enlace utilizable', function () {
    [$v, $c, , $s, $u] = entornoVerificacion();
    cierto($v->enviarInicial($u['id'], 'ip'));
    $primero = tokenVerificacion($s->mensajes[0]['texto']);
    $s->ahora += Base::DIA_MS;
    lanza(DatosNoValidosException::class, fn() => $v->confirmar($primero, 'ip'));
    $v->reenviar($u['email'], 'Validacion2026!', 'ip');
    igual(2, count($s->mensajes));
    $v->confirmar(tokenVerificacion($s->mensajes[1]['texto']), 'ip');
    igual(null, $c->usuarioPorId($u['id'])['correo_pendiente_desde']);
});
prueba('el primer envío fallido se recupera tras 60 segundos, con credenciales correctas', function () {
    [$v, $c, $bd, $s, $u] = entornoVerificacion();
    $s->envia = false;
    igual(false, $v->enviarInicial($u['id'], 'ip'));
    igual(0, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
    cierto($c->usuarioPorId($u['id'])['correo_pendiente_desde'] !== null);
    $s->envia = true;
    $s->ahora += 59999;
    $v->reenviar($u['email'], 'Validacion2026!', 'ip');
    igual(1, count($s->mensajes));
    $s->ahora++;
    $v->reenviar($u['email'], 'Incorrecta2026!', 'ip');
    $v->reenviar('no-existe@example.test', 'Validacion2026!', 'ip');
    igual(1, count($s->mensajes));
    $v->reenviar(strtoupper($u['email']), 'Validacion2026!', 'ip');
    igual(2, count($s->mensajes));
    $v->confirmar(tokenVerificacion($s->mensajes[1]['texto']), 'ip');
    $s->ahora += 60000;
    $v->reenviar($u['email'], 'Validacion2026!', 'ip');
    igual(2, count($s->mensajes), 'una cuenta ya confirmada no recibe mensajes');
});
prueba('fallo en el reenvío: mantiene el enlace anterior; envío posterior lo revoca', function () {
    [$v, , $bd, $s, $u] = entornoVerificacion();
    cierto($v->enviarInicial($u['id'], 'ip'));
    $primero = tokenVerificacion($s->mensajes[0]['texto']);
    $hash = $bd->query('SELECT token_hash FROM token')->fetchColumn();
    $s->ahora += 60000;
    $s->envia = false;
    $v->reenviar($u['email'], 'Validacion2026!', 'ip');
    cierto($hash === $bd->query('SELECT token_hash FROM token')->fetchColumn(), 'conserva el enlace anterior');
    lanza(DatosNoValidosException::class, fn() => $v->confirmar(tokenVerificacion($s->mensajes[1]['texto']), 'ip'));
    $s->ahora += 60000;
    $s->envia = true;
    $v->reenviar($u['email'], 'Validacion2026!', 'ip');
    lanza(DatosNoValidosException::class, fn() => $v->confirmar($primero, 'ip'));
    $v->confirmar(tokenVerificacion($s->mensajes[2]['texto']), 'ip');
});
prueba('los intentos repetidos se limitan por cuenta aunque cambie la IP', function () {
    [$v, , , $s, $u] = entornoVerificacion();
    cierto($v->enviarInicial($u['id'], 'ip'));
    for ($i = 1; $i <= 6; $i++) {
        $s->ahora += 60000;
        $v->reenviar($u['email'], 'Validacion2026!', "ip-$i");
    }
    igual(5, count($s->mensajes));
});
prueba('un reenvío en curso excluye otro aunque ya haya transcurrido el enfriamiento', function () {
    [$v, , , $s, $u] = entornoVerificacion();
    $s->duranteEnvio = function () use ($v, $s, $u): void {
        $s->duranteEnvio = null;
        $s->ahora += 60000;
        $v->reenviar($u['email'], 'Validacion2026!', 'otra-ip');
    };
    cierto($v->enviarInicial($u['id'], 'ip'));
    igual(1, count($s->mensajes), 'solo un envío por cuenta a la vez');
    $v->reenviar($u['email'], 'Validacion2026!', 'otra-ip');
    igual(2, count($s->mensajes), 'el intento paralelo no consume el enfriamiento');
});
prueba('un enlace anterior sigue utilizable durante el envío y confirmarlo invalida ambos', function () {
    [$v, , $bd, $s, $u] = entornoVerificacion();
    cierto($v->enviarInicial($u['id'], 'ip'));
    $s->ahora += 60000;
    $s->duranteEnvio = function () use ($bd, $v, $s): void {
        igual(2, (int) $bd->query("SELECT COUNT(*) FROM token WHERE tipo='verificar'")->fetchColumn());
        $v->confirmar(tokenVerificacion($s->mensajes[0]['texto']), 'ip');
    };
    $v->reenviar($u['email'], 'Validacion2026!', 'ip');
    igual(0, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
    lanza(DatosNoValidosException::class, fn() => $v->confirmar(tokenVerificacion($s->mensajes[1]['texto']), 'ip'));
});
prueba('el token no sirve si la dirección de correo cambia', function () {
    [$v, $c, $bd, $s, $u] = entornoVerificacion();
    cierto($v->enviarInicial($u['id'], 'ip'));
    $token = tokenVerificacion($s->mensajes[0]['texto']);
    $bd->prepare('UPDATE usuario SET email = ? WHERE id = ?')->execute(['nuevo@example.test', $u['id']]);
    lanza(DatosNoValidosException::class, fn() => $v->confirmar($token, 'ip'));
    lanza(CorreoPendienteException::class, fn() => $c->iniciarSesion('nuevo@example.test', 'Validacion2026!', 'app'));
});
prueba('separación APP-01b, alta de trabajadores y verificación; reset no confirma', function () {
    [$v, $c, $bd, $s, $u, $dir, $reloj] = entornoVerificacion();
    cierto($v->enviarInicial($u['id'], 'ip'));
    $confirmar = tokenVerificacion($s->mensajes[0]['texto']);
    $restaurar = null;
    $r = new Recuperacion($bd, new LimiteRecuperacion($dir . '/recuperacion.json', $reloj),
        function ($para, $asunto, $texto) use (&$restaurar): bool {
            if (!preg_match('/#token=([a-f0-9]{64})/', $texto, $m)) { return false; }
            $restaurar = $m[1];
            return true;
        }, 'https://example.test/restablecer.html', '', $reloj);
    $r->solicitar($u['email'], 'ip');
    cierto($restaurar !== null);
    lanza(DatosNoValidosException::class, fn() => $v->confirmar($restaurar, 'ip'));
    lanza(DatosNoValidosException::class, fn() => $v->confirmar($u['id'] . '.' . $restaurar, 'ip'));
    lanza(DatosNoValidosException::class, fn() => $r->restablecer($confirmar, 'NuevaSegura2027!', 'NuevaSegura2027!', 'ip'));
    lanza(NoEncontradoException::class, fn() => $c->usarEnlace($confirmar, 'NuevaSegura2027!'));
    igual(['ok' => true], $r->restablecer($restaurar, 'NuevaSegura2027!', 'NuevaSegura2027!', 'ip'));
    lanza(NoAutorizadoException::class, fn() => $c->iniciarSesion($u['email'], 'Validacion2026!', 'app'));
    lanza(CorreoPendienteException::class, fn() => $c->iniciarSesion($u['email'], 'NuevaSegura2027!', 'app'));
    $v->confirmar($confirmar, 'ip');
    igual($u['id'], $c->iniciarSesion($u['email'], 'NuevaSegura2027!', 'app')['usuario']['id']);
});
prueba('SQLite: dos procesos concurrentes consumen un enlace una sola vez', function () {
    $dir = directorioRecuperacionPrueba();
    $dsn = 'sqlite:' . $dir . '/datos.sqlite';
    comprobarConfirmacionConcurrente(crearBDPrueba($dsn), $dsn, $dir);
});
prueba('SQLite existente: añadir la columna conserva el login y permite el nuevo tipo de token', function () {
    $bd = crearBDPrueba();
    $bd->exec('ALTER TABLE usuario DROP COLUMN correo_pendiente_desde');
    crearUsuario($bd, 'U-10001', 'vecino', 'existente@example.test', 'Vieja123');
    $migracion = file_get_contents(__DIR__ . '/../bd/actualizar_s04_t02.sql');
    cierto(preg_match('/^ALTER TABLE usuario ADD COLUMN [^;]+;/m', $migracion, $m) === 1);
    $bd->exec($m[0]);
    $c = new Cuentas($bd);
    igual('U-10001', $c->iniciarSesion('existente@example.test', 'Vieja123', 'app')['usuario']['id']);
    $u = $c->registrar('nuevo', 'nuevo@example.test', 'Validacion2026!', true);
    $v = new VerificacionCorreo($bd, '', directorioRecuperacionPrueba(), 'https://example.test/web', static fn() => true);
    cierto($v->enviarInicial($u['id'], 'ip'));
    igual(1, (int) $bd->query("SELECT COUNT(*) FROM token WHERE tipo='verificar'")->fetchColumn());
});
resumen();
