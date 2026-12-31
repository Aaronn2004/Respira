<?php
// ==============================================================
// Fichero:     CuentasTest.php
// Descripción: Tests de Cuentas: registro, inicio de sesión,
//              sesiones, enlaces de un solo uso, trabajadores y borrar
//              la cuenta. BD SQLite en memoria y reloj fijo.
//              Ejecutar:  php servidor/tests/CuentasTest.php
// Autor:       Aaron Blasco Blay
// Fecha:       09/11/2026
// Copyright:   (c) 2026 Aaron Blasco Blay - GTI, UPV
// ==============================================================
// # tipos: Base.php (Valor, Registro, Ausente, Error y capacidades lógicas).

require_once __DIR__ . '/../logica/Cuentas.php';
require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/mini_test.php';

$T = strtotime('2026-11-09 10:00:00 UTC') * 1000;
$correos = [];
// --------------------------------------------------------------
// # effects: prepara o modifica los datos de prueba.
// nuevas() --> (bd: Conexion, cuentas: Cuentas) | Error
// --------------------------------------------------------------
function nuevas(): array {
    global $T, $correos;
    $correos = [];
    $bd = crearBDPrueba();
    $reloj = function () use (&$T) { return $T; };
    $c = new Cuentas($bd, '', $reloj, function ($para, $asunto, $texto) use (&$correos) {
        $correos[] = [$para, $asunto, $texto];
        return true;
    });
    crearUsuario($bd, 'A-0001', 'admin', 'admin@ayto.es', 'Admin2026!');
    crearUsuario($bd, 'U-48213', 'vecino', 'lucia@correo.es', 'Respira2026', ['nombre' => 'lucia']);
    return [$bd, $c];
}

echo "CuentasTest\n";

prueba('contraseña nueva: límites de caracteres y bytes, ASCII, correo y NUL', function () {
    $email = 'Persona@example.test';
    $exactamente72Bytes = 'a1' . str_repeat('é', 35);
    foreach (['abcd123456', 'ABCD123456', ' abcd1234 ', $exactamente72Bytes] as $clave) {
        igual(null, Cuentas::errorClave($clave, $email));
    }
    $invalidas = [
        '9 caracteres ASCII' => 'abcd12345',
        '9 caracteres multibyte' => 'a1' . str_repeat('é', 7),
        '73 bytes' => $exactamente72Bytes . 'x',
        'sin letra ASCII' => str_repeat('é', 9) . '1',
        'sin dígito ASCII' => 'abcdefghij１',
        'parte local del correo con distinta caja' => 'prePErsoNa42',
        'NUL' => "abcd123456\0",
    ];
    foreach ($invalidas as $caso => $clave) {
        cierto(Cuentas::errorClave($clave, $email) !== null, $caso);
    }
});

prueba('registro: crea un vecino U-XXXXX con hash y correo pendiente, sin sesión', function () {
    [$bd, $c] = nuevas();
    $r = $c->registrar('marcos', 'Marcos@Correo.es', 'Bici2026xy', true);
    cierto((bool) preg_match('/^U-\d{5}$/', $r['id']), 'id');
    igual('vecino', $r['rol']);
    igual('marcos@correo.es', $r['email'], 'email en minúsculas');
    $u = $c->usuarioPorId($r['id']);
    cierto($u['clave_hash'] !== 'Bici2026xy' && password_verify('Bici2026xy', $u['clave_hash']), 'hash');
    igual($u['alta'], $u['correo_pendiente_desde']);
    igual(0, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn(), 'sin sesión');
    lanza(CorreoPendienteException::class, fn() => $c->iniciarSesion($r['email'], 'Bici2026xy', 'app'));
});

prueba('registro: errores por campo (repetidos, formato, términos)', function () {
    [, $c] = nuevas();
    $e = lanza(ErroresDeCamposException::class, function () use ($c) { $c->registrar('Lucia', 'lucia@correo.es', 'corta', false); });
    igual(['nombre', 'email', 'clave', 'acepta'], array_keys($e->errores));
    cierto(strpos($e->errores['nombre'], 'ya existe') !== false, 'nombre repetido');
    $e = lanza(ErroresDeCamposException::class, function () use ($c) { $c->registrar('con espacio', 'malo', '', true); });
    igual(['nombre', 'email', 'clave'], array_keys($e->errores));
});

prueba('login: correo en mayúsculas vale y devuelve token y perfil', function () {
    [, $c] = nuevas();
    $r = $c->iniciarSesion(' LUCIA@correo.es ', 'Respira2026', 'app');
    igual('U-48213', $r['usuario']['id']);
    igual(64, strlen($r['token']));
});

prueba('login: los fallos no bloquean la cuenta', function () {
    [, $c] = nuevas();
    for ($i = 1; $i <= 6; $i++) {
        lanza(NoAutorizadoException::class, function () use ($c) { $c->iniciarSesion('lucia@correo.es', 'mal', 'app'); });
    }
    igual('U-48213', $c->iniciarSesion('lucia@correo.es', 'Respira2026', 'app')['usuario']['id']);
});

prueba('login: un correo que no existe no dice si existe', function () {
    [, $c] = nuevas();
    $e = lanza(NoAutorizadoException::class, function () use ($c) { $c->iniciarSesion('nadie@correo.es', 'x', 'app'); });
    igual('Correo o contraseña incorrectos.', $e->getMessage());
});

prueba('login: la web solo deja entrar al personal; la app, a vecinos y trabajadores', function () {
    [$bd, $c] = nuevas();
    crearUsuario($bd, 'T-0001', 'trabajador', 'psanz@ayto.es', 'Trabajo2026!');
    lanza(ProhibidoException::class, function () use ($c) { $c->iniciarSesion('lucia@correo.es', 'Respira2026', 'web'); });
    $e = lanza(ProhibidoException::class, function () use ($c) { $c->iniciarSesion('psanz@ayto.es', 'Trabajo2026!', 'web'); });
    cierto(strpos($e->getMessage(), 'trabajador municipal') !== false, 'mensaje trabajador');
    lanza(ProhibidoException::class, function () use ($c) { $c->iniciarSesion('admin@ayto.es', 'Admin2026!', 'app'); });
    igual('admin', $c->iniciarSesion('admin@ayto.es', 'Admin2026!', 'web')['usuario']['rol']);
    igual('trabajador', $c->iniciarSesion('psanz@ayto.es', 'Trabajo2026!', 'app')['usuario']['rol']);
});

prueba('sesión: el token se guarda con hash, caduca y se puede cerrar', function () {
    global $T;
    [$bd, $c] = nuevas();
    $r = $c->iniciarSesion('admin@ayto.es', 'Admin2026!', 'web');
    igual(0, (int) $bd->query("SELECT COUNT(*) FROM token WHERE token_hash = " . $bd->quote($r['token']))->fetchColumn(), 'no en claro');
    $T += 13 * 3600000;
    igual(null, $c->usuarioDeSesion($r['token']), 'web caduca a las 12 h');
    $T -= 13 * 3600000;
    $c->cerrarSesion($r['token']);
    igual(null, $c->usuarioDeSesion($r['token']), 'cerrada');
    igual(null, $c->usuarioDeSesion('inventado'));
});

prueba('trabajador: entra con la contraseña que pone administración', function () {
    [$bd, $c] = nuevas();
    $admin = $c->usuarioPorId('A-0001');
    $e = lanza(ErroresDeCamposException::class, function () use ($c, $admin) {
        $c->altaTrabajador($admin, 'Pablo Sanz Gil', 'psanz@ayto.es', '104233', 'Limpieza viaria', 'psanz12345'); });
    cierto(strpos($e->errores['clave'], 'nombre de usuario') !== false, 'no puede llevar su usuario');
    lanza(ErroresDeCamposException::class, function () use ($c, $admin) {
        $c->altaTrabajador($admin, 'Pablo Sanz Gil', 'psanz@ayto.es', '104233', 'Limpieza viaria', 'solotexto'); });
    igual(0, (int) $bd->query("SELECT COUNT(*) FROM usuario WHERE rol = 'trabajador'")->fetchColumn(), 'con error no crea nada');
    $r = $c->altaTrabajador($admin, 'Pablo  Sanz Gil', 'PSanz@ayto.es', '104233', 'Limpieza viaria', 'Trabajo2026!');
    igual(['T-0001', 'Pablo Sanz Gil', 'psanz@ayto.es'], [$r['trabajador']['id'], $r['trabajador']['nombre'], $r['trabajador']['email']]);
    igual(['104233', 'Limpieza viaria'], array_values($bd->query("SELECT num_empleado, servicio FROM empleado WHERE usuario_id = 'T-0001'")->fetch(PDO::FETCH_ASSOC)));
    $primero = $c->iniciarSesion('psanz@ayto.es', 'Trabajo2026!', 'app');
    igual(['trabajador', false], [$primero['usuario']['rol'], isset($primero['usuario']['requiere_cambio_clave'])]);
    igual('T-0001', $c->usuarioDeSesion($primero['token'])['id']);
    $r2 = $c->altaTrabajador($admin, 'Elena Mora Vidal', 'emora@gmail.com', '104587', 'Parques y jardines', 'Parques2026!');
    igual('T-0002', $r2['trabajador']['id']);
    $e = lanza(ErroresDeCamposException::class, function () use ($c, $admin) {
        $c->altaTrabajador($admin, 'Otra Persona', 'psanz@ayto.es', '104587', 'Parques y jardines', 'Parques2026!'); });
    igual(['email', 'num_empleado'], array_keys($e->errores), 'correo y nº de empleado no se repiten');
    igual(['T-0001', 'T-0002'], array_column($c->trabajadores($admin), 'id'));
    igual(['gandia', 'gandia'], array_column($c->trabajadores($admin), 'ayuntamiento'), 'empleado.ayuntamiento_id');
});

prueba('trabajador: validaciones y solo administración', function () {
    [$bd, $c] = nuevas();
    $admin = $c->usuarioPorId('A-0001');
    $e = lanza(ErroresDeCamposException::class, function () use ($c, $admin) { $c->altaTrabajador($admin, 'Pablo', 'p-sin-arroba', '12', 'X', ''); });
    igual(['nombre', 'email', 'num_empleado', 'servicio', 'clave'], array_keys($e->errores));
    $e = lanza(ErroresDeCamposException::class, function () use ($c, $admin) {
        $c->altaTrabajador($admin, str_repeat('Ana ', 30), str_repeat('x', 113) . '@ayto.es', '654321', 'Movilidad', 'Inicio1234!');
    });
    igual(['nombre', 'email'], array_keys($e->errores));
    crearUsuario($bd, 'A-0002', 'tecnico', 'tecnico@ayto.es', 'Tecnico2026!');
    lanza(ProhibidoException::class, function () use ($c) { $c->altaTrabajador($c->usuarioPorId('A-0002'), 'A B', 'a@ayto.es', '111111', 'Movilidad', 'Movilidad2026'); });
    lanza(NoAutorizadoException::class, function () use ($c) { $c->trabajadores(null); });
});

prueba('trabajador: el alta envía un correo con un enlace para cambiar la contraseña (48 h, un solo uso)', function () {
    global $T, $correos;
    [$bd, $c] = nuevas();
    $admin = $c->usuarioPorId('A-0001');
    $r = $c->altaTrabajador($admin, 'Laura Gil Martí', 'lgil@gmail.com', '123456', 'Movilidad', 'Inicio2026x', null, 'https://x.es/respira/web/');
    igual(true, $r['correo_enviado']);
    igual(['lgil@gmail.com', 'Tu cuenta de Respira'], [$correos[0][0], $correos[0][1]]);
    cierto(preg_match('~https://x\.es/respira/web/#clave/([0-9a-f]{64})~', $correos[0][2], $m) === 1, 'el correo lleva el enlace');
    $almacenado = $bd->query("SELECT token_hash FROM token WHERE tipo='recuperar'")->fetchColumn();
    igual(Restablecimiento::hashToken($m[1], Restablecimiento::ALTA), $almacenado);
    cierto($almacenado !== Cuentas::hashToken($m[1]), 'los nuevos enlaces de alta tienen dominio propio');
    cierto(strpos($correos[0][2], 'Inicio2026x') === false, 'el correo no lleva la contraseña');
    $v = $c->verEnlace($m[1]);
    igual(['valido', $r['trabajador']['id']], [$v['estado'], $v['id']]);
    $s = $c->iniciarSesion('lgil@gmail.com', 'Inicio2026x', 'app');
    lanza(DatosNoValidosException::class, function () use ($c, $m) { $c->usarEnlace($m[1], 'corta'); });
    lanza(DatosNoValidosException::class, function () use ($c, $m) { $c->usarEnlace($m[1], 'Inicio2026x'); });
    igual('lgil@gmail.com', $c->usarEnlace($m[1], 'Nueva2026xy'));
    igual(null, $c->usuarioDeSesion($s['token']), 'cierra las sesiones abiertas');
    igual($r['trabajador']['id'], $c->iniciarSesion('lgil@gmail.com', 'Nueva2026xy', 'app')['usuario']['id']);
    igual('no_valido', $c->verEnlace($m[1])['estado'], 'solo sirve una vez');
    lanza(NoEncontradoException::class, function () use ($c, $m) { $c->usarEnlace($m[1], 'Otra2026xyz'); });
    // caduca a las 48 h
    $r2 = $c->altaTrabajador($admin, 'Otro Trabajador', 'otro@gmail.com', '123457', 'Movilidad', 'Inicio2026x', null, 'https://x.es/');
    preg_match('~#clave/([0-9a-f]{64})~', $correos[1][2], $m2);
    $T += 48 * Cuentas::HORA_MS + 1;
    try {
        igual('caducado', $c->verEnlace($m2[1])['estado']);
        lanza(ConflictoException::class, function () use ($c, $m2) { $c->usarEnlace($m2[1], 'Nueva2026xy'); });
    } finally {
        $T -= 48 * Cuentas::HORA_MS + 1;
    }
    // sin dirección de la web no se envía nada, pero el alta se hace
    $r3 = $c->altaTrabajador($admin, 'Tercer Trabajador', 'tercero@gmail.com', '123458', 'Movilidad', 'Inicio2026x');
    igual([false, 2], [$r3['correo_enviado'], count($correos)]);
});

prueba('trabajador: administración lo da de baja y ya no puede entrar', function () {
    [$bd, $c] = nuevas();
    $admin = $c->usuarioPorId('A-0001');
    $c->altaTrabajador($admin, 'Pablo Sanz Gil', 'psanz@ayto.es', '104233', 'Limpieza viaria', 'Trabajo2026!');
    $c->altaTrabajador($admin, 'Elena Mora Vidal', 'emora@ayto.es', '104587', 'Parques y jardines', 'Parques2026!');
    $sesion = $c->iniciarSesion('psanz@ayto.es', 'Trabajo2026!', 'app');
    $bd->exec("INSERT INTO medicion (id_nodo, tipo, valor, fecha_medicion, lat, lng, zona_id, portador_id, origen)
        VALUES ('RSP-4F7K', 'o3', 0.05, '2026-11-09 09:00:00.000', 39.0029, -0.1667, 'clot', 'T-0001', 'real')");
    lanza(ProhibidoException::class, function () use ($c) { $c->bajaTrabajador($c->usuarioPorId('U-48213'), 'T-0001'); });
    lanza(NoEncontradoException::class, function () use ($c, $admin) { $c->bajaTrabajador($admin, 'U-48213'); });
    $c->bajaTrabajador($admin, 'T-0001');
    igual(['T-0002'], array_column($c->trabajadores($admin), 'id'));
    igual(null, $c->usuarioDeSesion($sesion['token']), 'su sesión de la app se cierra');
    lanza(Exception::class, function () use ($c) { $c->iniciarSesion('psanz@ayto.es', 'Trabajo2026!', 'app'); });
    igual(0, (int) $bd->query("SELECT COUNT(*) FROM empleado WHERE usuario_id = 'T-0001'")->fetchColumn(), 'empleado');
    igual([1, null], [(int) $bd->query('SELECT COUNT(*) FROM medicion')->fetchColumn(),
        $bd->query('SELECT portador_id FROM medicion')->fetchColumn() ?: null], 'la medición se queda, sin portador');
    lanza(NoEncontradoException::class, function () use ($c, $admin) { $c->bajaTrabajador($admin, 'T-0001'); });
});

prueba('borrar cuenta: no con un sensor prestado; después borra sus datos', function () {
    [$bd, $c] = nuevas();
    $u = $c->usuarioPorId('U-48213');
    $bd->exec("INSERT INTO prestamo (nodo, usuario_id, punto_reparto_id, inicio, fecha_limite, estado_devolucion)
        VALUES ('RSP-4F7K', 'U-48213', 1, '2026-11-09 08:00:00.000', '2026-11-19 08:00:00.000', 'No devuelto')");
    lanza(ConflictoException::class, function () use ($c, $u) { $c->borrarCuenta($u); });
    $bd->exec("UPDATE prestamo SET estado_devolucion = 'Correcto'");
    $bd->exec("INSERT INTO percepcion (usuario_id, tipo, nivel, lat, lng, direccion, creada) VALUES ('U-48213', 'ruido', 2, 38.96, -0.18, 'C/ Mayor', '2026-11-09 09:00:00.000')");
    $c->borrarCuenta($u);
    igual(null, $c->usuarioPorId('U-48213'));
    igual(0, (int) $bd->query('SELECT COUNT(*) FROM percepcion')->fetchColumn(), 'percepciones');
    igual(null, $bd->query('SELECT usuario_id FROM prestamo')->fetchColumn() ?: null, 'préstamo anonimizado');
    lanza(ProhibidoException::class, function () use ($c) { $c->borrarCuenta($c->usuarioPorId('A-0001')); });
});

prueba('seguimiento: favoritos y alertas se guardan en la cuenta y se recuperan', function () {
    [$bd, $c] = nuevas();
    $u = $c->usuarioPorId('U-48213');
    igual(['favoritos' => [], 'alertas' => []], $c->seguimiento($u));
    $s = $c->guardarSeguimiento($u, ['favoritos' => ['ribera'],
        'alertas' => [['zona' => 'central', 'magnitud' => 'ruido', 'condicion' => 'custom', 'valor' => Logica::RANGO['ruido'][0]],
            ['zona' => 'central', 'magnitud' => 'o3', 'condicion' => 'alto']]]);
    igual(['central', 'ribera'], $s['favoritos'], 'un parque con alerta se sigue aunque no venga en la lista (orden: fecha y nombre)');
    igual(['o3', 'ruido'], array_column($s['alertas'], 'magnitud'));
    igual((float) Logica::RANGO['ruido'][0], $s['alertas'][1]['valor']);
    // otra sesión (otro móvil) ve lo mismo; guardar otra vez sustituye
    igual($s, $c->seguimiento($c->usuarioPorId('U-48213')));
    $s = $c->guardarSeguimiento($u, ['favoritos' => ['molino'], 'alertas' => []]);
    igual(['molino'], $s['favoritos']);
    igual([], $s['alertas']);
});

prueba('seguimiento: zona inexistente, alerta mal hecha o límite fuera de rango, error', function () {
    [, $c] = nuevas();
    $u = $c->usuarioPorId('U-48213');
    lanza(DatosNoValidosException::class, function () use ($c, $u) { $c->guardarSeguimiento($u, ['favoritos' => ['luna']]); });
    lanza(DatosNoValidosException::class, function () use ($c, $u) {
        $c->guardarSeguimiento($u, ['alertas' => [['zona' => 'ribera', 'magnitud' => 'co2', 'condicion' => 'alto']]]); });
    $e = lanza(DatosNoValidosException::class, function () use ($c, $u) {
        $c->guardarSeguimiento($u, ['alertas' => [['zona' => 'ribera', 'magnitud' => 'ruido', 'condicion' => 'custom', 'valor' => 'x']]]); });
    igual('valor', $e->campo);
    igual(['favoritos' => [], 'alertas' => []], $c->seguimiento($u), 'si hay error no se guarda nada');
    lanza(ProhibidoException::class, function () use ($c) { $c->guardarSeguimiento($c->usuarioPorId('A-0001'), []); });
});

prueba('seguimiento: al borrar la cuenta se borran sus favoritos y alertas', function () {
    [$bd, $c] = nuevas();
    $u = $c->usuarioPorId('U-48213');
    $c->guardarSeguimiento($u, ['favoritos' => ['ribera'], 'alertas' => [['zona' => 'ribera', 'magnitud' => 'o3', 'condicion' => 'alto']]]);
    $c->borrarCuenta($u);
    igual(0, (int) $bd->query("SELECT COUNT(*) FROM favorito")->fetchColumn());
    igual(0, (int) $bd->query("SELECT COUNT(*) FROM alerta")->fetchColumn());
});

resumen();
