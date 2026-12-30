<?php
// Ejecutar con PHP 8.2 y pdo_sqlite. El servidor temporal escucha en loopback.
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }
require_once __DIR__ . '/fixtures/RecorridosS04T06.php';
require_once __DIR__ . '/mini_test.php';

prueba('temperatura usa las mismas posiciones y fechas y solo añade un Alto en B', function () {
    $fecha = '2026-12-29';
    $ruido = RecorridosS04T06::generar($fecha);
    $temp = RecorridosS04T06::generar($fecha, 'temperatura');
    igual($ruido['A'], $temp['A']);
    igual($ruido, RecorridosS04T06::generar($fecha, 'ruido'));
    igual([50,58,70,56,51], array_column($ruido['B']['muestras'], 'ruido'));
    igual([50,58,61,56,51], array_column($temp['B']['muestras'], 'ruido'));
    igual([22,27,35,29,22], array_column($temp['B']['muestras'], 'temp'));
    igual(27.0, $temp['B']['resumen']['temp']['media']);
    igual(35, $temp['B']['resumen']['temp']['max']);
    igual([['posicion'=>3,'tipo'=>'temp']], $temp['B']['altos']);
    foreach (['local','utc','lat','lng'] as $campo) {
        igual(array_column($ruido['B']['muestras'], $campo), array_column($temp['B']['muestras'], $campo));
    }
    lanza(InvalidArgumentException::class, fn()=>RecorridosS04T06::generar($fecha, 'otro'));
});

prueba('cargas repetidas no mezclan las dos variantes', function () {
    $fecha = '2026-12-29';
    foreach (['ruido'=>'temperatura','temperatura'=>'ruido'] as $primera=>$otra) {
        $db = crearBDPrueba();
        RecorridosS04T06::cargar($db, $fecha, $primera);
        RecorridosS04T06::cargar($db, $fecha, $primera);
        lanza(LogicException::class, fn()=>RecorridosS04T06::cargar($db, $fecha, $otra));
        igual(30, $db->query('SELECT COUNT(*) FROM medicion')->fetchColumn());
        igual(30, $db->query("SELECT COUNT(*) FROM medicion WHERE origen='simulado'")->fetchColumn());
        igual(0, $db->query('SELECT COUNT(*) FROM alerta_emitida')->fetchColumn());
    }
});
resumen();
