<?php
// php servidor/tests/RecorridosS04T06Test.php
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }
require_once __DIR__ . '/fixtures/RecorridosS04T06.php';
require_once __DIR__ . '/mini_test.php';

$fecha = '2025-01-15';
$bd = crearBDPrueba();
$bd->exec("PRAGMA foreign_keys=ON");
$bd->exec("INSERT INTO nodo (codigo,ayuntamiento_id,tipo,magnitudes,estado,asignado_a)
    VALUES ('RSP-SIM0','gandia','trabajador','o3,temp,ruido','activo','Simulación de prueba')");
$id = RecorridosS04T06::USUARIO;
crearUsuario($bd, 'U-60007', 'vecino', 'otro@example.test', bin2hex(random_bytes(20)));
$bd->exec("INSERT INTO medicion (id_nodo,tipo,valor,fecha_medicion,lat,lng,zona_id,origen)
    VALUES ('RSP-SIM0','temp',19,'2025-01-13 09:00:00.000',39.0029,-0.1667,'clot','simulado')");
$antes = $bd->query('SELECT * FROM medicion')->fetchAll();
$rutas = RecorridosS04T06::cargar($bd, $fecha);
$p = new Puntos($bd);
prueba('dos días locales y un solo portador', function () use ($bd, $rutas, $id) {
    igual(['2025-01-13','2025-01-14'], array_column($rutas, 'fecha'));
    igual(30, $bd->query("SELECT COUNT(*) FROM medicion WHERE portador_id='$id'
        AND id_nodo='RSP-QA06' AND origen='simulado' AND zona_id='clot'")->fetchColumn());
});
foreach ($rutas as $letra => $ruta) {
    prueba("$letra · orden, coordenadas, tiempo y distancia independiente", function () use ($ruta, $letra, $bd, $p, $id) {
        $logica = new Logica($bd);
        $anterior = null;
        $metros = 0;
        $posiciones = [];
        foreach ($ruta['muestras'] as $m) {
            $t = strtotime($m['local']);
            igual(gmdate('Y-m-d H:i:s', $t).'.000', $m['utc']);
            igual('clot', $logica->zonaDe($m['lat'], $m['lng']));
            $posiciones[$m['lat'].','.$m['lng']] = true;
            if ($anterior) {
                igual(60, $t - strtotime($anterior['local']));
                // Ley esférica de cosenos, independiente de Haversine en Puntos.
                $a = deg2rad($m['lat']);
                $b = deg2rad($anterior['lat']);
                $d = 6371000 * acos(sin($a)*sin($b) + cos($a)*cos($b)*cos(deg2rad($m['lng']-$anterior['lng'])));
                cierto($d > 30 && $d < 70);
                $metros += $d;
            }
            $anterior = $m;
        }
        igual(5, count($posiciones));
        cierto(abs($metros - ($letra === 'A' ? 161.67 : 192.58)) < .02);
        $dia = $p->calcularDia($id, $ruta['fecha']);
        igual((int) round($metros), $dia['distancia_m']);
        foreach (['duracion_min'=>4, 'lecturas'=>5, 'minutos_parque'=>4, 'descartados'=>0, 'puntos'=>0] as $k=>$v) {
            igual($v, $dia[$k], $k);
        }
    });
    prueba("$letra · valores guardados y niveles del proyecto", function () use ($bd, $ruta, $letra, $id) {
        $conPico = $letra === 'B';
        $s = $ruta['resumen']['ruido'];
        igual($conPico ? 57.0 : 55.2, $s['media']);
        igual(50, $s['min']);
        igual($conPico ? 70 : 61, $s['max']);
        igual('medio', $s['nivel_media']);
        igual($conPico ? 'alto' : 'medio', $s['nivel_max']);
        igual($conPico ? [['posicion'=>3,'tipo'=>'ruido']] : [], $ruta['altos']);
        $st = $bd->prepare('SELECT valor,lat,lng FROM medicion WHERE portador_id=? AND fecha_medicion=? AND tipo=?');
        foreach ($ruta['muestras'] as $i=>$m) {
            foreach (array_keys(Logica::LIMITES) as $tipo) {
                igual($conPico && $i === 2 && $tipo === 'ruido', Logica::nivelDe($tipo, $m[$tipo]) === 'alto');
                if (in_array($tipo, Logica::MAGNITUDES, true)) {
                    $st->execute([$id, $m['utc'], $tipo]);
                    igual([[(float)$m[$tipo],$m['lat'],$m['lng']]], $st->fetchAll(PDO::FETCH_NUM));
                }
            }
        }
    });
}
prueba('el máximo perjudicial coincide con el tercer punto', function () use ($rutas) {
    $m = $rutas['B']['muestras'][2];
    igual(['2025-01-14 15:02:00.000',39.0031,-0.16665,70], [$m['utc'],$m['lat'],$m['lng'],$m['ruido']]);
});
prueba('cambio de hora y fechas inválidas', function () {
    $r = RecorridosS04T06::generar('2025-03-31');
    igual('2025-03-29 09:00:00.000', $r['A']['muestras'][0]['utc']);
    igual('2025-03-30 14:02:00.000', $r['B']['muestras'][2]['utc']);
    foreach (['2025-02-29','2999-01-01'] as $f) {
        lanza(InvalidArgumentException::class, fn()=>RecorridosS04T06::generar($f));
    }
});
prueba('historial privado, repetición y conservación de las lecturas públicas', function () use ($bd,$p,$antes,$fecha,$id) {
    igual(['2025-01-14','2025-01-13'], array_column($p->cuenta(['id'=>$id])['historial'], 'fecha'));
    igual([], $p->cuenta(['id'=>'U-60007'])['historial']);
    RecorridosS04T06::cargar($bd, $fecha);
    lanza(LogicException::class, fn()=>RecorridosS04T06::cargar($bd,'2025-01-16'));
    igual(31, $bd->query('SELECT COUNT(*) FROM medicion')->fetchColumn());
    igual(2, $bd->query('SELECT COUNT(*) FROM usuario')->fetchColumn());
    igual($antes, $bd->query('SELECT * FROM medicion WHERE portador_id IS NULL')->fetchAll());
});
prueba('un fallo a mitad de carga revierte usuario, nodo y mediciones', function () use ($fecha) {
    $db = crearBDPrueba();
    $db->exec("CREATE TRIGGER fallo BEFORE INSERT ON medicion WHEN NEW.valor=70
        BEGIN SELECT RAISE(ABORT, 'fallo de prueba'); END");
    lanza(PDOException::class, fn()=>RecorridosS04T06::cargar($db, $fecha));
    igual(0, $db->query("SELECT COUNT(*) FROM nodo WHERE codigo='RSP-QA06'")->fetchColumn());
    igual(0, $db->query('SELECT COUNT(*) FROM usuario')->fetchColumn());
    igual(0, $db->query('SELECT COUNT(*) FROM medicion')->fetchColumn());
});
prueba('rechaza archivos SQLite sin marca de prueba', function () use ($fecha) {
    $f = tempnam(sys_get_temp_dir(), 'ruta_');
    try {
        $db = new PDO('sqlite:'.$f);
        lanza(LogicException::class, fn()=>RecorridosS04T06::cargar($db, $fecha));
    } finally {
        unset($db);
        unlink($f);
    }
});
// El proceso auxiliar de ApiTest solo escucha en 127.0.0.1.
prueba('GET /yo devuelve dos días solo al titular', function () use ($id, $fecha) {
    require_once __DIR__ . '/proceso_prueba.php';
    require_once __DIR__ . '/../logica/Cuentas.php';
    $f = tempnam(sys_get_temp_dir(), 's04t06_');
    if ($f === false) throw new RuntimeException('Falta el fichero temporal.');
    try {
        $db = crearBDPrueba('sqlite:'.$f);
        $db->exec('PRAGMA application_id='.RecorridosS04T06::MARCA);
        $cuentas = new Cuentas($db);
        $sesiones = [];
        foreach ([$id=>'mapa06@example.test','U-60007'=>'otro@example.test'] as $usuario=>$correo) {
            $clave = bin2hex(random_bytes(24));
            crearUsuario($db, $usuario, 'vecino', $correo, $clave, ['nombre'=>$usuario === $id ? 'MapaQA' : 'OtroQA']);
            $sesiones[$usuario] = $cuentas->iniciarSesion($correo, $clave, 'app')['token'];
        }
        RecorridosS04T06::cargar($db, $fecha);
        [$proceso, $base] = iniciarServidorPrueba('sqlite:'.$f);
        foreach ($sesiones as $usuario=>$token) {
            $ctx = stream_context_create(['http'=>['header'=>"X-Respira-Token: $token",
                'follow_location'=>0, 'timeout'=>10, 'ignore_errors'=>true]]);
            $yo = json_decode(file_get_contents($base.'/yo', false, $ctx), true, 512, JSON_THROW_ON_ERROR);
            cierto(str_contains($http_response_header[0], ' 200 '));
            igual($usuario, $yo['usuario']['id']);
            $hist = $yo['cuenta']['historial'];
            igual($usuario === $id ? [193,162] : [], array_column(array_column($hist, 'recorrido'), 'distancia_m'));
        }
    } finally {
        if (isset($proceso)) {
            proc_terminate($proceso);
            proc_close($proceso);
        }
        unset($cuentas, $db);
        gc_collect_cycles();
        unlink($f);
    }
});
resumen();
