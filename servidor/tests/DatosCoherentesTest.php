<?php
// ==============================================================
// Fichero:     DatosCoherentesTest.php
// Descripción: De extremo a extremo: lo que mide el sensor, la app lo envía
//              a la API (POST /mediciones) y se guarda en la BD. Después, lo
//              que leen la web y la app sale de esas MISMAS filas:
//              mapa por zonas (GET /zonas), mapa de calor (GET /mapa-calor),
//              gráfica de la zona (GET /zonas/{id}/serie) e historial del
//              recorrido (GET /yo). Comprueba que los números coinciden.
//              Ejecutar:  php servidor/tests/DatosCoherentesTest.php
// ==============================================================
require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/../logica/Logica.php';
require_once __DIR__ . '/../logica/Puntos.php';
require_once __DIR__ . '/mini_test.php';
require_once __DIR__ . '/proceso_prueba.php';

$fichero = tempnam(sys_get_temp_dir(), 'respira_coherente_');
$bd = crearBDPrueba('sqlite:' . $fichero);
crearUsuario($bd, 'U-48213', 'vecino', 'lucia@correo.es', 'Respira2026', ['nombre' => 'lucia']);
crearUsuario($bd, 'A-0003', 'reparto', 'reparto@ayto.es', 'Reparto2026!', ['nombre' => 'Marta Ruiz']);
// Segundo sensor (un autobús) que pasa por el mismo parque: sin él, el mapa de calor oculta las
// celdas recientes de un solo sensor para no poder seguir a quien lo lleva.
$bd->exec("INSERT INTO nodo (codigo, tipo, magnitudes, estado, ayuntamiento_id) VALUES ('RSP-9C2D', 'autobus', 'o3,temp,ruido', 'disponible', 'gandia')");
$bd = null;
[$proceso, $BASE] = iniciarServidorPrueba('sqlite:' . $fichero);

function pedir(string $metodo, string $ruta, $cuerpo = null, ?string $token = null): array {
    global $BASE;
    $op = ['http' => ['method' => $metodo, 'ignore_errors' => true,
        'header' => "Content-Type: application/json\r\n" . ($token ? "X-Respira-Token: $token\r\n" : '')]];
    if ($cuerpo !== null) { $op['http']['content'] = json_encode($cuerpo); }
    $r = file_get_contents($BASE . $ruta, false, stream_context_create($op));
    preg_match('/\s(\d{3})\s/', $http_response_header[0], $m);
    return [(int) $m[1], json_decode($r, true)];
}
$media = fn(array $v, int $d) => round(array_sum($v) / count($v), $d);

// Paseo de Lucía por el Parc del Clot de la Mota: 30 anuncios, uno cada 50 s, que acaba hace 1 min.
$ahora = (int) round(microtime(true) * 1000);
$A = [39.0025, -0.1670]; $B = [39.0030, -0.1662];
$paseo = [];
for ($k = 0; $k < 30; $k++) {
    $paseo[] = ['t' => $ahora - 60000 - (29 - $k) * 50000, 'lat' => round($A[0] + ($B[0] - $A[0]) * $k / 29, 6),
        'lng' => round($A[1] + ($B[1] - $A[1]) * $k / 29, 6),
        'o3' => round(0.050 + 0.0007 * $k, 3), 'temp' => round(24.0 + 0.05 * $k, 1), 'ruido' => round(50 + 0.4 * $k, 1)];
}
$lote = function (string $nodo, array $paseo, float $extra = 0) {
    $out = [];
    foreach ($paseo as $p) {
        foreach ([11 => 'o3', 12 => 'temp', 13 => 'ruido'] as $tipo => $mag) {
            $out[] = ['nodo' => $nodo, 'tipo' => $tipo, 'valor' => $mag === 'o3' ? $p[$mag] : $p[$mag] + $extra,
                'medida_en' => $p['t'], 'lat' => $p['lat'], 'lng' => $p['lng'], 'precision' => 5, 'rssi' => -60];
        }
    }
    return $out;
};

echo "DatosCoherentesTest\n";
$TOK = [];
try {
    prueba('la app de Lucía tiene el sensor RSP-4F7K prestado', function () use (&$TOK) {
        $TOK['lucia'] = pedir('POST', '/sesiones', ['email' => 'lucia@correo.es', 'clave' => 'Respira2026', 'cliente' => 'app'])[1]['token'];
        $TOK['reparto'] = pedir('POST', '/sesiones', ['email' => 'reparto@ayto.es', 'clave' => 'Reparto2026!', 'cliente' => 'web'])[1]['token'];
        igual(201, pedir('POST', '/panel/prestamos', ['usuario' => 'U-48213', 'codigo' => 'RSP-4F7K', 'punto' => 1], $TOK['reparto'])[0]);
        igual(200, pedir('POST', '/yo/sensor', ['codigo' => 'RSP-4F7K'], $TOK['lucia'])[0]);
        // El préstamo fue antes del paseo (la API lo crea «ahora»): solo cuentan las lecturas medidas con el sensor ya prestado.
        global $fichero;
        (new PDO('sqlite:' . $fichero))->exec("UPDATE prestamo SET inicio = '" . Logica::fechaBD((int) round(microtime(true) * 1000) - 2 * 3600000) . "' WHERE nodo = 'RSP-4F7K'");
    });
    prueba('la app envía el paseo y la BD lo guarda en el Clot', function () use (&$TOK, $lote, $paseo, $fichero) {
        [$c, $j] = pedir('POST', '/mediciones', ['mediciones' => $lote('RSP-4F7K', $paseo)], $TOK['lucia']);
        igual([201, 90, []], [$c, $j['guardadas'], $j['errores']], 'sensor de Lucía');
        [$c, $j] = pedir('POST', '/mediciones', ['mediciones' => $lote('RSP-9C2D', $paseo, 0.1)]);
        igual([201, 90, []], [$c, $j['guardadas'], $j['errores']], 'sensor del autobús');
        $bd = new PDO('sqlite:' . $fichero);
        igual(['clot'], $bd->query("SELECT DISTINCT zona_id FROM medicion")->fetchAll(PDO::FETCH_COLUMN), 'todas en el Clot');
        igual(90, (int) $bd->query("SELECT COUNT(*) FROM medicion WHERE portador_id = 'U-48213'")->fetchColumn(), 'portadora: Lucía');
    });
    // Valores esperados = media de TODO lo guardado (los dos sensores) en la última hora
    $todo = ['o3' => array_merge(array_column($paseo, 'o3'), array_column($paseo, 'o3')),
        'temp' => array_merge(array_column($paseo, 'temp'), array_map(fn($v) => $v + 0.1, array_column($paseo, 'temp'))),
        'ruido' => array_merge(array_column($paseo, 'ruido'), array_map(fn($v) => $v + 0.1, array_column($paseo, 'ruido')))];
    $esperado = ['o3' => $media($todo['o3'], 3), 'temp' => $media($todo['temp'], 1), 'ruido' => $media($todo['ruido'], 1)];
    prueba('mapa por zonas (web y app): el Clot muestra la media de lo enviado', function () use ($esperado) {
        [$c, $j] = pedir('GET', '/zonas');
        $clot = array_values(array_filter($j, fn($z) => $z['id'] === 'clot'))[0];
        foreach ($esperado as $m => $v) { igual($v, $clot[$m], "zona $m"); igual('reciente', $clot['detalle'][$m]['estado'], "estado $m"); }
        igual(60, $clot['n'], 'lecturas de la última hora');
    });
    prueba('mapa de puntos (web y app): el paseo sale al terminar, un punto por minuto', function () use (&$TOK, $paseo) {
        [$c, $j] = pedir('GET', '/mapa-calor');
        igual([200, []], [$c, $j['celdas']], 'mientras se anda no se publica nada');
        igual(401, pedir('POST', '/recorridos/fin', ['nodo' => 'RSP-4F7K'])[0], 'sin sesión no se puede terminar');
        igual(400, pedir('POST', '/recorridos/fin', ['nodo' => 'RSP-9C2D'], $TOK['lucia'])[0], 'solo el sensor que lleva');
        igual(200, pedir('POST', '/recorridos/fin', ['nodo' => 'RSP-4F7K'], $TOK['lucia'])[0], 'Lucía pulsa Terminar');
        [$c, $j] = pedir('GET', '/mapa-calor');
        igual([20, 'minutos'], [$j['celda_m'], $j['tipo']], 'círculos de 20 m');
        $minutos = count(array_unique(array_map(fn($p) => intdiv($p['t'], 60000), $paseo)));
        igual($minutos, count($j['celdas']), 'un punto por minuto del paseo (el autobús sigue andando)');
        $suma = 0; $n = 0;
        foreach ($j['celdas'] as $celda) {
            cierto($celda['lat'] >= 39.0025 && $celda['lat'] <= 39.0030 && $celda['lng'] >= -0.1670 && $celda['lng'] <= -0.1662, 'punto sobre el paseo');
            cierto(!isset($celda['nodo']) && !isset($celda['portador']) && !isset($celda['hora']), 'sin quién ni cuándo');
            $suma += $celda['o3'] * $celda['n']; $n += $celda['n'];
        }
        igual(90, $n, 'todas las lecturas de Lucía (3 magnitudes x 30)');
        cierto(abs($suma / $n - array_sum(array_column($paseo, 'o3')) / 30) < 0.001, 'media de los puntos = media del paseo');
    });
    prueba('gráfica de la zona: el último tramo y el resumen cuadran con las lecturas', function () use ($esperado) {
        foreach ($esperado as $m => $v) {
            [$c, $j] = pedir('GET', "/zonas/clot/serie?magnitud=$m&periodo=24h");
            igual(200, $c);
            igual($v, $j['resumen']['media'], "media de 24 h de $m");
            $llenos = array_values(array_filter($j['valores'], fn($x) => $x !== null));
            cierto(count($llenos) >= 1 && count($llenos) <= 2, "el paseo cae en 1 o 2 tramos de 30 min ($m)");
            // lo que dice el historial se ve tal cual en la gráfica
            igual(min($llenos), $j['resumen']['minimo'], "mínimo = punto más bajo de la gráfica ($m)");
            igual(max($llenos), $j['resumen']['maximo'], "máximo = punto más alto de la gráfica ($m)");
            foreach ($j['eventos']['picos'] as $p) { cierto(in_array($p['valor'], $llenos, true), "pico {$p['valor']} dibujado en la gráfica ($m)"); }
            foreach ($j['eventos']['alertas'] as $a) { cierto(in_array($a['max'], $llenos, true), "máximo del rato en Medio/Alto dibujado ($m)"); }
        }
    });
    prueba('historial de Lucía: su recorrido sale de sus lecturas (no de las del autobús)', function () use (&$TOK, $paseo) {
        [$c, $j] = pedir('GET', '/yo', null, $TOK['lucia']);
        $r = $j['cuenta']['hoy']['recorrido'];
        igual(30, $r['lecturas'], 'lecturas = anuncios del sensor de Lucía');
        igual((int) round(($paseo[29]['t'] - $paseo[0]['t']) / 60000), $r['duracion_min'], 'duración');
        $d = 0; for ($i = 1; $i < 30; $i++) { $d += Puntos::metros($paseo[$i - 1]['lat'], $paseo[$i - 1]['lng'], $paseo[$i]['lat'], $paseo[$i]['lng']); }
        cierto(abs($r['distancia_m'] - $d) <= 2, "distancia ({$r['distancia_m']} m)");
        igual(['Parc del Clot de la Mota'], $r['parques'], 'parques');
        cierto($j['cuenta']['hoy']['minutos'] > 0 && $j['cuenta']['hoy']['minutos_parque'] === $j['cuenta']['hoy']['minutos'], 'minutos en parque');
    });
} finally {
    proc_terminate($proceso);
    proc_close($proceso);
    @unlink($fichero);
}
resumen();
