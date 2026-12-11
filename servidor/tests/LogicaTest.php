<?php
// ==============================================================
// Fichero:     LogicaTest.php
// Descripción: Tests de la lógica del negocio con una BD SQLite en memoria.
//              Ejecutar:  php servidor/tests/LogicaTest.php
// Autor:       Aaron Blasco Blay
// Fecha:       06/11/2026
// Copyright:   (c) 2026 Aaron Blasco Blay - GTI, UPV
// ==============================================================
// # tipos: Base.php (Valor, Registro, Ausente, Error y capacidades lógicas).

require_once __DIR__ . '/../logica/Logica.php';
require_once __DIR__ . '/bd_prueba.php';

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
// # effects: ejecuta el caso de prueba recibido.
// clase: Text, f: Operacion --> lanza() --> Error
// --------------------------------------------------------------
function lanza(string $clase, callable $f): Throwable {
    try {
        $f();
    } catch (Throwable $e) {
        if ($e instanceof $clase) {
            return $e;
        }
        throw new Exception("esperaba $clase y salió " . get_class($e) . ': ' . $e->getMessage());
    }
    throw new Exception("esperaba $clase y no lanzó nada");
}

// Reloj de prueba: 06/11/2026 10:00:00 UTC, se puede mover
$AHORA = strtotime('2026-11-06 10:00:00 UTC') * 1000;
// --------------------------------------------------------------
// # effects: prepara o modifica los datos de prueba.
// nueva() --> Logica | Error
// --------------------------------------------------------------
function nueva(): Logica {
    global $AHORA;
    return new Logica(crearBDPrueba(), '', function () { global $AHORA; return $AHORA; });
}
// Centro del Parque Central y un punto del barrio Centro fuera de los parques
$Z = json_decode(file_get_contents(__DIR__ . '/zonas_prueba.json'), true);
$CENTRAL = $Z['central'];
$CENTRO_BARRIO = $Z['centro_barrio'];
// --------------------------------------------------------------
// # effects: lee el reloj y la ubicación de prueba.
// extra: Registro --> med() --> Registro
// --------------------------------------------------------------
function med(array $extra = []): array {
    global $AHORA, $CENTRAL;
    return array_merge(['nodo' => 'RSP-4F7K', 'magnitud' => 'o3', 'valor' => 0.042, 'contador' => 7,
        'medida_en' => $AHORA - 60000, 'lat' => $CENTRAL[0], 'lng' => $CENTRAL[1], 'precision' => 8, 'rssi' => -60], $extra);
}

echo "LogicaTest\n";

prueba('guarda una medición y le asigna el parque donde se tomó', function () {
    $r = nueva()->guardarMedicion(med());
    igual('central', $r['zona'], 'zona');
    igual(true, $r['valida'], 'valida');
    igual(0.042, $r['valor'], 'valor');
});

prueba('un punto de un barrio fuera de los parques cuenta para el barrio', function () {
    global $CENTRO_BARRIO;
    $r = nueva()->guardarMedicion(med(['lat' => $CENTRO_BARRIO[0], 'lng' => $CENTRO_BARRIO[1]]));
    igual('centro', $r['zona'], 'zona');
});

prueba('sin ubicación o fuera de las zonas no se guarda', function () {
    $l = nueva();
    lanza('DatosNoValidosException', fn() => $l->guardarMedicion(med(['lat' => null, 'lng' => null])));
    $e = lanza('DatosNoValidosException', fn() => $l->guardarMedicion(med(['lat' => 40.4168, 'lng' => -3.7038])));
    igual(true, strpos($e->getMessage(), 'fuera de los parques y barrios') !== false, 'Madrid');
});

prueba('el tipo del beacon (12) se traduce a temperatura', function () {
    $d = med(['valor' => 21.4]);
    unset($d['magnitud']);
    $d['tipo'] = 12;
    igual('temp', nueva()->guardarMedicion($d)['magnitud'], 'magnitud');
});

prueba('repetida: mismo sensor, tipo y valor con menos de 10 s (dos móviles oyen el mismo anuncio)', function () {
    global $AHORA;
    $l = nueva();
    igual(true, $l->guardarMedicion(med()) !== null, 'primera');
    igual(null, $l->guardarMedicion(med(['medida_en' => $AHORA - 60000 + 4000])), 'otro móvil, 4 s después');
    igual(true, $l->guardarMedicion(med(['medida_en' => $AHORA - 60000 + 3000, 'valor' => 0.043])) !== null, 'otro valor');
    igual(true, $l->guardarMedicion(med(['medida_en' => $AHORA - 60000 + 30000])) !== null, '30 s después: otra lectura');
    igual(true, $l->guardarMedicion(med(['magnitud' => 'temp', 'valor' => 20.0])) !== null, 'otro tipo');
});

prueba('un valor fuera del rango del sensor no se guarda', function () {
    $l = nueva();
    $e = lanza('DatosNoValidosException', fn() => $l->guardarMedicion(med(['valor' => 9.0])));
    igual(true, strpos($e->getMessage(), 'fuera del rango') !== false, 'motivo');
    $central = array_values(array_filter($l->zonas(), fn($z) => $z['id'] === 'central'))[0];
    igual(null, $central['o3'], 'media');
});

prueba('rechaza datos mal formados', function () {
    $l = nueva();
    lanza('DatosNoValidosException', fn() => $l->guardarMedicion(med(['nodo' => 'XX-1'])));
    lanza('DatosNoValidosException', fn() => $l->guardarMedicion(med(['magnitud' => 'co2'])));
    lanza('DatosNoValidosException', fn() => $l->guardarMedicion(med(['valor' => 'abc'])));
    lanza('DatosNoValidosException', fn() => $l->guardarMedicion(med(['lng' => null])));
    lanza('DatosNoValidosException', fn() => $l->guardarMedicion(med(['lat' => 120])));
});

prueba('rechaza mediciones del futuro y de hace más de 7 días', function () {
    global $AHORA;
    $l = nueva();
    lanza('DatosNoValidosException', fn() => $l->guardarMedicion(med(['medida_en' => $AHORA + 3600000])));
    lanza('DatosNoValidosException', fn() => $l->guardarMedicion(med(['medida_en' => $AHORA - 8 * 86400000])));
});

prueba('un sensor que no existe da NoEncontrado', function () {
    lanza('NoEncontradoException', fn() => nueva()->guardarMedicion(med(['nodo' => 'RSP-ZZZZ'])));
});

prueba('zonas(): media de la última hora, minutos desde el último dato y zonas sin datos', function () {
    global $AHORA;
    $l = nueva();
    $l->guardarMedicion(med(['valor' => 0.040, 'contador' => 1, 'medida_en' => $AHORA - 20 * 60000]));
    $l->guardarMedicion(med(['valor' => 0.060, 'contador' => 2, 'medida_en' => $AHORA - 5 * 60000]));
    $l->guardarMedicion(med(['magnitud' => 'temp', 'valor' => 21.0, 'contador' => 2, 'medida_en' => $AHORA - 5 * 60000]));
    // de hace 3 h: fuera de la ventana de la última hora
    $l->guardarMedicion(med(['valor' => 0.300, 'contador' => 3, 'medida_en' => $AHORA - 180 * 60000]));
    $zonas = [];
    foreach ($l->zonas() as $z) {
        $zonas[$z['id']] = $z;
    }
    igual(0.05, $zonas['central']['o3'], 'media o3');
    igual(21.0, $zonas['central']['temp'], 'media temp');
    igual(null, $zonas['central']['ruido'], 'ruido sin datos');
    igual(5, $zonas['central']['hace_min'], 'hace_min');
    igual(2, $zonas['central']['n'], 'n');
    igual(null, $zonas['ribera']['hace_min'], 'ribera sin datos');
    igual(true, count($zonas['central']['poligono']) >= 3, 'poligono');
    igual('gandia', $zonas['central']['ayuntamiento'], 'zona.ayuntamiento_id');
});

prueba('mapa: fecha y origen por magnitud y mínimos solo de la última hora móvil', function () {
    global $AHORA;
    $l = nueva();
    $l->guardarMedicion(med(['valor' => 0.090, 'medida_en' => $AHORA - 65 * 60000]));
    $l->guardarMedicion(med(['valor' => 0.030, 'medida_en' => $AHORA - 10 * 60000]));
    $l->guardarMedicion(med(['magnitud' => 'temp', 'valor' => 21, 'medida_en' => $AHORA - 90 * 60000]));
    $zona = array_column($l->zonas(), null, 'id')['central'];
    igual(['valor' => 0.03, 'estado' => 'reciente', 'momento' => Logica::fechaISO($AHORA - 10 * 60000), 'origen' => 'real'],
        $zona['detalle']['o3']);
    igual('antiguo', $zona['detalle']['temp']['estado']);
    igual(0.03, $zona['mejor']['o3']);
    igual(null, $zona['mejor']['temp']);
});

prueba('mapa: conserva todas las partes de las zonas costeras y acepta una lectura en una segunda parte', function () {
    $l = nueva();
    $zona = array_column($l->zonas(), null, 'id')['clot'];
    igual('MultiPolygon', $zona['geometria']['type']);
    igual(2, count($zona['poligonos']));
    $anillo = array_slice($zona['poligonos'][1][0], 0, -1);
    $lat = array_sum(array_column($anillo, 0)) / count($anillo);
    $lng = array_sum(array_column($anillo, 1)) / count($anillo);
    igual('clot', $l->guardarMedicion(med(['lat' => $lat, 'lng' => $lng]))['zona']);
});

prueba('mapa: estima con dos vecinas observadas sin contaminar los mínimos ni encadenar valores', function () {
    global $AHORA;
    $bd = crearBDPrueba();
    $l = new Logica($bd, '', fn() => $AHORA);
    $insertar = $bd->prepare("INSERT INTO medicion (id_nodo,tipo,valor,fecha_medicion,lat,lng,zona_id,origen)
        VALUES ('RSP-4F7K','o3',?,?,39,-0.16,?,'real')");
    $insertar->execute([0.025, Logica::fechaBD($AHORA - 15 * 60000), 'oller']);
    $unDato = array_column($l->zonas(), null, 'id')['ermita'];
    igual('sin_datos', $unDato['detalle']['o3']['estado']);
    $insertar->execute([0.039, Logica::fechaBD($AHORA - 10 * 60000), 'venecia']);
    $estimada = array_column($l->zonas(), null, 'id')['ermita'];
    igual('estimado', $estimada['detalle']['o3']['estado']);
    igual('estimado', $estimada['detalle']['o3']['origen']);
    igual(null, $estimada['detalle']['o3']['momento']);
    igual(null, $estimada['mejor']['o3']);
    if ($estimada['detalle']['o3']['valor'] <= 0.025 || $estimada['detalle']['o3']['valor'] >= 0.039) {
        throw new Exception('La estimación debe quedar entre los valores que le sirven de apoyo');
    }
});

prueba('una zona cuyo último dato tiene más de 24 h queda sin datos', function () {
    global $AHORA;
    $l = nueva();
    $l->guardarMedicion(med(['medida_en' => $AHORA - 30 * 3600000]));
    $central = array_values(array_filter($l->zonas(), fn($z) => $z['id'] === 'central'))[0];
    igual(null, $central['hace_min'], 'hace_min');
});

prueba('serie de 24 h: 48 tramos de 30 min, con huecos donde no hubo datos', function () {
    global $AHORA;
    $l = nueva();
    $l->guardarMedicion(med(['valor' => 0.050, 'contador' => 1, 'medida_en' => $AHORA - 10 * 60000]));
    $l->guardarMedicion(med(['valor' => 0.070, 'contador' => 2, 'medida_en' => $AHORA - 20 * 60000]));
    $l->guardarMedicion(med(['valor' => 0.020, 'contador' => 3, 'medida_en' => $AHORA - 23 * 3600000]));
    $s = $l->serie('central', 'o3', '24h');
    igual(48, count($s['valores']), 'tramos');
    igual(0.06, $s['valores'][47], 'último tramo');
    igual(0.02, $s['valores'][1], 'tramo de hace 23 h (entre 23,5 y 23 h)');
    igual(null, $s['valores'][20], 'hueco');
    igual(30, $s['paso_min'], 'paso');
});

prueba('gases: el nodo no puede enviarlos; la serie y el mapa los aceptan si son simulados', function () {
    global $AHORA;
    $l = nueva();
    $e = lanza(DatosNoValidosException::class, function () use ($l) { $l->guardarMedicion(med(['magnitud' => 'no2', 'valor' => 20])); });
    igual(true, strpos($e->getMessage(), 'o3, temp o ruido') !== false, 'un nodo real no envía gases');
    $s = $l->serie('central', 'no2', '24h');
    igual(48, count($s['valores']), 'serie de NO₂ (vacía) válida');
    lanza(DatosNoValidosException::class, function () use ($l) { $l->serie('central', 'pm10', '24h'); });
    igual('alto', Logica::nivelDe('no2', 210.0));
    igual('medio', Logica::nivelDe('co', 4.5));
    igual('bajo', Logica::nivelDe('so2', 5.0));
    $z = array_column($l->zonas(), null, 'id')['central'];
    igual(['o3', 'temp', 'ruido', 'no2', 'so2', 'co'], array_keys($z['detalle']), 'la zona trae las seis magnitudes');
});

prueba('serie de 7 y 30 días y por rango de fechas', function () {
    $l = nueva();
    igual(56, count($l->serie('central', 'temp', '7d')['valores']), '7d');
    igual(60, count($l->serie('central', 'temp', '30d')['valores']), '30d');
    igual(60, count($l->serie('central', 'temp', 'rango', '2026-11-01', '2026-11-05')['valores']), 'rango');
    lanza('DatosNoValidosException', fn() => $l->serie('central', 'temp', 'rango', '2026-11-05', '2026-11-01'));
    lanza('DatosNoValidosException', fn() => $l->serie('central', 'temp', '1h'));
    lanza('NoEncontradoException', fn() => $l->serie('nada', 'temp', '24h'));
});

prueba('serie: valida fechas y conserva referencia y origen; mínimo, máximo y picos son los puntos de la gráfica', function () {
    global $AHORA;
    $l = nueva();
    $l->guardarMedicion(med(['valor' => 0.030, 'medida_en' => $AHORA - 5 * 60000]));
    $l->guardarMedicion(med(['valor' => 0.110, 'medida_en' => $AHORA - 8 * 60000]));
    $ref = Logica::fechaISO($AHORA);
    $izquierda = $l->serie('central', 'o3', '24h', null, null, $ref);
    $derecha = $l->serie('ribera', 'o3', '24h', null, null, $ref);
    igual($izquierda['desde'], $derecha['desde']);
    igual($izquierda['hasta'], $derecha['hasta']);
    igual('real', $izquierda['origen'][47]);
    // 0.030 y 0.110 caen en el mismo tramo de 30 min: la gráfica enseña 0.07 y el historial también
    igual(['minimo' => 0.07, 'media' => 0.07, 'maximo' => 0.07, 'horas_sin_datos' => 23.5], $izquierda['resumen']);
    igual($izquierda['valores'][47], $izquierda['eventos']['picos'][0]['valor'], 'el pico es un punto de la gráfica');
    igual('medio', $izquierda['eventos']['picos'][0]['nivel']);
    igual(30 * 60000, strtotime($izquierda['eventos']['picos'][0]['hasta']) * 1000 - strtotime($izquierda['eventos']['picos'][0]['momento']) * 1000, 'el pico abarca su tramo');
    lanza('DatosNoValidosException', fn() => $l->serie('central', 'temp', 'rango', '2026-02-30', '2026-03-01'));
    lanza('DatosNoValidosException', fn() => $l->serie('central', 'temp', 'rango', '2026-12-01', '2026-12-01'));
    lanza('DatosNoValidosException', fn() => $l->serie('central', 'temp', '24h', null, null, '2026-11-31T10:00:00.000Z'));
});

prueba('nodos(): último valor de cada magnitud y minutos desde el último dato', function () {
    global $AHORA;
    $l = nueva();
    $l->guardarMedicion(med(['valor' => 0.031, 'contador' => 1, 'medida_en' => $AHORA - 9 * 60000]));
    $l->guardarMedicion(med(['magnitud' => 'ruido', 'valor' => 58.4, 'contador' => 1, 'medida_en' => $AHORA - 9 * 60000]));
    $n = $l->nodos('RSP-4F7K')[0];
    igual(0.031, $n['ultima']['o3'], 'o3');
    igual(58.4, $n['ultima']['ruido'], 'ruido');
    igual(null, $n['ultima']['temp'], 'temp');
    igual(9, $n['ultima_min'], 'ultima_min');
    igual(['o3', 'temp', 'ruido'], $n['magnitudes'], 'magnitudes');
    lanza('NoEncontradoException', fn() => $l->nodos('RSP-0000'));
});

prueba('lote: cuenta guardadas, repetidas y errores sin pararse', function () {
    $r = nueva()->guardarMediciones([med(), med(), med(['nodo' => 'mal']), 'no es objeto', med(['valor' => 0.05])]);
    igual(2, $r['guardadas'], 'guardadas');
    igual(1, $r['repetidas'], 'repetidas');
    igual(2, count($r['errores']), 'errores');
    igual(2, $r['errores'][0]['i'], 'índice');
});

prueba('mapa de puntos: un punto por minuto y solo de recorridos terminados', function () {
    global $AHORA, $CENTRAL;
    $bd = crearBDPrueba();
    $cols = array_column($bd->query('PRAGMA table_info(nodo)')->fetchAll(PDO::FETCH_ASSOC), 'name');
    $bd->exec('INSERT INTO nodo (' . implode(',', $cols) . ') SELECT ' . implode(',', array_map(fn($c) => $c === 'codigo' ? "'RSP-9C2D'" : $c, $cols)) . " FROM nodo WHERE codigo = 'RSP-4F7K'");
    $l = new Logica($bd, '', function () { global $AHORA; return $AHORA; });
    $min = intdiv($AHORA - 7200000, 60000) * 60000;   // recorrido de hace 2 h: dos minutos
    $l->guardarMedicion(med(['medida_en' => $min + 5000, 'valor' => 0.040]));
    $l->guardarMedicion(med(['medida_en' => $min + 35000, 'valor' => 0.050, 'lat' => $CENTRAL[0] + 0.0001]));
    $l->guardarMedicion(med(['medida_en' => $min + 65000, 'valor' => 0.030, 'lat' => $CENTRAL[0] + 0.0002]));
    $l->guardarMedicion(med(['medida_en' => $AHORA - 300000, 'valor' => 0.070]));                  // andando ahora: no sale
    $l->guardarMedicion(med(['nodo' => 'RSP-9C2D', 'medida_en' => $AHORA - 200000, 'valor' => 0.060]));
    $r = $l->mapaCalor(24);
    igual([20, 'minutos'], [$r['celda_m'], $r['tipo']]);
    $o3 = array_map(fn($c) => $c['o3'], $r['celdas']);
    sort($o3);
    igual([0.03, 0.045], $o3, 'medias por minuto del recorrido terminado');
    igual(round($CENTRAL[0] + 0.00005, 6), $r['celdas'][1]['lat'], 'posición media del minuto');
    igual(false, isset($r['celdas'][0]['nodo']) || isset($r['celdas'][0]['portador']), 'sin datos personales');
    // RSP-9C2D pulsa «Terminar» (se marca a mano: aquí no hay préstamo)
    $bd->exec("UPDATE nodo SET fin_recorrido = '" . Logica::fechaBD($AHORA) . "' WHERE codigo = 'RSP-9C2D'");
    igual(3, count($l->mapaCalor(24)['celdas']), 'al terminar, su minuto se publica');
    igual(0, count(nueva()->mapaCalor(24)['celdas']), 'sin mediciones no hay puntos');
});

prueba('terminar recorrido: solo quien lleva el sensor; la calle cercana se guarda sin zona', function () {
    global $AHORA, $CENTRAL;
    $bd = crearBDPrueba();
    $l = new Logica($bd, '', function () { global $AHORA; return $AHORA; });
    $vecino = ['rol' => 'vecino', 'id' => 'U-48213'];
    lanza(NoAutorizadoException::class, fn() => $l->terminarRecorrido(null, 'RSP-4F7K'));
    lanza(DatosNoValidosException::class, fn() => $l->terminarRecorrido($vecino, 'RSP-4F7K'));
    $bd->exec("INSERT INTO prestamo (nodo, usuario_id, punto_reparto_id, inicio, fecha_limite, estado_devolucion)
        VALUES ('RSP-4F7K', 'U-48213', 1, '2026-10-01 08:00:00.000', '2026-12-01 08:00:00.000', 'No devuelto')");
    $l->guardarMedicion(med(['medida_en' => $AHORA - 120000]), $vecino);
    igual([], $l->mapaCalor(24)['celdas'], 'andando: no sale');
    igual(['ok' => true], $l->terminarRecorrido($vecino, 'rsp-4f7k'));
    igual(1, count($l->mapaCalor(24)['celdas']), 'terminado: sale');
    // 1,5 km al oeste del parque: fuera de las zonas pero cerca
    $calle = $l->guardarMedicion(med(['medida_en' => $AHORA - 60000, 'lng' => $CENTRAL[1] - 0.04, 'valor' => 0.033]));
    $zona = $bd->query("SELECT zona_id FROM medicion WHERE valor = 0.033")->fetchColumn();
    igual(null, $zona === false ? 'sin fila' : $zona, 'se guarda sin zona');
    igual(true, $calle !== null, 'aceptada');
});

prueba('mapa de puntos: los simulados se publican siempre, uno por zona y minuto', function () {
    global $AHORA, $CENTRAL;
    $bd = crearBDPrueba();
    $l = new Logica($bd, '', function () { global $AHORA; return $AHORA; });
    $f = Logica::fechaBD($AHORA - 60000);
    $bd->exec("INSERT INTO medicion (id_nodo, tipo, valor, fecha_medicion, lat, lng, zona_id, origen) VALUES
        ('RSP-4F7K', 'temp', 20.0, '$f', 39.0, -0.16, 'central', 'simulado'),
        ('RSP-4F7K', 'temp', 30.0, '$f', 39.01, -0.17, 'clot', 'simulado')");
    $l->guardarMedicion(med(['magnitud' => 'temp', 'valor' => 25.0, 'medida_en' => $AHORA - 30000]));
    $r = $l->mapaCalor(24);
    $t = array_map(fn($c) => $c['temp'], $r['celdas']);
    sort($t);
    igual([20.0, 30.0], $t, 'dos zonas, dos puntos; la real en curso no sale');
    igual(true, $r['simulado']);
});

prueba('la temperatura de campo nueva y guardada se publica como temperatura ordinaria', function () {
    global $AHORA;
    $bd = crearBDPrueba();
    // Reproduce una instalación anterior, que ya guardó lecturas de campo con la marca.
    $bd->exec('ALTER TABLE medicion ADD COLUMN temperatura_directa INTEGER NOT NULL DEFAULT 0');
    $l = new Logica($bd, '', fn() => $AHORA);
    $vecino = ['rol' => 'vecino', 'id' => 'U-48213'];
    $bd->exec("INSERT INTO prestamo (nodo, usuario_id, punto_reparto_id, inicio, fecha_limite, estado_devolucion)
        VALUES ('RSP-4F7K', 'U-48213', 1, '2026-10-01 08:00:00.000', '2026-12-01 08:00:00.000', 'No devuelto')");
    $antigua = $l->guardarMedicion(med(['magnitud' => 'temp', 'valor' => 21.2]), $vecino);
    $bd->prepare('UPDATE medicion SET temperatura_directa = 1 WHERE id = ?')->execute([$antigua['id']]);
    $loteAntiguo = med(['magnitud' => 'temp_directa', 'valor' => 23.2, 'medida_en' => $AHORA - 59000]);
    $nueva = $l->guardarMedicion($loteAntiguo, $vecino);
    igual('temp', $nueva['magnitud']);
    igual(true, $nueva['valida']);
    igual(false, isset($nueva['temperatura_directa']));
    igual(null, $l->guardarMedicion(array_replace($loteAntiguo, ['magnitud' => 'temp']), $vecino), 'el reenvío es idempotente');
    igual(1, (int) $bd->query('SELECT COUNT(*) FROM medicion WHERE temperatura_directa = 1')->fetchColumn());

    $bd->exec("INSERT INTO medicion (id_nodo, tipo, valor, fecha_medicion, lat, lng, zona_id, origen)
        SELECT id_nodo, 'temp', 28.5, fecha_medicion, lat, lng, zona_id, 'simulado' FROM medicion WHERE temperatura_directa = 1");
    $zona = array_column($l->zonas(), null, 'id')['central']['detalle']['temp'];
    igual(22.2, $zona['valor']);
    igual('real', $zona['origen']);
    igual(false, isset($zona['temperatura_directa']));
    $serie = $l->serie('central', 'temp', '24h');
    igual(22.2, $serie['resumen']['media']);
    igual(false, isset($serie['temperatura_directa']));
    igual([28.5], array_column($l->mapaCalor(24)['celdas'], 'temp'), 'en curso solo sale la simulación');
    $l->terminarRecorrido($vecino, 'RSP-4F7K');
    $puntos = array_column($l->mapaCalor(24)['celdas'], 'temp');
    sort($puntos);
    igual([22.2, 28.5], $puntos, 'al terminar se publican las dos lecturas reales como media del minuto');
});

echo "\n" . ($total - $fallos) . " de $total tests correctos\n";
exit($fallos ? 1 : 0);
