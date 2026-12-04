<?php
/** Adaptador PHPMailer: una instancia por envío; sin mail(), logs ni fallback sin TLS. */
final class CorreoRecuperacionSmtp {
    private $config;
    private $fabrica;

    public function __construct(array $config, ?callable $fabrica = null) {
        foreach (['host', 'usuario', 'clave', 'remitente', 'nombre'] as $k) {
            if (!isset($config[$k]) || !is_string($config[$k]) || trim($config[$k]) === '') {
                throw new InvalidArgumentException('Configuración SMTP incompleta.');
            }
        }
        if (!preg_match('/^[a-z0-9.-]+$/iD', $config['host'])
            || !in_array([$config['puerto'] ?? 0, $config['cifrado'] ?? ''], [[587, 'starttls'], [465, 'smtps']], true)
            || !filter_var($config['usuario'], FILTER_VALIDATE_EMAIL)
            || !filter_var($config['remitente'], FILTER_VALIDATE_EMAIL)
            || $config['usuario'] !== $config['remitente']
            || preg_match('/[\r\n]/', $config['nombre'])) {
            throw new InvalidArgumentException('Configuración SMTP no válida: requiere TLS y remitente autenticado.');
        }
        $tiempo = $config['timeout'] ?? 10;
        if (!is_int($tiempo) || $tiempo < 1 || $tiempo > 30) {
            throw new InvalidArgumentException('Timeout SMTP no válido.');
        }
        $config['timeout'] = $tiempo;
        $this->config = $config;
        $this->fabrica = $fabrica ?? function () {
            require_once __DIR__ . '/../vendor/autoload.php';
            return new \PHPMailer\PHPMailer\PHPMailer(true);
        };
    }

    public function __invoke(string $para, string $asunto, string $texto, string $html = ''): bool {
        $mail = null;
        try {
            $mail = call_user_func($this->fabrica);
            $mail->isSMTP();
            $mail->Host = $this->config['host'];
            $mail->Port = $this->config['puerto'];
            $mail->SMTPAuth = true;
            $mail->SMTPSecure = $this->config['cifrado'] === 'smtps' ? 'ssl' : 'tls';
            $mail->SMTPAutoTLS = true;
            $mail->Username = $this->config['usuario'];
            $mail->Password = $this->config['clave'];
            $mail->Timeout = $this->config['timeout'];
            $mail->getSMTPInstance()->Timelimit = $this->config['timeout'];
            $mail->SMTPDebug = 0;
            $mail->Debugoutput = static function () {};
            $mail->SMTPOptions = ['ssl' => ['verify_peer' => true, 'verify_peer_name' => true, 'allow_self_signed' => false]];
            $mail->CharSet = 'UTF-8';
            $mail->setFrom($this->config['remitente'], $this->config['nombre']);
            $mail->addAddress($para);
            $mail->Subject = $asunto;
            $mail->isHTML($html !== '');
            $mail->Body = $html !== '' ? $html : $texto;
            $mail->AltBody = $html !== '' ? $texto : '';
            return $mail->send();
        } catch (Throwable $e) {
            // ErrorInfo/excepciones SMTP pueden contener datos sensibles: nunca registrar.
            return false;
        } finally {
            if ($mail !== null) {
                try { $mail->smtpClose(); } catch (Throwable $e) { /* Sin datos de transporte en logs. */ }
            }
        }
    }
}
