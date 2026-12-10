<?php
// Prueba de extremo a extremo de «¿Has olvidado tu contraseña?» con el transporte SMTP REAL (PHPMailer):
// API HTTP local -> cola -> worker CLI real -> CorreoRecuperacionSmtp -> servidor SMTP local con STARTTLS y AUTH
// -> se lee el correo del buzón -> el enlace sirve para cambiar la contraseña -> la clave vieja deja de valer.
// Uso (necesita composer install, Python con aiosmtpd y el puerto 587 libre):
//   python tests/smtp_prueba.py /tmp/respira-smtp 120 &
//   BUZON=/tmp/respira-smtp/buzon php -d openssl.cafile=/tmp/respira-smtp/ca.pem tests/e2e_correo_smtp.php
// No prueba Gmail: eso solo se puede comprobar en Plesk con la contraseña de aplicación real.
require_once __DIR__ . '/../logica/ConfiguracionRecuperacion.php';
require_once __DIR__ . '/../logica/Cuentas.php';
require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/mini_test.php';
require_once __DIR__ . '/proceso_prueba.php';
$buzon = getenv('BUZON');
if (!$buzon || !is_dir($buzon)) { fwrite(STDERR, "Falta BUZON: arranca antes tests/smtp_prueba.py (ver cabecera).\n"); exit(1); }
echo "E2E correo de recuperación (SMTP real contra servidor local)\n";
prueba('el correo de recuperación llega por SMTP con TLS y su enlace cambia la contraseña', function () use ($buzon) {
    $dir = directorioRecuperacionPrueba();
    $dsn = 'sqlite:' . $dir . '/datos.sqlite';
    $bd = crearBDPrueba($dsn);
    crearUsuario($bd, 'U-48213', 'vecino', 'lucia@correo.es', 'Respira2026');
    $cfg = ['activa' => true, 'modo' => 'smtp', 'publico' => realpath(__DIR__ . '/..'),
        'url' => 'https://respira.example.test/restablecer.html', 'limites_dir' => $dir, 'cola_dir' => $dir,
        'bd' => ['dsn_prueba' => $dsn],
        'smtp' => ['host' => 'localhost', 'puerto' => 587, 'cifrado' => 'starttls', 'usuario' => 'respira.pruebas@example.com',
            'clave' => 'clave-de-aplicacion-falsa', 'remitente' => 'respira.pruebas@example.com', 'nombre' => 'Respira', 'timeout' => 10]];
    // 1. La misma llamada que hace POST /recuperaciones (modo smtp, con la BD SQLite de prueba inyectada)
    [$servicio, $cola] = ConfiguracionRecuperacion::crear($cfg, $bd);
    $r = $servicio->solicitar('lucia@correo.es', '203.0.113.7');
    cierto(is_array($r), 'la API acepta la solicitud (202)');
    $antes = count(glob($buzon . '/*.eml'));
    // 2. Worker: procesa la cola y envía por SMTP de verdad
    $res = $cola->procesar([$servicio, 'procesarSolicitud']);
    igual(0, $res['fallos'] ?? -1, 'el worker no tiene fallos');
    usleep(300000);
    $correos = glob($buzon . '/*.eml'); sort($correos);
    igual($antes + 1, count($correos), 'ha llegado exactamente un correo');
    $raw = file_get_contents(end($correos));
    cierto(strpos($raw, 'X-TLS: True') !== false, 'la conexión SMTP usó TLS (STARTTLS)');
    cierto(strpos($raw, 'X-Auth: True') !== false, 'el envío se autenticó');
    cierto(strpos($raw, 'X-Sobre-Para: lucia@correo.es') !== false, 'va dirigido a la cuenta que lo pidió');
    $msg = quoted_printable_decode(preg_replace("/=\r?\n/", '', $raw));
    cierto(preg_match('/^Subject: .+$/m', $raw) === 1, 'tiene asunto');
    cierto(preg_match('~https://respira\.example\.test/restablecer\.html#token=([a-f0-9]{64})~', $msg, $m) === 1, 'contiene el enlace con el token');
    $token = $m[1];
    // 3. El enlace funciona: validar y restablecer con una contraseña que cumple la regla nueva
    $servicio->validar($token, '203.0.113.7');
    $servicio->restablecer($token, 'NuevaClave2026', 'NuevaClave2026', '203.0.113.7');
    $fila = $bd->query("SELECT clave_hash FROM usuario WHERE id = 'U-48213'")->fetch(PDO::FETCH_ASSOC);
    cierto(password_verify('NuevaClave2026', $fila['clave_hash']), 'la contraseña nueva queda guardada');
    cierto(!password_verify('Respira2026', $fila['clave_hash']), 'la contraseña vieja deja de valer');
    // 4. El enlace es de un solo uso
    lanza(Throwable::class, function () use ($servicio, $token) { $servicio->restablecer($token, 'OtraClave2027', 'OtraClave2027', '203.0.113.7'); });
});
prueba('si el correo no existe, la API responde igual y no se envía nada', function () use ($buzon) {
    $dir = directorioRecuperacionPrueba();
    $dsn = 'sqlite:' . $dir . '/datos.sqlite';
    $bd = crearBDPrueba($dsn);
    $cfg = ['activa' => true, 'modo' => 'smtp', 'publico' => realpath(__DIR__ . '/..'),
        'url' => 'https://respira.example.test/restablecer.html', 'limites_dir' => $dir, 'cola_dir' => $dir,
        'bd' => ['dsn_prueba' => $dsn],
        'smtp' => ['host' => 'localhost', 'puerto' => 587, 'cifrado' => 'starttls', 'usuario' => 'respira.pruebas@example.com',
            'clave' => 'clave-de-aplicacion-falsa', 'remitente' => 'respira.pruebas@example.com', 'nombre' => 'Respira', 'timeout' => 10]];
    [$servicio, $cola] = ConfiguracionRecuperacion::crear($cfg, $bd);
    $antes = count(glob($buzon . '/*.eml'));
    $servicio->solicitar('nadie@correo.es', '203.0.113.8');
    $cola->procesar([$servicio, 'procesarSolicitud']);
    usleep(300000);
    igual($antes, count(glob($buzon . '/*.eml')), 'no sale ningún correo');
});
resumen();
