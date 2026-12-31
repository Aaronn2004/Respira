<?php
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }

require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/mini_test.php';
require_once __DIR__ . '/proceso_prueba.php';
require_once __DIR__ . '/../logica/Cuentas.php';

function pedirVerificacion(string $metodo, string $ruta, array $datos = [], array $cabeceras = []): array {
    global $base;
    $op = ['http' => ['method' => $metodo, 'ignore_errors' => true, 'timeout' => 5,
        'header' => implode("\r\n", array_merge(['Content-Type: application/json'], $cabeceras))]];
    if ($metodo !== 'GET') {
        $op['http']['content'] = json_encode($datos, JSON_THROW_ON_ERROR);
    }
    $respuesta = file_get_contents($base . $ruta, false, stream_context_create($op));
    preg_match('/\s(\d{3})\s/', $http_response_header[0], $m);
    return [(int) $m[1], json_decode($respuesta, true)];
}

$dir = directorioRecuperacionPrueba();
$dsn = 'sqlite:' . $dir . '/datos.sqlite';
$bd = crearBDPrueba($dsn);
crearUsuario($bd, 'A-0001', 'admin', 'panel@example.test', 'Antigua123!');
crearUsuario($bd, 'T-0001', 'trabajador', 'personal@example.test', 'Antigua123!');
crearUsuario($bd, 'U-10001', 'vecino', 'existente@example.test', 'vieja123');
$archivo = $dir . '/correo.txt';
file_put_contents($archivo, '');
[$proceso, $base] = iniciarServidorPrueba($dsn, ['RESPIRA_CORREO_ARCHIVO' => $archivo,
    'RESPIRA_VERIFICACION_URL_WEB' => 'http://127.0.0.1:5500/respira/web/']);
$registro = ['nombre' => 'ciudadana', 'email' => 'ciudadana@example.test', 'clave' => 'Validacion2026!', 'acepta' => true];
$login = array_intersect_key($registro, array_flip(['email', 'clave']));
$pendiente = ['error' => 'Debes verificar tu correo electrónico.', 'codigo' => 'CORREO_PENDIENTE'];
$neutro = [202, ['estado' => 'solicitud_recibida']];

echo "VerificacionApiTest\n";
try {
    prueba('HTTP registro pendiente, duplicado, cliente y credenciales sin sesión', function () use ($registro, $login, $pendiente, $bd) {
        $alta = pedirVerificacion('POST', '/usuarios', $registro + ['rol' => 'admin', 'correo_pendiente_desde' => null],
            ['Host: inesperado.example.test']);
        cierto($alta === [201, ['estado' => 'pendiente_verificacion', 'correo_enviado' => true]], 'registro sin token ni perfil');
        $u = $bd->query("SELECT * FROM usuario WHERE email='ciudadana@example.test'")->fetch(PDO::FETCH_ASSOC);
        igual('vecino', $u['rol']);
        igual($u['alta'], $u['correo_pendiente_desde']);
        igual(400, pedirVerificacion('POST', '/usuarios', array_replace($registro, ['clave' => 'Cambio2026!']))[0]);
        igual([403, $pendiente], pedirVerificacion('POST', '/sesiones', $login));
        [$codigo, $datos] = pedirVerificacion('POST', '/sesiones', $login + ['cliente' => 'web']);
        igual(403, $codigo);
        cierto(!isset($datos['codigo']), 'el permiso de cliente se evalúa primero');
        $error = pedirVerificacion('POST', '/sesiones', array_replace($login, ['clave' => 'Cambio2026!']));
        igual(401, $error[0]);
        igual($error, pedirVerificacion('POST', '/sesiones', array_replace($login, ['email' => 'nadie@example.test'])));
        igual(0, (int) $bd->query("SELECT COUNT(*) FROM token WHERE tipo IN ('app', 'web')")->fetchColumn());
    });
    prueba('HTTP captura, link confiable, POST confirma, reuso falla y login funciona', function () use ($archivo, $login, $bd) {
        $mensaje = file_get_contents($archivo);
        cierto(str_contains($mensaje, 'Confirma tu correo electrónico en Respira'));
        cierto(str_contains($mensaje, 'Confirmar correo') && str_contains($mensaje, '<!doctype html>')
            && str_contains($mensaje, '24 horas') && str_contains($mensaje, 'ignora este correo'));
        cierto(!str_contains($mensaje, 'inesperado.example.test'));
        cierto(preg_match('~http://127\.0\.0\.1:5500/respira/web/verificar\.html#(U-\d{5}\.[a-f0-9]{64})~', $mensaje, $m) === 1);
        $token = $m[1];
        $guardado = $bd->query("SELECT token_hash FROM token WHERE tipo='verificar'")->fetchColumn();
        cierto(strlen($guardado) === 64 && !str_contains($token, $guardado), 'solo se guarda un hash');
        igual(405, pedirVerificacion('GET', '/verificaciones')[0]);
        igual(400, pedirVerificacion('POST', '/verificaciones')[0]);
        igual(400, pedirVerificacion('POST', '/verificaciones', ['token' => []])[0]);
        igual(400, pedirVerificacion('POST', '/verificaciones', ['token' => $token . 'x'])[0]);
        igual(404, pedirVerificacion('POST', '/enlaces/validar', ['token' => $token])[0]);
        igual(401, pedirVerificacion('GET', '/yo', [], ['X-Respira-Token: ' . $token])[0]);
        igual([200, ['ok' => true]], pedirVerificacion('POST', '/verificaciones', ['token' => $token]));
        igual(0, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn(), 'confirmar no crea sesión');
        igual(400, pedirVerificacion('POST', '/verificaciones', ['token' => $token])[0]);
        [$estado, $sesion] = pedirVerificacion('POST', '/sesiones', $login);
        igual(201, $estado);
        cierto(is_string($sesion['token'] ?? null) && strlen($sesion['token']) === 64, 'token de sesión posterior');
        igual(200, pedirVerificacion('GET', '/yo', [], ['X-Respira-Token: ' . $sesion['token']])[0]);
    });
    prueba('HTTP login compatible para vecino existente, trabajador y administrador', function () {
        foreach ([
            ['email' => 'existente@example.test', 'clave' => 'vieja123', 'cliente' => 'app'],
            ['email' => 'personal@example.test', 'clave' => 'Antigua123!', 'cliente' => 'app'],
            ['email' => 'panel@example.test', 'clave' => 'Antigua123!', 'cliente' => 'web'],
        ] as $datos) {
            igual(201, pedirVerificacion('POST', '/sesiones', $datos)[0]);
        }
    });
    prueba('HTTP reenvía a una cuenta pendiente autenticada sin abrir otra sesión', function () use ($bd, $archivo, $neutro) {
        $datos = ['email' => 'reenvio@example.test', 'clave' => 'Validacion2026!'];
        $u = (new Cuentas($bd))->registrar('reenvio', $datos['email'], $datos['clave'], true);
        $antes = filesize($archivo);
        igual($neutro, pedirVerificacion('POST', '/verificaciones/reenviar', $datos));
        $mensaje = file_get_contents($archivo, false, null, $antes);
        cierto(str_contains($mensaje, $datos['email']) && preg_match('/#(U-[0-9]{5}\.[a-f0-9]{64})/', $mensaje, $m) === 1);
        igual(403, pedirVerificacion('POST', '/sesiones', $datos)[0]);
        $q = $bd->prepare('SELECT tipo FROM token WHERE usuario_id = ?');
        $q->execute([$u['id']]);
        igual(['verificar'], $q->fetchAll(PDO::FETCH_COLUMN));
        igual([200, ['ok' => true]], pedirVerificacion('POST', '/verificaciones', ['token' => $m[1]]));
    });
    prueba('HTTP envío fallido conserva la cuenta pendiente y el reenvío es neutro y limitado por IP', function () use ($archivo, $bd, $neutro) {
        unlink($archivo); // El transporte de pruebas no crea archivos de captura.
        $datos = ['email' => 'sinenvio@example.test', 'clave' => 'Validacion2026!'];
        igual([201, ['estado' => 'pendiente_verificacion', 'correo_enviado' => false]], pedirVerificacion('POST', '/usuarios',
            $datos + ['nombre' => 'sinenvio', 'acepta' => true]));
        igual(403, pedirVerificacion('POST', '/sesiones', $datos)[0]);
        igual(0, (int) $bd->query("SELECT COUNT(*) FROM token WHERE tipo='verificar'")->fetchColumn());
        file_put_contents($archivo, '');
        igual($neutro, pedirVerificacion('POST', '/verificaciones/reenviar', $datos), 'en enfriamiento');
        for ($i = 1; $i <= 10; $i++) {
            igual($neutro, pedirVerificacion('POST', '/verificaciones/reenviar',
                array_replace($datos, ['clave' => 'Incorrecta2026'])));
        }
        igual(429, pedirVerificacion('POST', '/verificaciones/reenviar', $datos, ['X-Forwarded-For: 192.0.2.1'])[0]);
        igual('', file_get_contents($archivo));
    });
} finally {
    proc_terminate($proceso);
    proc_close($proceso);
    $bd = null;
}
resumen();
