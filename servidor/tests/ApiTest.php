<?php
// ==============================================================
// Fichero:     ApiTest.php
// Descripción: Tests de integración de la API: arranca el servidor web
//              de PHP con una BD SQLite temporal y hace peticiones HTTP
//              de verdad, como la app y la web.
//              Ejecutar:  php servidor/tests/ApiTest.php
// Autor:       Aaron Blasco Blay
// Fecha:       09/11/2026
// Copyright:   (c) 2026 Aaron Blasco Blay - GTI, UPV
// ==============================================================
// # tipos: Base.php (Valor, Registro, Ausente, Error y capacidades lógicas).

require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/../logica/Logica.php';
require_once __DIR__ . '/proceso_prueba.php';

$fichero = tempnam(sys_get_temp_dir(), 'respira_api_');
$bdp = crearBDPrueba('sqlite:' . $fichero);
crearUsuario($bdp, 'U-48213', 'vecino', 'lucia@correo.es', 'Respira2026', ['nombre' => 'lucia']);
crearUsuario($bdp, 'A-0001', 'admin', 'admin@ayto.es', 'Admin2026!', ['nombre' => 'Ana García']);
crearUsuario($bdp, 'A-0003', 'reparto', 'reparto@ayto.es', 'Reparto2026!', ['nombre' => 'Marta Ruiz']);
crearUsuario($bdp, 'U-48214', 'vecino', 'otro@example.test', 'Bici2026xy');
$bdp = null;
$correo = tempnam(sys_get_temp_dir(), 'respira_correo_');

[$proceso, $BASE] = iniciarServidorPrueba('sqlite:' . $fichero, ['RESPIRA_CORREO_ARCHIVO' => $correo]);

// --------------------------------------------------------------
// # effects: realiza una petición HTTP al servidor de pruebas.
// metodo: Text, ruta: Text, cuerpo: Valor, token: Text | Ausente, cab: Map[Text, Text]
//     -->
//         pedir()
//     <--
//     (codigo: N, datos: Valor)
// --------------------------------------------------------------
function pedir(string $metodo, string $ruta, $cuerpo = null, ?string $token = null, array $cab = []): array {
    global $BASE;
    $h = "Content-Type: application/json\r\n" . ($token ? "X-Respira-Token: $token\r\n" : '');
    foreach ($cab as $k => $v) {
        $h .= "$k: $v\r\n";
    }
    $op = ['http' => ['method' => $metodo, 'ignore_errors' => true, 'header' => $h]];
    if ($cuerpo !== null) {
        $op['http']['content'] = is_string($cuerpo) ? $cuerpo : json_encode($cuerpo);
    }
    $r = file_get_contents($BASE . $ruta, false, stream_context_create($op));
    preg_match('/\s(\d{3})\s/', $http_response_header[0], $m);
    return [(int) $m[1], json_decode($r, true)];
}

$fallos = 0;
$total = 0;
// --------------------------------------------------------------
// # effects: actualiza los contadores de pruebas y escribe el resultado.
// nombre: Text, f: Operacion --> prueba()
// --------------------------------------------------------------
function prueba(string $nombre, callable $f): void {
    global $fallos, $total;
    $total++;
    try {
        $f();
        echo "  ok    $nombre\n";
    } catch (Throwable $e) {
        $fallos++;
        echo "  FALLA $nombre: " . $e->getMessage() . "\n";
    }
}
// --------------------------------------------------------------
// esperado: Valor, real: Valor, que: Text --> igual() --> 0 | Error
// --------------------------------------------------------------
function igual($esperado, $real, string $que = ''): void {
    if ($esperado !== $real) {
        throw new Exception("$que: esperaba " . var_export($esperado, true) . ' y salió ' . var_export($real, true));
    }
}

// --------------------------------------------------------------
// v: Valor, que: Text --> cierto() --> 0 | Error
// --------------------------------------------------------------
function cierto($v, string $que = ''): void {
    if ($v !== true) {
        throw new Exception("$que: no se cumple");
    }
}

$Z = json_decode(file_get_contents(__DIR__ . '/zonas_prueba.json'), true);
$ahora = time() * 1000;
$m = ['nodo' => 'RSP-4F7K', 'tipo' => 11, 'valor' => 0.045, 'contador' => 3, 'medida_en' => $ahora - 60000,
    'lat' => $Z['central'][0], 'lng' => $Z['central'][1], 'precision' => 6, 'rssi' => -61];

echo "ApiTest\n";
try {
    prueba('GET /estado responde 200', function () {
        [$c, $j] = pedir('GET', '/estado');
        igual(200, $c, 'código');
        igual(true, $j['ok'], 'ok');
    });
    prueba('POST /mediciones guarda (201) y devuelve la zona', function () use ($m) {
        [$c, $j] = pedir('POST', '/mediciones', $m);
        igual(201, $c, 'código');
        igual('central', $j['zona'], 'zona');
        igual('o3', $j['magnitud'], 'magnitud');
    });
    prueba('el mismo anuncio otra vez da 409', function () use ($m) {
        [$c] = pedir('POST', '/mediciones', $m);
        igual(409, $c, 'código');
    });
    prueba('datos no válidos dan 400 y JSON roto también', function () use ($m) {
        igual(400, pedir('POST', '/mediciones', array_merge($m, ['valor' => 9]))[0], 'fuera de rango');
        igual(400, pedir('POST', '/mediciones', array_merge($m, ['lat' => 40.4168, 'lng' => -3.7038]))[0], 'fuera de las zonas');
        igual(400, pedir('POST', '/mediciones', '{roto')[0], 'json');
    });
    prueba('un sensor que no existe da 404', function () use ($m) {
        igual(404, pedir('POST', '/mediciones', array_merge($m, ['nodo' => 'RSP-ZZZZ']))[0], 'código');
    });
    prueba('POST de un lote', function () use ($m) {
        [$c, $j] = pedir('POST', '/mediciones', ['mediciones' => [
            array_merge($m, ['tipo' => 12, 'valor' => 22.5]), array_merge($m, ['tipo' => 13, 'valor' => 61.2]), $m]]);
        igual(201, $c, 'código');
        igual(2, $j['guardadas'], 'guardadas');
        igual(1, $j['repetidas'], 'repetidas');
    });
    prueba('GET /zonas trae la media de Parque Central', function () use ($m) {
        [$c, $j] = pedir('GET', '/zonas');
        igual(200, $c, 'código');
        $central = array_values(array_filter($j, fn($z) => $z['id'] === 'central'))[0];
        igual(0.045, $central['o3'], 'o3');
        igual(22.5, $central['temp'], 'temp');
        igual(61.2, $central['ruido'], 'ruido');
        igual(true, $central['hace_min'] >= 1 && $central['hace_min'] <= 60, 'antigüedad reciente');
        igual(Logica::fechaISO($m['medida_en']), $central['detalle']['o3']['momento'], 'fecha exacta de lectura');
        igual('reciente', $central['detalle']['o3']['estado'], 'estado');
    });
    prueba('GET /zonas/central/serie?magnitud=o3&periodo=24h', function () {
        [$c, $j] = pedir('GET', '/zonas/central/serie?magnitud=o3&periodo=24h');
        igual(200, $c, 'código');
        igual(48, count($j['valores']), 'tramos');
        igual(0.045, $j['valores'][47], 'último');
    });
    prueba('serie de una zona que no existe da 404', function () {
        igual(404, pedir('GET', '/zonas/nada/serie')[0], 'código');
    });
    prueba('GET /nodos y /nodos/RSP-4F7K', function () {
        [$c, $j] = pedir('GET', '/nodos');
        igual(200, $c, 'código');
        igual('RSP-4F7K', $j[0]['codigo'], 'codigo');
        [$c, $n] = pedir('GET', '/nodos/RSP-4F7K');
        igual(61.2, $n['ultima']['ruido'], 'ruido');
    });
    prueba('también vale index.php?ruta=/zonas', function () {
        igual(200, pedir('GET', '?ruta=/zonas')[0], 'código');
    });
    prueba('ruta desconocida da 404', function () {
        igual(404, pedir('GET', '/nada')[0], 'código');
    });

    // ---------------- cuentas, sesiones y permisos ----------------
    $TOK = [];
    prueba('POST /sesiones: 201 con token; 401 si la contraseña no es', function () use (&$TOK) {
        [$c, $j] = pedir('POST', '/sesiones', ['email' => 'lucia@correo.es', 'clave' => 'Respira2026', 'cliente' => 'app']);
        igual(201, $c, 'código');
        igual('U-48213', $j['usuario']['id']);
        $TOK['lucia'] = $j['token'];
        [$c, $j] = pedir('POST', '/sesiones', ['email' => 'admin@ayto.es', 'clave' => 'mal', 'cliente' => 'web']);
        igual([401, 'Correo o contraseña incorrectos.'], [$c, $j['error']]);
        [, $j] = pedir('POST', '/sesiones', ['email' => 'admin@ayto.es', 'clave' => 'Admin2026!', 'cliente' => 'web']);
        $TOK['admin'] = $j['token'];
        [, $j] = pedir('POST', '/sesiones', ['email' => 'reparto@ayto.es', 'clave' => 'Reparto2026!', 'cliente' => 'web']);
        $TOK['reparto'] = $j['token'];
        igual(403, pedir('POST', '/sesiones', ['email' => 'lucia@correo.es', 'clave' => 'Respira2026', 'cliente' => 'web'])[0], 'vecina en la web');
    });
    prueba('el token vale en X-Respira-Token y en Authorization: Bearer', function () use (&$TOK) {
        igual(200, pedir('GET', '/yo', null, $TOK['lucia'])[0]);
        igual(200, pedir('GET', '/yo', null, null, ['Authorization' => 'Bearer ' . $TOK['lucia']])[0]);
        igual(401, pedir('GET', '/yo')[0], 'sin token');
        igual(401, pedir('GET', '/panel/nodos', null, 'inventado')[0], 'token falso');
    });
    prueba('PUT /yo/seguimiento guarda favoritos y alertas; GET /yo los devuelve con el recorrido de hoy', function () {
        global $TOK;
        [$c, $j] = pedir('PUT', '/yo/seguimiento', ['favoritos' => ['ribera'],
            'alertas' => [['zona' => 'ribera', 'magnitud' => 'o3', 'condicion' => 'alto']]], $TOK['lucia']);
        igual(200, $c);
        igual(['ribera'], $j['favoritos']);
        [, $yo] = pedir('GET', '/yo', null, $TOK['lucia']);
        igual(['ribera'], $yo['seguimiento']['favoritos']);
        igual('alto', $yo['seguimiento']['alertas'][0]['condicion']);
        igual(['inicio', 'fin', 'duracion_min', 'distancia_m', 'lecturas', 'parques'], array_keys($yo['cuenta']['hoy']['recorrido']));
        igual(400, pedir('PUT', '/yo/seguimiento', ['favoritos' => ['luna']], $TOK['lucia'])[0]);
        igual(401, pedir('PUT', '/yo/seguimiento', ['favoritos' => []])[0]);
    });
    prueba('POST /usuarios: registro 201; errores por campo 400', function () {
        [$c, $j] = pedir('POST', '/usuarios', ['nombre' => 'marcos', 'email' => 'marcos@correo.es', 'clave' => 'Bici2026xy', 'acepta' => true]);
        igual(201, $c);
        igual(['estado' => 'pendiente_verificacion', 'correo_enviado' => false], $j);
        [$c, $j] = pedir('POST', '/usuarios', ['nombre' => 'marcos', 'email' => 'x', 'clave' => '1', 'acepta' => false]);
        igual([400, ['nombre', 'email', 'clave', 'acepta']], [$c, array_keys($j['errores'])]);
    });
    prueba('POST /usuarios: ni la clave débil ni los tipos JSON no textuales crean cuentas', function () {
        $datos = ['nombre' => 'carmen', 'email' => 'carmen@example.test', 'acepta' => true];
        foreach (['abcd12345', 'abcdefghij', '1234567890', 'CaRmEn1234', 1.234567890123e100, true, [], (object) [], null] as $clave) {
            [$c, $j] = pedir('POST', '/usuarios', $datos + ['clave' => $clave]);
            igual([400, ['clave']], [$c, array_keys($j['errores'])]);
        }
        igual(400, pedir('POST', '/usuarios', $datos)[0]);
        igual(201, pedir('POST', '/usuarios', $datos + ['clave' => 'abcd123456'])[0], 'los intentos rechazados no crearon la cuenta');
    });
    prueba('panel: préstamo desde reparto y la app de Lucía ya lo ve', function () use (&$TOK) {
        igual(403, pedir('GET', '/panel/trabajadores', null, $TOK['reparto'])[0], 'reparto no ve trabajadores');
        [$c, $j] = pedir('POST', '/panel/prestamos', ['usuario' => 'U-48213', 'codigo' => 'RSP-4F7K', 'punto' => 1], $TOK['reparto']);
        igual([201, 'Biblioteca Central', 'No devuelto'], [$c, $j['punto'], $j['estado_devolucion']]);
        [$c, $j] = pedir('POST', '/yo/sensor', ['codigo' => 'rsp-4f7k'], $TOK['lucia']);
        igual([200, 'RSP-4F7K'], [$c, $j['codigo']]);
        [, $j] = pedir('GET', '/yo', null, $TOK['lucia']);
        igual('RSP-4F7K', $j['prestamo']['codigo']);
        cierto(strtotime($j['prestamo']['hasta']) - strtotime($j['prestamo']['desde']) === 10 * 86400, 'plazo de 10 días');
        igual(400, pedir('POST', '/panel/prestamos', ['usuario' => 'U-48213', 'codigo' => 'RSP-4F7K'], $TOK['reparto'])[0], 'repetido');
    });
    prueba('POST /mediciones con sesión: el portador es quien lleva el sensor', function () use (&$TOK, $m) {
        global $fichero;
        pedir('POST', '/mediciones', array_merge($m, ['valor' => 0.077, 'medida_en' => (int) round(microtime(true) * 1000)]), $TOK['lucia']);
        $bd = new PDO('sqlite:' . $fichero);
        igual('U-48213', $bd->query('SELECT portador_id FROM medicion WHERE valor = 0.077')->fetchColumn());
    });
    prueba('GET /yo/recorrido: privado, por día o por intervalo y sensor', function () use (&$TOK) {
        global $fichero;
        $ruta = '/yo/recorrido?fecha=2026-11-08';
        igual(401, pedir('GET', $ruta)[0]);
        igual(403, pedir('GET', $ruta, null, $TOK['reparto'])[0]);
        igual(400, pedir('GET', '/yo/recorrido?fecha=2026-02-30', null, $TOK['lucia'])[0]);
        $bd = new PDO('sqlite:' . $fichero);
        $st = $bd->prepare("INSERT INTO medicion (id_nodo, tipo, valor, fecha_medicion, lat, lng, zona_id, portador_id, origen)
            VALUES ('RSP-4F7K', 'temp', ?, ?, 38.9628, ?, 'centro', ?, 'simulado')");
        $inicio = Base::inicioDia('2026-11-08') + 3600000;
        foreach ([22, 27, 35, 29, 22] as $i => $valor) {
            $st->execute([$valor, Base::fechaBD($inicio + $i * 60000), -0.204 + $i * 0.0005, 'U-48213']);
        }
        $st->execute([45, Base::fechaBD($inicio + 120000), -0.204, null]);
        $bd->exec("INSERT INTO medicion (id_nodo, tipo, valor, fecha_medicion, lat, lng, zona_id, portador_id, origen)
            VALUES ('RSP-4F7K', 'ruido', 70, '2026-11-08 01:00:00.000', 38.9628, -0.204, 'centro', 'U-48213', 'simulado'),
                   ('RSP-4F7K', 'o3', 0.08, '2026-11-08 01:01:00.000', 38.9628, -0.204, 'centro', 'U-48213', 'simulado')");
        [$c, $dia] = pedir('GET', $ruta, null, $TOK['lucia']);
        igual([200, 5, 4], [$c, $dia['lecturas'], $dia['duracion_min']]);
        igual([22.0, 27.0, 35.0, 29.0, 22.0], array_column($dia['mediciones'], 'valor'));
        $pico = $dia['mediciones'][2];
        igual([$inicio + 120000, 'simulado', 38.9628, -0.203], [$pico['momento'], $pico['origen'], $pico['lat'], $pico['lng']]);
        $desde = $inicio + 60000;
        $hasta = $inicio + 120000;
        [$c, $tramo] = pedir('GET', "/yo/recorrido?desde=$desde&hasta=$hasta&nodo=RSP-4F7K", null, $TOK['lucia']);
        igual([200, 2, 1], [$c, $tramo['lecturas'], $tramo['duracion_min']]);
        igual([27.0, 35.0], array_column($tramo['mediciones'], 'valor'));
    });
    prueba('percepciones: publicar, editar (PUT), borrar (DELETE) y 403 para otros', function () use (&$TOK) {
        [$c, $p] = pedir('POST', '/percepciones', ['tipo' => 'ruido', 'nivel' => 2, 'lat' => 38.9637, 'lng' => -0.1865, 'direccion' => 'C/ Mayor, 43'], $TOK['lucia']);
        igual([201, true], [$c, $p['mia']]);
        [, $l] = pedir('GET', '/percepciones');
        igual(false, $l[0]['mia'], 'sin sesión no es mía');
        [$c, $e] = pedir('PUT', '/percepciones/' . $p['id'], ['tipo' => 'aire', 'nivel' => 3], $TOK['lucia']);
        igual([200, 'aire'], [$c, $e['tipo']]);
        [$c, $r] = pedir('POST', '/sesiones', ['email' => 'otro@example.test', 'clave' => 'Bici2026xy']);
        igual(201, $c, 'otra cuenta habilitada');
        igual(403, pedir('DELETE', '/percepciones/' . $p['id'], null, $r['token'])[0], 'de otra persona');
        igual(200, pedir('POST', '/percepciones/' . $p['id'], null, $TOK['lucia'], ['X-HTTP-Method-Override' => 'DELETE'])[0], 'override');
        igual(0, count(pedir('GET', '/percepciones')[1]));
    });
    prueba('canje sin puntos da 409; regalos públicos', function () use (&$TOK) {
        [$c, $l] = pedir('GET', '/regalos');
        igual([200, 3], [$c, count(array_filter($l, fn($g) => $g['stock'] > 0))]);
        igual(409, pedir('POST', '/canjes', ['regalo' => 'g2'], $TOK['lucia'])[0]);
    });
    prueba('trabajador: alta con correo; el enlace del correo cambia la contraseña', function () use (&$TOK) {
        global $correo;
        $datos = ['nombre' => 'Pablo Sanz Gil', 'email' => 'psanz@ayto.es', 'num_empleado' => '104233', 'servicio' => 'Limpieza viaria'];
        foreach (['corta', 'PSANZ12345', 1.234567890123e100, true, [], (object) [], null] as $clave) {
            [$c, $j] = pedir('POST', '/panel/trabajadores', $datos + ['clave' => $clave], $TOK['admin']);
            igual([400, ['clave']], [$c, array_keys($j['errores'])]);
        }
        igual(400, pedir('POST', '/panel/trabajadores', $datos, $TOK['admin'])[0]);
        igual(403, pedir('POST', '/panel/trabajadores', $datos + ['clave' => true], $TOK['reparto'])[0]);
        igual('', file_get_contents($correo), 'las altas rechazadas no envían correo');
        [$c, $j] = pedir('POST', '/panel/trabajadores', $datos + ['clave' => 'Trabajo2026!'], $TOK['admin']);
        igual([201, 'T-0001', true], [$c, $j['trabajador']['id'], $j['correo_enviado']]);
        cierto(!isset($j['enlace']) && !isset($j['token']), 'el enlace solo va en el correo');
        [$c, $s] = pedir('POST', '/sesiones', ['email' => 'psanz@ayto.es', 'clave' => 'Trabajo2026!']);
        igual(201, $c);
        igual(200, pedir('GET', '/yo', null, $s['token'])[0]);
        igual(404, pedir('PUT', '/yo/clave', ['clave' => 'Personal2468!'], $s['token'])[0]);
        igual(503, pedir('POST', '/recuperaciones', ['email' => 'psanz@ayto.es'])[0], 'sin transporte configurado');
        cierto(preg_match('~#clave/([0-9a-f]{64})~', (string) file_get_contents($correo), $m) === 1, 'correo con enlace');
        [$c, $v] = pedir('GET', '/enlaces/' . $m[1]);
        igual([200, 'valido', 'T-0001'], [$c, $v['estado'], $v['id']]);
        igual(200, pedir('POST', '/enlaces/' . $m[1], ['clave' => 'Personal2468!'])[0]);
        igual(201, pedir('POST', '/sesiones', ['email' => 'psanz@ayto.es', 'clave' => 'Personal2468!'])[0]);
        igual(404, pedir('POST', '/enlaces/' . $m[1], ['clave' => 'Otra2468!xx'])[0], 'un solo uso');
        igual(404, pedir('POST', '/panel/trabajadores/T-0001/enlace', [], $TOK['admin'])[0], 'la ruta de reenviar ya no existe');
        // Baja: solo administración; su sesión de la app deja de valer
        [, $s2] = pedir('POST', '/sesiones', ['email' => 'psanz@ayto.es', 'clave' => 'Personal2468!']);
        igual(403, pedir('DELETE', '/panel/trabajadores/T-0001', null, $TOK['reparto'])[0]);
        igual(200, pedir('DELETE', '/panel/trabajadores/T-0001', null, $TOK['admin'])[0]);
        igual(401, pedir('GET', '/yo', null, $s2['token'])[0], 'la baja cierra su sesión');
        igual(404, pedir('DELETE', '/panel/trabajadores/T-0001', null, $TOK['admin'])[0]);
    });
    prueba('aviso emitido: se registra una vez y el historial lo devuelve sin identidad de usuario', function () use (&$TOK) {
        [, $zonas] = pedir('GET', '/zonas');
        $zonas = array_column($zonas, 'detalle', 'id');
        $lectura = $zonas['central']['o3'];
        igual('reciente', $lectura['estado']);
        $seguimiento = ['alertas' => [['zona' => 'central', 'magnitud' => 'o3', 'condicion' => 'custom', 'valor' => 0.020]]];
        igual(200, pedir('PUT', '/yo/seguimiento', $seguimiento, $TOK['lucia'])[0]);
        $aviso = ['zona' => 'central', 'magnitud' => 'o3', 'valor' => $lectura['valor'],
            'momento' => str_replace('.000Z', 'Z', $lectura['momento']), 'origen' => $lectura['origen']];
        igual(200, pedir('POST', '/yo/alertas/emitidas', $aviso, $TOK['lucia'])[0]);
        igual(200, pedir('POST', '/yo/alertas/emitidas', $aviso, $TOK['lucia'])[0]);
        [, $serie] = pedir('GET', '/zonas/central/serie?magnitud=o3');
        igual(1, count($serie['eventos']['avisos']));
        igual($lectura['momento'], $serie['eventos']['avisos'][0]['momento']);
        cierto(!isset($serie['eventos']['avisos'][0]['usuario_id']));
    });
    prueba('cerrar sesión: el token deja de valer', function () use (&$TOK) {
        [, $j] = pedir('POST', '/sesiones', ['email' => 'admin@ayto.es', 'clave' => 'Admin2026!', 'cliente' => 'web']);
        igual(200, pedir('DELETE', '/sesiones', null, $j['token'])[0]);
        igual(401, pedir('GET', '/panel/nodos', null, $j['token'])[0]);
    });
    prueba('CORS: deja pasar la cabecera del token y PUT/DELETE', function () {
        global $BASE;
        $h = get_headers($BASE . '/estado', true);
        cierto(strpos($h['Access-Control-Allow-Headers'], 'X-Respira-Token') !== false, 'cabecera');
        cierto(strpos($h['Access-Control-Allow-Methods'], 'DELETE') !== false, 'métodos');
    });
} finally {
    proc_terminate($proceso);
    proc_close($proceso);
    @unlink($fichero);
    @unlink($correo);
}
echo "\n" . ($total - $fallos) . " de $total tests correctos\n";
exit($fallos ? 1 : 0);
