<?php
// Bloque 'recuperacion' de api/config.php (Plesk sin variables de entorno).
require_once __DIR__ . '/../logica/ConfiguracionRecuperacion.php';
require_once __DIR__ . '/mini_test.php';
require_once __DIR__ . '/proceso_prueba.php';

function configApiPrueba(array $extra): string {
    $dir = directorioRecuperacionPrueba();
    $f = $dir . '/config.php';
    file_put_contents($f, "<?php\nreturn " . var_export(array_merge(['host' => 'localhost', 'bd' => 'respira',
        'usuario' => 'u', 'clave' => 'c', 'prefijo' => '', 'url_web' => 'https://respira.example.test/respira/web/',
        'smtp' => ['host' => 'smtp.gmail.com', 'puerto' => 587, 'usuario' => 'nodia@example.test', 'clave' => 'app', 'nombre' => 'Respira']],
        $extra), true) . ";\n");
    return $f;
}

prueba('sin bloque recuperacion queda desactivada', function () {
    igual(['activa' => false], ConfiguracionRecuperacion::desdeApi(configApiPrueba([])));
    igual(['activa' => false], ConfiguracionRecuperacion::desdeApi(configApiPrueba(['recuperacion' => ['activa' => false]])));
    igual(['activa' => false], ConfiguracionRecuperacion::desdeApi('/no/existe/config.php'));
});

prueba('reutiliza BD, SMTP y url_web; crea las carpetas privadas', function () {
    $priv = directorioRecuperacionPrueba() . '/privado';
    $c = ConfiguracionRecuperacion::desdeApi(configApiPrueba(['recuperacion' => ['activa' => true, 'dir' => $priv, 'publico' => '/var/www/httpdocs']]));
    igual('https://respira.example.test/respira/web/restablecer.html', $c['url']);
    igual('smtp', $c['modo']);
    igual('respira', $c['bd']['bd']);
    igual('starttls', $c['smtp']['cifrado']);
    igual('nodia@example.test', $c['smtp']['remitente']);
    cierto(is_dir($priv . '/cola') && is_dir($priv . '/limites') && is_dir($priv . '/correos'), 'carpetas creadas');
    // El adaptador SMTP acepta la configuración derivada.
    new CorreoRecuperacionSmtp($c['smtp']);
});

prueba('puerto 465 usa SMTPS', function () {
    $c = ConfiguracionRecuperacion::desdeApi(configApiPrueba(['smtp' => ['host' => 'smtp.gmail.com', 'puerto' => 465,
        'usuario' => 'nodia@example.test', 'clave' => 'app'], 'recuperacion' => ['activa' => true, 'dir' => '/tmp/x', 'publico' => '/var/www']]));
    igual('smtps', $c['smtp']['cifrado']);
});

prueba('carpetas dentro del document root se rechazan', function () {
    $pub = directorioRecuperacionPrueba();
    $c = ConfiguracionRecuperacion::desdeApi(configApiPrueba(['recuperacion' => ['activa' => true, 'dir' => $pub . '/dentro', 'publico' => $pub]]));
    lanza(RuntimeException::class, function () use ($c) { ConfiguracionRecuperacion::crear($c); });
});

resumen();
