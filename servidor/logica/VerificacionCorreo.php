<?php
require_once __DIR__ . '/Cuentas.php';
require_once __DIR__ . '/LimiteRecuperacion.php';
require_once __DIR__ . '/PlantillaCorreoVerificacion.php';

final class VerificacionCorreo extends Base {
    private LimiteRecuperacion $limite;
    private string $directorio;
    private ?string $urlWeb;
    private $correo;

    public function __construct(PDO $bd, string $prefijo, string $directorio, ?string $urlWeb,
        callable $correo, ?callable $reloj = null) {
        parent::__construct($bd, $prefijo, $reloj);
        $this->limite = new LimiteRecuperacion($directorio . '/verificacion-limites.json', $reloj);
        $this->directorio = $directorio;
        $this->urlWeb = $urlWeb;
        $this->correo = $correo;
    }

    public function enviarInicial(string $id, string $ip): bool {
        try {
            $this->limite->exigir([['alta-ip:' . $ip, 12, 15 * 60000]]);
            return $this->enviar($id);
        } catch (DemasiadasException $e) {
            return false;
        }
    }

    /** La respuesta HTTP es neutra incluso si la cuenta está confirmada o el envío falla. */
    public function reenviar(string $email, string $clave, string $ip): void {
        $this->limite->exigir([['reenviar-ip:' . $ip, 12, 15 * 60000]]);
        $email = strtolower(trim($email));
        if (strlen($email) > 120 || !Cuentas::esEmail($email) || $clave === '' || strlen($clave) > 72
            || str_contains($clave, "\0")) {
            return;
        }
        $u = $this->fila("SELECT * FROM {$this->p}usuario WHERE email = ?", [$email]);
        // Hash de relleno para hacer también la comprobación cuando no existe la cuenta.
        $hash = $u['clave_hash'] ?? '$2y$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy';
        if (!password_verify($clave, $hash) || !$u || !self::pendiente($u)) {
            return;
        }
        $this->enviar($u['id'], $u);
    }

    private static function pendiente(?array $u): bool {
        return $u !== null && $u['rol'] === 'vecino' && $u['correo_pendiente_desde'] !== null;
    }

    private function bloquearUsuario(string $id): ?array {
        return $this->fila("SELECT * FROM {$this->p}usuario WHERE id = ?" . TransaccionAutenticacion::bloqueo($this->bd), [$id]);
    }

    private static function hashEnlace(string $token, array $u): string {
        return hash('sha256', "respira:verificar:v1\0" . $u['email'] . "\0" . $u['correo_pendiente_desde'] . "\0" . $token);
    }

    private function enviar(string $id, ?array $autenticado = null): bool {
        if ($this->urlWeb === null) {
            return false;
        }
        // Bloqueo de envío de corta espera, separado del bloqueo SQL. Número acotado de archivos.
        $ruta = $this->directorio . '/verificacion-envio-' . substr(hash('sha256', $id), 0, 3) . '.lock';
        $cerrojo = @fopen($ruta, 'c+b');
        if (!$cerrojo) {
            throw new ErrorDeAlmacenamientoException('Almacenamiento de verificación no disponible.');
        }
        try {
            if (!flock($cerrojo, LOCK_EX | LOCK_NB)) {
                return false;
            }
            @chmod($ruta, 0600);
            return $this->emitir($id, $autenticado);
        } finally {
            fclose($cerrojo);
        }
    }

    private function emitir(string $id, ?array $autenticado): bool {
        try {
            $this->limite->exigir([
                ['envio-minuto:' . $id, 1, 60000],
                ['envio-hora:' . $id, 5, self::HORA_MS],
            ]);
        } catch (DemasiadasException $e) {
            return false;
        }
        $token = $id . '.' . bin2hex(random_bytes(32));
        $emision = TransaccionAutenticacion::ejecutar($this->bd, function () use ($id, $token, $autenticado) {
            $u = $this->bloquearUsuario($id);
            if (!self::pendiente($u) || ($autenticado !== null
                && ($u['email'] !== $autenticado['email'] || $u['clave_hash'] !== $autenticado['clave_hash']
                    || $u['correo_pendiente_desde'] !== $autenticado['correo_pendiente_desde']))) {
                return null;
            }
            $ahora = $this->ahora();
            $hash = self::hashEnlace($token, $u);
            $this->ejecutar("DELETE FROM {$this->p}token WHERE usuario_id = ? AND tipo = 'verificar' AND caduca <= ?",
                [$id, self::fechaBD($ahora)]);
            $this->ejecutar("INSERT INTO {$this->p}token (token_hash, usuario_id, tipo, caduca) VALUES (?, ?, 'verificar', ?)",
                [$hash, $id, self::fechaBD($ahora + self::DIA_MS)]);
            return [$hash, $u['email']];
        });
        if ($emision === null) {
            return false;
        }
        [$hash, $email] = $emision;
        $mensaje = PlantillaCorreoVerificacion::crear($this->urlWeb . '/verificar.html#' . $token);
        $enviado = false;
        try {
            $enviado = ($this->correo)($email, $mensaje['asunto'], $mensaje['texto'], $mensaje['html']) === true;
        } catch (Throwable $e) {
            error_log('[Respira] Fallo de transporte de verificación (' . get_class($e) . ')');
        } finally {
            // Un fallo no invalida los enlaces anteriores. Una confirmación en paralelo
            // puede haber borrado todos los enlaces; aquí nunca se vuelve a crear ninguno.
            TransaccionAutenticacion::ejecutar($this->bd, function () use ($id, $hash, $enviado) {
                $this->bloquearUsuario($id);
                $comparador = $enviado ? '<>' : '=';
                $this->ejecutar("DELETE FROM {$this->p}token WHERE usuario_id = ? AND tipo = 'verificar'
                    AND token_hash $comparador ?", [$id, $hash]);
            });
        }
        return $enviado;
    }

    public function confirmar(string $token, string $ip): void {
        $this->limite->exigir([['confirmar-ip:' . $ip, 30, 15 * 60000]]);
        if (!preg_match('/\A(U-[0-9]{5})\.[0-9a-f]{64}\z/', $token, $partes)) {
            throw new DatosNoValidosException('El enlace de verificación no es válido.', 'token');
        }
        TransaccionAutenticacion::ejecutar($this->bd, function () use ($token, $partes) {
            $id = $partes[1];
            $u = $this->bloquearUsuario($id);
            if (!self::pendiente($u) || !$this->fila("SELECT token_hash FROM {$this->p}token
                WHERE token_hash = ? AND usuario_id = ? AND tipo = 'verificar' AND caduca > ?",
                [self::hashEnlace($token, $u), $id, self::fechaBD($this->ahora())])) {
                throw new DatosNoValidosException('El enlace de verificación no es válido o ha caducado.', 'token');
            }
            $this->ejecutar("UPDATE {$this->p}usuario SET correo_pendiente_desde = NULL WHERE id = ?", [$id]);
            $this->ejecutar("DELETE FROM {$this->p}token WHERE usuario_id = ? AND tipo = 'verificar'", [$id]);
        });
    }
}
