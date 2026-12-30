<?php
// S04-T06 · Solo CLI. Uso desde la raíz con PHP 8.2 y pdo_sqlite:
// php servidor/tests/fixtures/RecorridosS04T06.php 2026-12-29 [ruido|temperatura]
// Imprime JSON. Sin fecha usa hoy en Madrid. No acepta una ruta de BD.
// Para T12, usar muestras en orden y separar los gases de las lecturas del nodo.
// Nunca cargar en la BD del mapa: los agregados públicos incluyen los simulados.
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }

require_once __DIR__ . '/../bd_prueba.php';
require_once __DIR__ . '/../../logica/Logica.php';
require_once __DIR__ . '/../../logica/Puntos.php';

final class RecorridosS04T06 {
    const USUARIO = 'U-60006';
    const NODO = 'RSP-QA06';
    const MARCA = 0x540612; // Solo para una copia SQLite de pruebas preparada explícitamente.
    const UNIDADES = ['temp'=>'°C', 'o3'=>'ppm', 'ruido'=>'dB', 'no2'=>'µg/m³', 'so2'=>'µg/m³', 'co'=>'mg/m³'];

    public static function generar(?string $fecha = null, string $escenario = 'ruido'): array {
        if (!in_array($escenario, ['ruido', 'temperatura'], true)) {
            throw new InvalidArgumentException('Escenario inválido. Usa ruido o temperatura.');
        }
        $hoy = new DateTimeImmutable('today', new DateTimeZone('Europe/Madrid'));
        $fecha = $fecha ?? $hoy->format('Y-m-d');
        $dia = DateTimeImmutable::createFromFormat('!Y-m-d', $fecha, $hoy->getTimezone());
        if (!$dia || $dia->format('Y-m-d') !== $fecha || $dia > $hoy) {
            throw new InvalidArgumentException('Referencia inválida o futura. Usa AAAA-MM-DD.');
        }
        $serie = [
            'temp'=>[21, 24, 28, 26, 23], 'o3'=>[.040, .055, .075, .065, .045],
            'ruido'=>[50, 58, 61, 56, 51], 'no2'=>[22, 38, 65, 50, 25],
            'so2'=>[60, 110, 150, 135, 85], 'co'=>[1.2, 3.8, 5.2, 4.1, 2.2],
        ];
        $rutas = [
            'A'=>['Recorrido sin picos', 2, 10, [
                [39.00220,-.16679], [39.00255,-.16690], [39.00290,-.16670],
                [39.00325,-.16665], [39.00360,-.16655],
            ]],
            'B'=>['Recorrido con pico', 1, 16, [
                [39.00270,-.16762], [39.00285,-.16711], [39.00310,-.16665],
                [39.00284,-.16618], [39.00257,-.16576],
            ]],
        ];
        $salida = [];
        foreach ($rutas as $id => [$nombre, $dias, $hora, $coords]) {
            $inicio = $dia->modify("-$dias days")->setTime($hora, 0);
            $muestras = [];
            $resumen = [];
            $altos = [];
            $valores = $serie;
            if ($id === 'B') {
                if ($escenario === 'ruido') {
                    $valores['ruido'][2] = 70;
                } else {
                    $valores['temp'] = [22, 27, 35, 29, 22];
                }
            }
            foreach ($coords as $i => [$lat, $lng]) {
                $t = $inicio->modify("+$i minutes");
                $utc = Base::fechaBD($t->getTimestamp() * 1000);
                $fila = ['local'=>$t->format(DATE_ATOM), 'utc'=>$utc, 'lat'=>$lat, 'lng'=>$lng];
                foreach ($valores as $tipo => $lista) {
                    $fila[$tipo] = $lista[$i];
                    if (Logica::nivelDe($tipo, $lista[$i]) === 'alto') {
                        $altos[] = ['posicion'=>$i+1, 'tipo'=>$tipo];
                    }
                }
                $muestras[] = $fila;
            }
            foreach ($valores as $tipo => $lista) {
                $media = round(array_sum($lista) / count($lista), 6);
                $resumen[$tipo] = ['media'=>$media, 'min'=>min($lista), 'max'=>max($lista),
                    'nivel_media'=>Logica::nivelDe($tipo, $media), 'nivel_max'=>Logica::nivelDe($tipo, max($lista))];
            }
            $salida[$id] = ['nombre'=>$nombre, 'fecha'=>$inicio->format('Y-m-d'), 'muestras'=>$muestras,
                'resumen'=>$resumen, 'altos'=>$altos];
        }
        return $salida;
    }

    // No usa guardarMedicion: esa vía etiqueta cada lectura como real.
    public static function cargar(PDO $bd, ?string $fecha = null, string $escenario = 'ruido'): array {
        if ($bd->getAttribute(PDO::ATTR_DRIVER_NAME) !== 'sqlite' ||
            ($bd->query('PRAGMA database_list')->fetch(PDO::FETCH_ASSOC)['file'] !== '' &&
             (int) $bd->query('PRAGMA application_id')->fetchColumn() !== self::MARCA)) {
            throw new LogicException('Se requiere SQLite de pruebas.');
        }
        $rutas = self::generar($fecha, $escenario);
        $bd->beginTransaction();
        try {
            $id = self::USUARIO;
            $nodo = self::NODO;
            $u = $bd->query("SELECT nombre,email,rol FROM usuario WHERE id='$id'")->fetch(PDO::FETCH_ASSOC);
            if (!$u) {
                crearUsuario($bd, $id, 'vecino', 'mapa06@example.test', bin2hex(random_bytes(24)), ['nombre'=>'MapaQA']);
            } elseif ($u !== ['nombre'=>'MapaQA', 'email'=>'mapa06@example.test', 'rol'=>'vecino']) {
                throw new LogicException('El usuario no es MapaQA.');
            }
            $marca = 'Pruebas S04-T06';
            $existente = $bd->query("SELECT asignado_a FROM nodo WHERE codigo='$nodo'")->fetchColumn();
            if ($existente === false) {
                $bd->exec("INSERT INTO nodo (codigo,ayuntamiento_id,tipo,magnitudes,estado,asignado_a)
                    VALUES ('$nodo','gandia','trabajador','o3,temp,ruido','baja','$marca')");
            } elseif ($existente !== $marca) {
                throw new LogicException('Código de nodo ocupado.');
            }
            $logica = new Logica($bd);
            $esperadas = [];
            foreach ($rutas as $ruta) {
                foreach ($ruta['muestras'] as $m) {
                    if ($logica->zonaDe($m['lat'], $m['lng']) !== 'clot') {
                        throw new LogicException('Coordenadas fuera de Clot.');
                    }
                    foreach (Logica::MAGNITUDES as $tipo) {
                        $esperadas[] = [$nodo, $tipo, $m[$tipo], $m['utc'], $m['lat'], $m['lng'], 'clot', $id, 'simulado'];
                    }
                }
            }
            $campos = 'id_nodo,tipo,valor,fecha_medicion,lat,lng,zona_id,portador_id,origen';
            $inicio = Base::fechaBD(Base::inicioDia($rutas['A']['fecha']));
            $fin = Base::fechaBD(Base::inicioDia(Base::sumarDias($rutas['B']['fecha'], 1)));
            $st = $bd->prepare("SELECT $campos FROM medicion WHERE id_nodo=? OR
                (portador_id=? AND fecha_medicion>=? AND fecha_medicion<?) ORDER BY id");
            $st->execute([$nodo, $id, $inicio, $fin]);
            $previas = $st->fetchAll(PDO::FETCH_NUM);
            if ($previas && $previas != $esperadas) {
                throw new LogicException('Ya hay otras mediciones. Usa otra copia limpia.');
            }
            if (!$previas) {
                $dias = $bd->prepare('SELECT COUNT(*) FROM puntos_dia WHERE usuario_id=? AND fecha IN (?,?)');
                $dias->execute([$id, $rutas['A']['fecha'], $rutas['B']['fecha']]);
                if ($dias->fetchColumn()) throw new LogicException('Días ya cerrados.');
                $insertar = $bd->prepare("INSERT INTO medicion ($campos) VALUES (?,?,?,?,?,?,?,?,?)");
                foreach ($esperadas as $fila) $insertar->execute($fila);
            }
            $bd->commit();
        } catch (Throwable $e) {
            $bd->rollBack();
            throw $e;
        }
        return $rutas;
    }
}

if (realpath($_SERVER['SCRIPT_FILENAME'] ?? '') === __FILE__) {
    $bd = crearBDPrueba();
    $rutas = RecorridosS04T06::cargar($bd, $argv[1] ?? null, $argv[2] ?? 'ruido');
    foreach ($rutas as &$ruta) {
        $ruta['dia'] = (new Puntos($bd))->calcularDia(RecorridosS04T06::USUARIO, $ruta['fecha']);
    }
    unset($ruta);
    echo json_encode(['usuario'=>RecorridosS04T06::USUARIO, 'nodo'=>RecorridosS04T06::NODO,
        'origen'=>'simulado', 'zona'=>'clot', 'unidades'=>RecorridosS04T06::UNIDADES,
        'limites'=>Logica::LIMITES, 'tipos_en_bd'=>Logica::MAGNITUDES, 'recorridos'=>$rutas],
        JSON_PRETTY_PRINT | JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR), PHP_EOL;
}
