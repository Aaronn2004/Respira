<?php
require_once __DIR__ . '/Cuentas.php';
require_once __DIR__ . '/LimiteRecuperacion.php';
require_once __DIR__ . '/PlantillaCorreoRecuperacion.php';

/** Recuperación de cualquier rol, sin cambiar permisos ni abrir una sesión. */
final class Recuperacion extends Base {
    const DURACION_TOKEN_MS = self::HORA_MS;
    const MENSAJE = 'Si existe una cuenta con ese correo, recibirás instrucciones para recuperar la contraseña.';
    const TOKEN_INVALIDO = Restablecimiento::INVALIDO;
    private $limite;
    private $correo;
    private $url;
    private $programar;

    /** Dominio exclusivo del autorrestablecimiento; sin fallback al hash de enlaces de alta.
     * El token público conserva sus 32 bytes aleatorios y la tabla conserva su esquema.
     */
    public static function hashToken(string $token): string {
        return Restablecimiento::hashToken($token, Restablecimiento::RECUPERACION);
    }

    /** correo(para, asunto, texto, html): bool. Los emisores de tres argumentos siguen siendo válidos. */
    public function __construct(PDO $bd, LimiteRecuperacion $limite, callable $correo,
        string $url, string $prefijo = '', ?callable $reloj = null, ?callable $programar = null) {
        parent::__construct($bd, $prefijo, $reloj);
        $u = parse_url($url);
        $local = isset($u['host']) && in_array($u['host'], ['127.0.0.1', 'localhost', '[::1]'], true);
        if (!$u || empty($u['host']) || isset($u['user']) || isset($u['pass'])
            || isset($u['query']) || isset($u['fragment'])
            || (($u['scheme'] ?? '') !== 'https' && !(($u['scheme'] ?? '') === 'http' && $local))
            || preg_match('/[\x00-\x20\x7f]/', $url)) {
            throw new InvalidArgumentException('URL de recuperación no válida.');
        }
        $this->limite = $limite;
        $this->correo = $correo;
        $this->url = $url;
        $this->programar = $programar;
    }

    public function solicitar(string $email, string $ip): array {
        $email = strtolower(trim($email));
        $this->limite->exigir([
            ['solicitud-ip:' . $ip, 10, 15 * 60000],
            ['solicitud-email:' . $email, 3, self::HORA_MS],
        ]);
        if (strlen($email) > 120 || !Cuentas::esEmail($email)) {
            throw new DatosNoValidosException('Escribe un correo válido de hasta 120 caracteres.', 'email');
        }
        // Misma consulta para cualquier correo válido; no emite tokens ni conecta a SMTP.
        // La huella privada permite descartar trabajo anterior a un cambio de contraseña.
        $u = $this->fila("SELECT id, clave_hash FROM {$this->p}usuario WHERE email = ?", [$email]);
        $version = $u ? self::versionClave($u) : hash('sha256', random_bytes(32));
        if ($this->programar !== null) {
            call_user_func($this->programar, $email, $version);
        } else {
            $this->procesarSolicitud($email, $version);
        }
        return ['mensaje' => self::MENSAJE];
    }

    /** Solo para el worker privado: la solicitud ya fue limitada al entrar en la cola.
     * Nunca exponer este método directamente como ruta HTTP.
     */
    private static function versionClave(array $u): string {
        return hash('sha256', $u['id'] . "\0" . $u['clave_hash']);
    }

    public function procesarSolicitud(string $email, ?string $version = null): bool {
        if (strlen($email) > 120 || !Cuentas::esEmail($email)) {
            throw new DatosNoValidosException('Solicitud de recuperación no válida.');
        }
        // Trabajos históricos sin versión: no pueden certificar vigencia; no emitir un enlace.
        if ($version === null || !preg_match('/^[a-f0-9]{64}$/D', $version)) { return true; }
        $token = bin2hex(random_bytes(32));
        $hash = self::hashToken($token);
        $id = TransaccionAutenticacion::ejecutar($this->bd, function () use ($email, $hash, $version) {
            $u = $this->fila("SELECT id, clave_hash FROM {$this->p}usuario WHERE email = ?"
                . TransaccionAutenticacion::bloqueo($this->bd), [$email]);
            if (!$u || !hash_equals(self::versionClave($u), $version)) {
                return null;
            }
            $this->ejecutar("DELETE FROM {$this->p}token WHERE usuario_id = ? AND tipo = 'recuperar' AND caduca <= ?",
                [$u['id'], self::fechaBD($this->ahora())]);
            $this->ejecutar("INSERT INTO {$this->p}token (token_hash, usuario_id, tipo, caduca) VALUES (?, ?, 'recuperar', ?)",
                [$hash, $u['id'], self::fechaBD($this->ahora() + self::DURACION_TOKEN_MS)]);
            return $u['id'];
        });
        if ($id !== null) {
            // Fragmento: no llega a access logs ni Referer. La futura web enviará el token por POST.
            $mensaje = PlantillaCorreoRecuperacion::crear($this->url . '#token=' . $token, self::DURACION_TOKEN_MS);
            try {
                $enviado = call_user_func($this->correo, $email, $mensaje['asunto'], $mensaje['texto'], $mensaje['html']) === true;
            } catch (Throwable $e) {
                // El error del transporte podría contener el enlace: no se registra.
                $enviado = false;
            }
            if (!$enviado) {
                $this->ejecutar("DELETE FROM {$this->p}token WHERE token_hash = ? AND tipo = 'recuperar'", [$hash]);
            }
            return $enviado;
        }
        return true;
    }

    private function limitarToken(string $token, string $ip): void {
        $hash = self::hashToken($token);
        $this->limite->exigir([
            ['token-ip:' . $ip, 30, 15 * 60000],
            ['token-intentos:' . $hash, 10, 15 * 60000],
        ]);
    }

    public function validar(string $token, string $ip): array {
        $this->limitarToken($token, $ip);
        return (new Restablecimiento($this->bd, $this->p, $this->reloj))->validar($token, Restablecimiento::RECUPERACION);
    }

    public function restablecer(string $token, string $clave, string $confirmacion, string $ip): array {
        $this->limitarToken($token, $ip);
        (new Restablecimiento($this->bd, $this->p, $this->reloj))
            ->consumir($token, Restablecimiento::RECUPERACION, $clave, $confirmacion);
        return ['ok' => true];
    }
}
