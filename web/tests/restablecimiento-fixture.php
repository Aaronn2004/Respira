<?php
// Router exclusivamente de QA. El document root real del proceso es un directorio temporal vacío.
$dir = getenv('RESPIRA_WEB_QA_DIR') ?: '';
$port = getenv('RESPIRA_WEB_QA_PORT') ?: '';
if (!in_array(PHP_SAPI, ['cli', 'cli-server'], true) || !preg_match('/^[0-9]{4,5}$/D', $port)
    || !is_file($dir . '/respira-web-qa') || basename($dir) !== basename(realpath($dir) ?: '')
    || !str_starts_with(basename($dir), 'respira-web-qa-')) {
    http_response_code(404); exit(1);
}
$servidor = __DIR__ . '/../../servidor';
if (PHP_SAPI === 'cli') {
    require_once $servidor . '/tests/bd_prueba.php';
    require_once $servidor . '/logica/Recuperacion.php';
    $bd = crearBDPrueba('sqlite:' . $dir . '/datos.sqlite');
    crearUsuario($bd, 'A-0001', 'admin', 'admin@example.test', 'InicioQA2026!');
    crearUsuario($bd, 'U-10001', 'vecino', 'vecina@example.test', 'InicioQA2026!');
    crearUsuario($bd, 'T-0100', 'trabajador', 'historico@example.test', 'InicioQA2026!');
    $ahora = (int) (microtime(true) * 1000);
    $tokens = [];
    foreach (['historico' => 3600000, 'caducado' => -1000] as $caso => $diferencia) {
        $tokens[$caso] = bin2hex(random_bytes(32));
        $bd->prepare("INSERT INTO token VALUES (?, 'T-0100', 'recuperar', ?)")
            ->execute([Cuentas::hashToken($tokens[$caso]), Base::fechaBD($ahora + $diferencia)]);
    }
    echo json_encode($tokens);
    exit;
}
if (($_SERVER['REMOTE_ADDR'] ?? '') !== '127.0.0.1'
    || ($_SERVER['HTTP_HOST'] ?? '') !== '127.0.0.1:' . $port) {
    http_response_code(403); exit;
}
$path = parse_url($_SERVER['REQUEST_URI'], PHP_URL_PATH);
header('Cache-Control: no-store');
header('Referrer-Policy: no-referrer');
if (str_starts_with($path, '/api/index.php/')) {
    putenv('RESPIRA_DSN=sqlite:' . $dir . '/datos.sqlite');
    putenv('RESPIRA_PREFIJO=');
    putenv('RESPIRA_SIMULACION=0');
    putenv('RESPIRA_CORREO_ARCHIVO=' . $dir . '/alta.txt');
    putenv('RESPIRA_ENLACES_LIMITES_DIR=' . $dir);
    putenv('RESPIRA_RECUPERACION_CONFIG=');
    putenv('RESPIRA_RECUPERACION_ACTIVA=');
    putenv('RESPIRA_RECUPERACION_MODO=prueba');
    putenv('RESPIRA_RECUPERACION_PRUEBA_DIR=' . $dir);
    putenv('RESPIRA_RECUPERACION_URL=http://127.0.0.1:' . $port . '/web/restablecer.html');
    require $servidor . '/api/index.php';
    exit;
}
if ($path === '/web/js/config.js') {
    header('Content-Type: application/javascript; charset=utf-8');
    echo 'window.RESPIRA_CONFIG={API_URL:"/api/index.php", MAPS_API_KEY:"", MOSTRAR_CUENTAS_PRUEBA:false};';
    exit;
}
if ($path === '/web/' || $path === '/web/demo/') { $path .= 'index.html'; }
$demo = str_starts_with($path, '/web/demo/');
if ($demo) { $path = '/web/' . substr($path, strlen('/web/demo/')); }
if (!preg_match('~^/web/(index\.html|restablecer\.html|(?:js|css|img)/[a-z0-9-]+\.(?:js|css|svg))$~D', $path, $m)) {
    http_response_code(404); exit;
}
if ($m[1] === 'js/config.js') {
    header('Content-Type: application/javascript; charset=utf-8');
    echo 'window.RESPIRA_CONFIG={API_URL:"", MAPS_API_KEY:"", MOSTRAR_CUENTAS_PRUEBA:false};';
    exit;
}
$archivo = __DIR__ . '/../' . $m[1];
if (!is_file($archivo)) { http_response_code(404); exit; }
$tipos = ['html' => 'text/html', 'js' => 'application/javascript', 'css' => 'text/css', 'svg' => 'image/svg+xml'];
header('Content-Type: ' . $tipos[pathinfo($archivo, PATHINFO_EXTENSION)] . '; charset=utf-8');
readfile($archivo);
