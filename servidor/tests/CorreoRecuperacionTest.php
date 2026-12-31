<?php
require_once __DIR__ . '/../vendor/autoload.php';
require_once __DIR__ . '/../logica/ConfiguracionRecuperacion.php';
require_once __DIR__ . '/../logica/PlantillaCorreoVerificacion.php';
require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/mini_test.php';
require_once __DIR__ . '/proceso_prueba.php';

/** PHPMailer real construye MIME; send() está sustituido y NUNCA abre sockets. */
class MailerCapturado extends \PHPMailer\PHPMailer\PHPMailer {
    public $fallo = '';
    public $cerrado = false;
    public function send() {
        if ($this->fallo !== '') { throw new RuntimeException($this->fallo); }
        return $this->preSend();
    }
    public function smtpClose() { $this->cerrado = true; }
}
function smtpFicticio(): array {
    return ['host' => 'smtp.example.test', 'puerto' => 587, 'cifrado' => 'starttls',
        'usuario' => 'remitente@example.test', 'clave' => 'secreto-ficticio-de-test',
        'remitente' => 'remitente@example.test', 'nombre' => 'Respira · Nodia', 'timeout' => 2];
}
function entornoCorreo(): array {
    $dir = directorioRecuperacionPrueba();
    $bd = crearBDPrueba('sqlite:' . $dir . '/datos.sqlite');
    crearUsuario($bd, 'U-10001', 'vecino', 'persona@example.test', 'Anterior2026!');
    $cfg = ['activa' => true, 'modo' => 'smtp', 'publico' => realpath(__DIR__ . '/..'),
        'url' => 'https://respira.example.test/restablecer.html', 'limites_dir' => $dir, 'cola_dir' => $dir,
        'prueba_dir' => $dir, 'bd' => ['prefijo' => ''], 'smtp' => smtpFicticio()];
    $estado = (object) ['ahora' => 1800000000000];
    return [$dir, $bd, $cfg, $estado];
}

echo "CorreoRecuperacionTest\n";
prueba('plantilla española HTML/texto, sin recursos externos y TTL desde una sola constante', function () {
    $url = 'https://respira.example.test/restablecer.html#token=' . str_repeat('a', 64);
    $m = PlantillaCorreoRecuperacion::crear($url, Recuperacion::DURACION_TOKEN_MS);
    igual('Restablece tu contraseña de Respira', $m['asunto']);
    foreach (['texto', 'html'] as $k) {
        cierto(strpos($m[$k], '60 minutos') !== false);
        cierto(strpos($m[$k], $url) !== false);
        cierto(strpos($m[$k], 'solo puede utilizarse una vez') !== false);
    }
    cierto(strpos($m['html'], '#0A6C74') !== false);
    cierto(!preg_match('/<(img|script|link|iframe)\b/i', $m['html']));
    $otra = PlantillaCorreoRecuperacion::crear($url, 30 * 60000);
    cierto(strpos($otra['texto'], '30 minutos') !== false, 'no se fija el texto a 60');
});
prueba('contenido dinámico escapado en atributos y texto HTML', function () {
    $m = PlantillaCorreoRecuperacion::crear('https://example.test/" onclick="alert(1)&<x>', 3600000);
    cierto(strpos($m['html'], '&quot;') !== false && strpos($m['html'], '&lt;x&gt;') !== false);
    cierto(strpos($m['html'], 'href="https://example.test/" onclick=') === false);
});
prueba('PHPMailer real: MIME multipart, remitente, destinatario, asunto y TLS estricto; sin envío real', function () {
    $mail = new MailerCapturado(true);
    $emisor = new CorreoRecuperacionSmtp(smtpFicticio(), function () use ($mail) { return $mail; });
    $m = PlantillaCorreoRecuperacion::crear('https://example.test/reset#token=ficticio', 3600000);
    cierto($emisor('persona@example.test', $m['asunto'], $m['texto'], $m['html']));
    igual('remitente@example.test', $mail->From);
    igual('Respira · Nodia', $mail->FromName);
    igual('persona@example.test', $mail->getToAddresses()[0][0]);
    igual($m['asunto'], $mail->Subject);
    igual($m['texto'], $mail->AltBody);
    igual($m['html'], $mail->Body);
    $mime = $mail->getSentMIMEMessage();
    cierto(strpos($mime, 'multipart/alternative') !== false);
    cierto(strpos($mime, 'text/plain') !== false && strpos($mime, 'text/html') !== false);
    cierto(strpos($mime, smtpFicticio()['clave']) === false);
    igual('smtp', $mail->Mailer);
    igual('tls', $mail->SMTPSecure);
    igual(587, $mail->Port);
    igual(2, $mail->Timeout);
    igual(2, $mail->getSMTPInstance()->Timelimit);
    igual(['ssl' => ['verify_peer' => true, 'verify_peer_name' => true, 'allow_self_signed' => false]], $mail->SMTPOptions);
    igual(0, $mail->SMTPDebug);
    cierto($mail->SMTPAuth && $mail->cerrado);
});
prueba('alta: texto plano y SMTPS 465 mediante el mismo adaptador, sin sockets', function () {
    $mail = new MailerCapturado(true);
    $cfg = array_merge(smtpFicticio(), ['puerto' => 465, 'cifrado' => 'smtps']);
    $emisor = new CorreoRecuperacionSmtp($cfg, function () use ($mail) { return $mail; });
    cierto($emisor('trabajador@example.test', 'Tu cuenta de Respira', 'Enlace de prueba; caduca en 48 horas.'));
    igual('text/plain', $mail->ContentType);
    igual('Enlace de prueba; caduca en 48 horas.', $mail->Body);
    igual('ssl', $mail->SMTPSecure);
    igual(465, $mail->Port);
    cierto($mail->SMTPOptions['ssl']['verify_peer'] && $mail->cerrado);
});
prueba('verificación: PHPMailer prepara HTML y texto alternativo con el enlace propio', function () {
    $mail = new MailerCapturado(true);
    $emisor = new CorreoRecuperacionSmtp(smtpFicticio(), static fn() => $mail);
    $enlace = 'https://example.test/respira/web/verificar.html#enlace-de-prueba';
    $m = PlantillaCorreoVerificacion::crear($enlace);
    cierto($emisor('persona@example.test', $m['asunto'], $m['texto'], $m['html']));
    igual('Confirma tu correo electrónico en Respira', $mail->Subject);
    cierto(str_contains($mail->AltBody, $enlace) && str_contains($mail->Body, 'href="' . $enlace . '"'));
    cierto(str_contains($mail->getSentMIMEMessage(), 'multipart/alternative'));
    cierto($mail->SMTPOptions['ssl']['verify_peer'] && $mail->SMTPOptions['ssl']['verify_peer_name']);
});
prueba('SMTP incompleto, inseguro, cabeceras inyectadas y timeout inválido se rechazan antes del envío', function () {
    $base = smtpFicticio();
    foreach (['host', 'usuario', 'clave', 'remitente', 'nombre'] as $k) {
        $cfg = $base; unset($cfg[$k]);
        lanza(InvalidArgumentException::class, function () use ($cfg) { new CorreoRecuperacionSmtp($cfg); });
    }
    foreach ([['cifrado' => ''], ['puerto' => 25], ['puerto' => 465], ['cifrado' => 'smtps'], ['timeout' => 0], ['timeout' => 31],
        ['nombre' => "Respira\r\nBcc: otro@example.test"], ['host' => 'smtp.example.test;otro'], ['remitente' => 'otro@example.test']] as $cambio) {
        lanza(InvalidArgumentException::class, function () use ($base, $cambio) { new CorreoRecuperacionSmtp(array_merge($base, $cambio)); });
    }
});

foreach (['autenticacion', 'conexion', 'timeout'] as $fallo) {
    prueba('fallo SMTP inyectado ' . $fallo . ': sin secretos ni cambios de clave/sesión, revoca solo enlace nuevo', function () use ($fallo) {
        [$dir, $bd, $cfg, $estado] = entornoCorreo();
        $reloj = function () use ($estado) { return $estado->ahora; };
        $c = new Cuentas($bd, '', $reloj);
        $sesion = $c->iniciarSesion('persona@example.test', 'Anterior2026!', 'app')['token'];
        $previa = new Recuperacion($bd, new LimiteRecuperacion($dir . '/previo.json', $reloj), function () { return true; }, $cfg['url'], '', $reloj);
        $previa->solicitar('persona@example.test', 'previa');
        $hashAntes = $bd->query("SELECT token_hash FROM token WHERE tipo='recuperar'")->fetchColumn();
        $mail = new MailerCapturado(true);
        $mail->fallo = $fallo . ': secreto-ficticio-de-test enlace-sensible';
        $emisor = new CorreoRecuperacionSmtp(smtpFicticio(), function () use ($mail) { return $mail; });
        [$r, $cola] = ConfiguracionRecuperacion::crear($cfg, $bd, $emisor, $reloj);
        $salida = $r->solicitar('persona@example.test', 'ip1');
        igual($salida, $r->solicitar('desconocido@example.test', 'ip1'));
        ob_start();
        $resultado = $cola->procesar([$r, 'procesarSolicitud']);
        $publicado = ob_get_clean();
        igual('', $publicado);
        igual(['procesadas' => 2, 'fallos' => 1, 'descartadas' => 0], $resultado);
        igual($hashAntes, $bd->query("SELECT token_hash FROM token WHERE tipo='recuperar'")->fetchColumn());
        igual(1, (int) $bd->query("SELECT COUNT(*) FROM token WHERE tipo='recuperar'")->fetchColumn());
        cierto($c->usuarioDeSesion($sesion) !== null);
        cierto(password_verify('Anterior2026!', $c->usuarioPorId('U-10001')['clave_hash']));
        igual([], glob($dir . '/solicitud-*.json'));
    });
}

prueba('solicitar registra versión privada sin SMTP; respuesta genérica, token y TTL nacen en el worker', function () {
    [$dir, $bd, $cfg, $s] = entornoCorreo();
    $reloj = function () use ($s) { return $s->ahora; };
    $mensajes = [];
    $emisor = function ($para, $asunto, $texto, $html) use (&$mensajes) { $mensajes[] = compact('para', 'asunto', 'texto', 'html'); return true; };
    [$r, $cola] = ConfiguracionRecuperacion::crear($cfg, $bd, $emisor, $reloj);
    igual($r->solicitar('persona@example.test', 'ip1'), $r->solicitar('nadie@example.test', 'ip1'));
    igual(0, count($mensajes));
    igual(0, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
    foreach (glob($dir . '/solicitud-*.json') as $f) {
        $datos = json_decode(file_get_contents($f), true);
        igual(['email', 'creada', 'version'], array_keys($datos), 'la cola no persiste token ni clave_hash');
        cierto(is_string($datos['version']) && strlen($datos['version']) === 64);
    }
    $s->ahora += 5 * 60000;
    igual(2, $cola->procesar([$r, 'procesarSolicitud'])['procesadas']);
    igual(1, count($mensajes));
    igual(Base::fechaBD($s->ahora + Recuperacion::DURACION_TOKEN_MS), $bd->query('SELECT caduca FROM token')->fetchColumn());
    cierto(strpos($mensajes[0]['texto'], '60 minutos') !== false);
    igual(0, $cola->procesar([$r, 'procesarSolicitud'])['procesadas'], 'no duplica entregas');
});
prueba('cola caducada/corrupta, capacidad, excepción de worker y exclusión mutua', function () {
    [$dir, , , $s] = entornoCorreo();
    $cola = new ColaRecuperacion($dir, function () use ($s) { return $s->ahora; });
    $cola->agregar('persona@example.test');
    $lock = fopen($dir . '/worker.lock', 'c+b'); flock($lock, LOCK_EX);
    igual(0, $cola->procesar(function () { throw new Exception('no debe ejecutarse'); })['procesadas']);
    flock($lock, LOCK_UN); fclose($lock);
    $s->ahora += ColaRecuperacion::ESPERA_MAX_MS;
    igual(1, $cola->procesar(function () { throw new Exception('no debe ejecutarse'); })['descartadas']);
    file_put_contents($dir . '/solicitud-rota.json', '{roto');
    igual(1, $cola->procesar(function () { return true; })['descartadas']);
    $cola->agregar('persona@example.test');
    igual(1, $cola->procesar(function () { throw new Exception('fallo interno'); })['fallos']);
    for ($i = 0; $i < ColaRecuperacion::CAPACIDAD; $i++) { $cola->agregar('nadie@example.test'); }
    lanza(ErrorDeAlmacenamientoException::class, function () use ($cola) { $cola->agregar('nadie@example.test'); });
});
prueba('configuración: desactivada, URL HTTP, directorio público y modo desconocido fallan cerrado', function () {
    igual(null, ConfiguracionRecuperacion::crear([]));
    [$dir, $bd, $cfg] = entornoCorreo();
    foreach ([['url' => 'http://example.test/reset'], ['cola_dir' => realpath(__DIR__)], ['modo' => 'mail']] as $cambio) {
        lanza(RuntimeException::class, function () use ($cfg, $cambio, $bd) { ConfiguracionRecuperacion::crear(array_merge($cfg, $cambio), $bd); });
    }
});
resumen();
