<?php
require_once __DIR__ . '/Cuentas.php';
require_once __DIR__ . '/LimiteRecuperacion.php';
require_once __DIR__ . '/PlantillaCorreoRecuperacion.php';

/** Recuperación de cualquier rol, sin cambiar permisos ni abrir una sesión. */
final class Recuperacion extends Base {
    const DURACION_TOKEN_MS = self::HORA_MS;
    const MENSAJE = 'Si existe una cuenta con ese correo, recibirás instrucciones para recuperar la contraseña.';
    const TOKEN_INVALIDO = 'El enlace no es válido o ha caducado. Solicita uno nuevo.';
    private $limite;
    private $correo;
    private $url;
    private $programar;

    /** Dominio exclusivo del autorrestablecimiento; sin fallback al hash de enlaces de alta.
     * El token público conserva sus 32 bytes aleatorios y la tabla conserva su esquema.
     */
    public static function hashToken(string $token): string {
        return hash('sha256', "respira:recuperacion:v1\0" . $token);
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
        if ($this->programar !== null) {
            // Misma ruta para cualquier correo válido: no consulta si existe ni espera al SMTP.
            call_user_func($this->programar, $email);
        } else {
            $this->procesarSolicitud($email);
        }
        return ['mensaje' => self::MENSAJE];
    }

    /** Solo para el worker privado: la solicitud ya fue limitada al entrar en la cola.
     * Nunca exponer este método directamente como ruta HTTP.
     */
    public function procesarSolicitud(string $email): bool {
        if (strlen($email) > 120 || !Cuentas::esEmail($email)) {
            throw new DatosNoValidosException('Solicitud de recuperación no válida.');
        }
        $token = bin2hex(random_bytes(32));
        $hash = self::hashToken($token);
        $id = TransaccionAutenticacion::ejecutar($this->bd, function () use ($email, $hash) {
            $u = $this->fila("SELECT id FROM {$this->p}usuario WHERE email = ?"
                . TransaccionAutenticacion::bloqueo($this->bd), [$email]);
            if (!$u) {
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

    private function limitarToken(string $token, string $ip): string {
        $hash = self::hashToken($token);
        $this->limite->exigir([
            ['token-ip:' . $ip, 30, 15 * 60000],
            ['token-intentos:' . $hash, 10, 15 * 60000],
        ]);
        if (!preg_match('/^[a-f0-9]{64}$/D', $token)) {
            throw new DatosNoValidosException(self::TOKEN_INVALIDO, 'token');
        }
        return $hash;
    }

    private function buscarToken(string $hash, bool $bloquear = false): ?array {
        return $this->fila("SELECT usuario_id FROM {$this->p}token WHERE token_hash = ? AND tipo = 'recuperar' AND caduca > ?"
            . ($bloquear ? TransaccionAutenticacion::bloqueo($this->bd) : ''),
            [$hash, self::fechaBD($this->ahora())]);
    }

    public function validar(string $token, string $ip): array {
        $hash = $this->limitarToken($token, $ip);
        if (!$this->buscarToken($hash)) {
            throw new DatosNoValidosException(self::TOKEN_INVALIDO, 'token');
        }
        // No expone perfil ni consume el token. No garantiza que siga válido al enviarse el formulario.
        return ['valido' => true];
    }

    public function restablecer(string $token, string $clave, string $confirmacion, string $ip): array {
        $hash = $this->limitarToken($token, $ip);
        $enlace = $this->buscarToken($hash);
        if (!$enlace) {
            throw new DatosNoValidosException(self::TOKEN_INVALIDO, 'token');
        }
        return TransaccionAutenticacion::ejecutar($this->bd, function () use ($hash, $enlace, $clave, $confirmacion) {
            // Siempre usuario -> token. Lecturas FOR UPDATE actuales, incluso en REPEATABLE READ.
            $u = $this->fila("SELECT * FROM {$this->p}usuario WHERE id = ?"
                . TransaccionAutenticacion::bloqueo($this->bd), [$enlace['usuario_id']]);
            if (!$u || !$this->buscarToken($hash, true)) {
                throw new DatosNoValidosException(self::TOKEN_INVALIDO, 'token');
            }
            $errores = [];
            $error = Cuentas::errorClave($u['rol'], $clave, $u['email']);
            if ($error) {
                $errores['clave'] = $error;
            }
            if ($clave !== $confirmacion) {
                $errores['confirmacion'] = 'Las contraseñas no coinciden.';
            }
            if ($errores) {
                throw new ErroresDeCamposException($errores);
            }
            $this->ejecutar("UPDATE {$this->p}usuario SET clave_hash = ? WHERE id = ?",
                [password_hash($clave, PASSWORD_DEFAULT), $u['id']]);
            // Consume este enlace, los demás enlaces y todas las sesiones anteriores, atómicamente.
            $this->ejecutar("DELETE FROM {$this->p}token WHERE usuario_id = ?", [$u['id']]);
            return ['ok' => true];
        });
    }
}
