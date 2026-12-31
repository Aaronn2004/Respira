<?php
require_once __DIR__ . '/../logica/ConfiguracionRecuperacion.php';
require_once __DIR__ . '/../logica/VerificacionCorreo.php';

/** URL explícita. El fallback legado de alta de trabajadores no se usa aquí. */
function urlWebVerificacion(mixed $url, bool $prueba): ?string {
    if (!is_string($url) || !filter_var($url, FILTER_VALIDATE_URL)) {
        return null;
    }
    $partes = parse_url($url);
    if (isset($partes['user']) || isset($partes['pass']) || isset($partes['query']) || isset($partes['fragment'])) {
        return null;
    }
    if ($prueba) {
        if (!in_array($partes['scheme'], ['http', 'https'], true)
            || !in_array($partes['host'], ['127.0.0.1', 'localhost', '[::1]'], true)) {
            return null;
        }
    } elseif ($partes['scheme'] !== 'https') {
        return null;
    }
    return rtrim($url, '/');
}

function servicioVerificacion(array $cfg): VerificacionCorreo {
    $ruta = getenv('RESPIRA_ENLACES_LIMITES_DIR') ?: ($cfg['enlaces_limites_dir'] ?? '');
    try {
        $dir = ConfiguracionRecuperacion::directorioPrivado($ruta, __DIR__ . '/..');
    } catch (Throwable $e) {
        throw new ErrorDeAlmacenamientoException('Almacenamiento de verificación no disponible.');
    }
    $prueba = $cfg['pdo']->getAttribute(PDO::ATTR_DRIVER_NAME) === 'sqlite';
    $emisor = static function (string $para, string $asunto, string $texto, string $html) use ($cfg, $prueba): bool {
        if ($prueba) {
            $archivo = getenv('RESPIRA_CORREO_ARCHIVO') ?: '';
            try {
                $archivo = ConfiguracionRecuperacion::fueraDePublico($archivo, __DIR__ . '/..');
                if (!empty($_SERVER['DOCUMENT_ROOT'])) {
                    $archivo = ConfiguracionRecuperacion::fueraDePublico($archivo, $_SERVER['DOCUMENT_ROOT']);
                }
                if (!is_file($archivo)) {
                    return false;
                }
                $mensaje = "$para\n$asunto\n$texto\n$html\n";
                return @file_put_contents($archivo, $mensaje, FILE_APPEND | LOCK_EX) === strlen($mensaje);
            } catch (RuntimeException $e) {
                return false;
            }
        }
        return !empty($cfg['smtp']) && enviarSmtp($cfg['smtp'], $para, $asunto, $texto, $html);
    };
    return new VerificacionCorreo($cfg['pdo'], $cfg['prefijo'] ?? '', $dir,
        urlWebVerificacion($cfg['verificacion_url_web'] ?? null, $prueba), $emisor);
}

function atenderVerificacion(array $cfg, string $ruta, string $metodo, string $ip): void {
    if ($ruta !== '/verificaciones' && $ruta !== '/verificaciones/reenviar') {
        responder(404, ['error' => 'Ruta de verificación desconocida.']);
    }
    if ($metodo !== 'POST') {
        header('Allow: POST');
        responder(405, ['error' => 'Utiliza POST con un cuerpo JSON.']);
    }
    $c = cuerpo();
    try {
        if ($ruta === '/verificaciones') {
            if (!is_string($c['token'] ?? null) || $c['token'] === '') {
                throw new DatosNoValidosException('Falta el token de verificación.', 'token');
            }
            servicioVerificacion($cfg)->confirmar($c['token'], $ip);
            responder(200, ['ok' => true]);
        }
        foreach (['email', 'clave'] as $campo) {
            if (!is_string($c[$campo] ?? null) || $c[$campo] === '') {
                throw new DatosNoValidosException('Completa el correo y la contraseña.', $campo);
            }
        }
        servicioVerificacion($cfg)->reenviar($c['email'], $c['clave'], $ip);
        responder(202, ['estado' => 'solicitud_recibida']);
    } catch (ErrorDeAlmacenamientoException $e) {
        responder(503, ['error' => 'La verificación de correo no está disponible temporalmente.']);
    }
}
