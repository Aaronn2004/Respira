<?php
// S04-T06 · Solo SQLite en memoria. No se carga la configuración del servidor.
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }
require_once __DIR__ . '/../logica/Simulador.php';
require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/mini_test.php';

const VARIADA = ['simulacion' => true, 'simulacion_variada' => true];
const DESTACADAS = [
    'clot' => 'temp', 'baladre' => 'o3', 'castell' => 'ruido',
    'oller' => 'no2', 'platja-nord' => 'so2', 'venecia' => 'co',
];
$ahora = strtotime('2026-12-28 12:05:00 Europe/Madrid') * 1000;
$reloj = static fn() => $ahora;

prueba('el interruptor general prevalece incluso al forzar una pasada', function () use ($reloj) {
    $bd = crearBDPrueba();
    foreach ([false, 'false', 0, null] as $desactivado) {
        $opciones = ['simulacion' => $desactivado] + VARIADA;
        igual(0, (new Simulador($bd, '', $reloj, null, $opciones))->alDia(true));
    }
    igual(0, (int) $bd->query('SELECT COUNT(*) FROM medicion')->fetchColumn());
});

prueba('solo dos booleanos true activan los escenarios, la marca ordinaria no los bloquea', function () use ($reloj, $ahora) {
    $bd = crearBDPrueba();
    $marca = tempnam(sys_get_temp_dir(), 'respira_t06_');
    $contenido = "$ahora|1|" . Simulador::VERSION_MAPA;
    try {
        file_put_contents($marca, $contenido);
        foreach ([[], ['simulacion_variada' => true], ['simulacion' => true],
                  ['simulacion_variada' => false] + VARIADA, ['simulacion_variada' => 'false'] + VARIADA,
                  ['simulacion_variada' => 'true'] + VARIADA] as $opciones) {
            igual(0, (new Simulador($bd, '', $reloj, $marca, $opciones))->alDia());
        }
        cierto((new Simulador($bd, '', $reloj, $marca, VARIADA))->alDia() > 0);
        igual($contenido, file_get_contents($marca));
        cierto(is_file($marca . '.variada'));
    } finally {
        unlink($marca);
        if (is_file($marca . '.variada')) unlink($marca . '.variada');
    }
});

// Dos bases nuevas, con idéntico reloj y sin rutas ni cuentas de demostración.
$normal = crearBDPrueba();
$bd = crearBDPrueba();
$nNormal = (new Simulador($normal, '', $reloj))->alDia();
$nVariada = (new Simulador($bd, '', $reloj, null, VARIADA))->alDia();
$logica = new Logica($bd, '', $reloj);

prueba('la configuración por defecto conserva la fórmula y las coordenadas originales', function () use ($normal) {
    $filas = $normal->query("SELECT m.*, z.tipo AS clase FROM medicion m JOIN zona z ON z.id = m.zona_id
        WHERE zona_id = 'clot' ORDER BY fecha_medicion DESC LIMIT 6")->fetchAll(PDO::FETCH_ASSOC);
    igual(6, count($filas));
    foreach ($filas as $fila) {
        $ms = Base::msDeFechaBD($fila['fecha_medicion']);
        $k = intdiv($ms, Simulador::PASO_MS);
        igual(round(39.002841 + (Simulador::azar("la|$k|clot") - 0.5) * 0.0006, 6), (float) $fila['lat']);
        igual(round(-0.166719 + (Simulador::azar("ln|$k|clot") - 0.5) * 0.0006, 6), (float) $fila['lng']);
        igual(Simulador::medida(['id' => 'clot', 'tipo' => $fila['clase']], $fila['tipo'], $ms), (float) $fila['valor']);
    }
});

prueba('activar el modo variado conserva las filas anteriores del modo normal', function () use ($ahora) {
    $bd = crearBDPrueba();
    $reloj = static function () use (&$ahora): int { return $ahora; };
    (new Simulador($bd, '', $reloj))->alDia();
    $ultimo = (int) $bd->query('SELECT MAX(id) FROM medicion')->fetchColumn();
    $sql = "SELECT * FROM medicion WHERE id <= $ultimo ORDER BY id";
    $historial = $bd->query($sql)->fetchAll(PDO::FETCH_ASSOC);
    $ahora += Simulador::PASO_MS;
    cierto((new Simulador($bd, '', $reloj, null, VARIADA))->alDia() > 0);
    igual($historial, $bd->query($sql)->fetchAll(PDO::FETCH_ASSOC));
});

prueba('mismos instantes, huecos, tipos y nodos, sin aumentar la frecuencia', function () use ($bd, $normal, $nNormal, $nVariada) {
    igual($nNormal, $nVariada);
    $sql = 'SELECT zona_id, tipo, fecha_medicion, id_nodo FROM medicion ORDER BY id';
    $original = $normal->query($sql);
    foreach ($bd->query($sql, PDO::FETCH_NUM) as $fila) {
        igual($original->fetch(PDO::FETCH_NUM), $fila);
        igual(0, Base::msDeFechaBD($fila[2]) % Simulador::PASO_MS);
    }
    igual(false, $original->fetch());
});

prueba('seis magnitudes por instante y zona, sin repetirlas ni separar coordenadas', function () use ($bd) {
    $fallos = $bd->query('SELECT COUNT(*) FROM (SELECT zona_id, fecha_medicion FROM medicion
        GROUP BY zona_id, fecha_medicion HAVING COUNT(*) <> 6 OR COUNT(DISTINCT tipo) <> 6
        OR MIN(lat) <> MAX(lat) OR MIN(lng) <> MAX(lng))')->fetchColumn();
    igual(0, (int) $fallos);
});

prueba('toda medición pública es simulada y carece de portador', function () use ($bd) {
    igual(0, (int) $bd->query("SELECT COUNT(*) FROM medicion WHERE origen <> 'simulado' OR portador_id IS NOT NULL")->fetchColumn());
});

prueba('sin datos propios en oeste y marenys y con tres horas de retraso en estacion y ermita', function () use ($bd, $ahora) {
    $ultimas = $bd->query('SELECT zona_id, MAX(fecha_medicion) FROM medicion GROUP BY zona_id')->fetchAll(PDO::FETCH_KEY_PAIR);
    igual(16, count($ultimas));
    foreach (['oeste', 'marenys'] as $id) cierto(!isset($ultimas[$id]));
    foreach (['estacion', 'ermita'] as $id) {
        $min = ($ahora - Base::msDeFechaBD($ultimas[$id])) / 60000;
        cierto($min >= 180 && $min < 190);
    }
});

prueba('cada coordenada almacenada pertenece a su propia geometría', function () use ($bd, $logica) {
    $zonas = array_column($logica->zonas(), 'poligonos', 'id');
    foreach ($bd->query('SELECT DISTINCT zona_id, lat, lng FROM medicion') as $fila) {
        $dentro = false;
        foreach ($zonas[$fila['zona_id']] as $parte) {
            $anillo = array_shift($parte);
            if (!Logica::dentro($fila['lat'], $fila['lng'], $anillo)) continue;
            foreach ($parte as $hueco) {
                if (Logica::dentro($fila['lat'], $fila['lng'], $hueco)) continue 2;
            }
            $dentro = true;
        }
        cierto($dentro, $fila['zona_id']);
    }
});

prueba('un barrio solapado con un parque conserva sus propias posiciones', function () use ($logica, $bd, $ahora) {
    $barrio = $bd->query("SELECT * FROM zona WHERE id = 'centro'")->fetch(PDO::FETCH_ASSOC);
    // Situar la etiqueta de esta copia en la parte común del barrio y el Parque Central.
    $barrio['etiqueta_lat'] = 38.965884;
    $barrio['etiqueta_lng'] = -0.182756;
    $escenario = new EscenariosSimulados($barrio);
    [$lat, $lng] = $escenario->muestra($ahora);
    cierto(Logica::dentro($lat, $lng, json_decode($barrio['area'], true)));
    igual('central', $logica->zonaDe($lat, $lng), 'la prioridad del parque no invalida el punto');
});

prueba('MultiPolygon con hueco en la etiqueta y segunda parte válida', function () use ($ahora) {
    $exterior = [[-0.001,-0.001],[0.001,-0.001],[0.001,0.001],[-0.001,0.001],[-0.001,-0.001]];
    $hueco = array_map(fn($p) => [$p[0] / 2, $p[1] / 2], $exterior);
    $isla = array_map(fn($p) => [$p[0] / 6, $p[1] / 6], $exterior);
    $zona = ['id' => 'prueba', 'etiqueta_lat' => 0, 'etiqueta_lng' => 0];
    $area = ['type' => 'MultiPolygon', 'coordinates' => [[$exterior, $hueco]]];
    cierto(!(new EscenariosSimulados($zona + ['area' => json_encode($area)]))->tienePosiciones());
    $area['coordinates'][] = [$isla];
    $escenario = new EscenariosSimulados($zona + ['area' => json_encode($area)]);
    cierto($escenario->tienePosiciones());
    for ($i = 0; $i < 50; $i++) {
        [$lat, $lng] = $escenario->muestra($ahora + $i * Simulador::PASO_MS);
        cierto(Logica::dentro($lat, $lng, $isla));
    }
});

prueba('sin una posición fiable no se inventan mediciones', function () use ($reloj) {
    $otra = crearBDPrueba();
    $otra->exec("INSERT INTO zona (id,nombre,tipo,area,etiqueta_lat,etiqueta_lng,ayuntamiento_id)
        VALUES ('lejos','Lejos','parque','[[1,1],[1,2],[2,2],[1,1]]',39,0,'gandia')");
    (new Simulador($otra, '', $reloj, null, VARIADA))->alDia();
    igual(0, (int) $otra->query("SELECT COUNT(*) FROM medicion WHERE zona_id = 'lejos'")->fetchColumn());
});

prueba('valores finitos, con la precisión publicada y dentro de los rangos de la demostración', function () use ($bd) {
    $rangos = Logica::RANGO + ['no2' => [0, 300], 'so2' => [0, 500], 'co' => [0, 15]];
    foreach ($bd->query('SELECT tipo, valor FROM medicion') as $fila) {
        $m = $fila['tipo'];
        $v = (float) $fila['valor'];
        [$min, $max] = $rangos[$m];
        cierto(is_finite($v) && $v >= $min && $v <= $max, $m);
        igual(round($v, Logica::DECIMALES[$m]), $v);
    }
});

foreach (DESTACADAS as $id => $m) {
    prueba("$id: $m recorre los tres niveles y conserva un episodio tras promediar", function () use ($id, $m, $bd, $logica, $ahora) {
        $consulta = $bd->prepare('SELECT valor, lat, lng FROM medicion WHERE zona_id = ? AND tipo = ? AND fecha_medicion > ?');
        $consulta->execute([$id, $m, Base::fechaBD($ahora - Base::DIA_MS)]);
        $niveles = [];
        $puntos = [];
        foreach ($consulta as $fila) {
            $nivel = Logica::nivelDe($m, $fila['valor']);
            $niveles[$nivel] = true;
            if ($nivel === 'alto') $puntos[$fila['lat'] . '|' . $fila['lng']] = true;
        }
        igual(3, count($niveles));
        cierto(count($puntos) >= 2, 'el episodio ocupa varias posiciones');
        $serie = $logica->serie($id, $m, '24h');
        $largo = $racha = 0;
        foreach ($serie['valores'] as $v) {
            $racha = $v !== null && Logica::nivelDe($m, $v) === 'alto' ? $racha + 1 : 0;
            $largo = max($largo, $racha);
        }
        cierto($largo >= 3, 'al menos tres medias consecutivas de media hora en Alto');
    });
}

prueba('contraste local entre sol y sombra y entre parques', function () use ($bd, $logica, $ahora) {
    $zonas = array_column($logica->zonas(), 'media_24h', 'id');
    cierto($zonas['clot']['temp'] > $zonas['baladre']['temp'] + 2);
    cierto($zonas['baladre']['o3'] > $zonas['clot']['o3'] + 0.01);
    $q = $bd->prepare("SELECT AVG(valor) FROM medicion WHERE zona_id = 'clot' AND tipo = 'temp'
        AND fecha_medicion > ? GROUP BY lat,lng");
    $q->execute([Base::fechaBD($ahora - Base::DIA_MS)]);
    $medias = $q->fetchAll(PDO::FETCH_COLUMN);
    cierto(min($medias) < 25 && max($medias) >= 32);
});

prueba('la misma ventana produce el mismo mapa en otra BD y no se duplica al rellenar hacia atrás', function () use ($reloj, $logica) {
    $otra = crearBDPrueba();
    $s = new Simulador($otra, '', $reloj, null, VARIADA);
    $s->alDia();
    $otraLogica = new Logica($otra, '', $reloj);
    $mapa = $otraLogica->mapaCalor();
    cierto($mapa === $logica->mapaCalor());
    cierto($s->alDia() > 0, 'se genera historial anterior');
    cierto($mapa === $otraLogica->mapaCalor());
    igual(0, (int) $otra->query('SELECT COUNT(*) FROM (SELECT zona_id,tipo,fecha_medicion FROM medicion
        GROUP BY zona_id,tipo,fecha_medicion HAVING COUNT(*) > 1)')->fetchColumn());
});

prueba('los seis episodios aparecen en ventanas móviles de invierno, verano y cambio de hora', function () use ($bd) {
    foreach ($bd->query('SELECT * FROM zona') as $zona) {
        $m = DESTACADAS[$zona['id']] ?? null;
        if (!$m) continue;
        $escenario = new EscenariosSimulados($zona);
        foreach (['2026-01-17 00:05', '2026-03-29 12:05', '2026-07-14 19:35', '2026-10-25 16:05'] as $fecha) {
            $fin = strtotime("$fecha Europe/Madrid") * 1000;
            $niveles = [];
            for ($ms = (int) (floor($fin / Simulador::PASO_MS) * Simulador::PASO_MS);
                 $ms > $fin - Base::DIA_MS; $ms -= Simulador::PASO_MS) {
                if (Simulador::hueco($zona, $ms)) continue;
                [, , $intensidad] = $escenario->muestra($ms);
                $v = $escenario->valor($m, Simulador::medida($zona, $m, $ms, false), $intensidad);
                $niveles[Logica::nivelDe($m, $v)] = true;
            }
            igual(3, count($niveles), "$m $fecha");
        }
    }
});

prueba('la lectura real prevalece en la zona y el tramo sin que el simulador la cambie', function () use ($bd, $reloj, $logica, $ahora) {
    $f = Base::fechaBD($ahora - 60000);
    $bd->exec("INSERT INTO medicion (id_nodo,tipo,valor,fecha_medicion,lat,lng,zona_id,origen)
        VALUES ('RSP-4F7K','temp',23.4,'$f',39.002841,-0.166719,'clot','real')");
    (new Simulador($bd, '', $reloj, null, VARIADA))->alDia();
    $clot = array_column($logica->zonas(), null, 'id')['clot'];
    igual('real', $clot['detalle']['temp']['origen']);
    igual(23.4, $clot['media_24h']['temp']);
    $serie = $logica->serie('clot', 'temp', '24h');
    igual('real', $serie['origen'][47]);
    igual(23.4, $serie['valores'][47]);
    igual(1, (int) $bd->query("SELECT COUNT(*) FROM medicion WHERE origen='real'")->fetchColumn());
});

resumen();
