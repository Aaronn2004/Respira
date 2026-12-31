<?php
require_once __DIR__ . '/Base.php';
require_once __DIR__ . '/TransaccionAutenticacion.php';

/** Consumidor único. El propósito lo fija el servicio del servidor, nunca el cuerpo HTTP. */
final class Restablecimiento extends Base {
    const ALTA = 'alta';
    const RECUPERACION = 'recuperacion';
    const INVALIDO = 'El enlace no es válido o ha caducado. Solicita uno nuevo.';

    public static function hashToken(string $token, string $proposito): string {
        if (!in_array($proposito, [self::ALTA, self::RECUPERACION], true)) {
            throw new LogicException('Propósito interno no válido.');
        }
        return hash('sha256', 'respira:' . $proposito . ":v1\0" . $token);
    }

    /** Resultado interno; las rutas nuevas no deben publicar estos datos del usuario. */
    public function consultar(string $token, string $proposito): array {
        $hashes = [self::hashToken($token, $proposito)];
        if (!preg_match('/^[a-f0-9]{64}$/D', $token)) { return ['estado' => 'no_valido']; }
        // Compatibilidad acotada: solo alta admite el hash histórico y solo para trabajadores.
        if ($proposito === self::ALTA) { $hashes[] = hash('sha256', $token); }
        foreach ($hashes as $hash) {
            $f = $this->fila("SELECT t.token_hash, t.caduca, u.id, u.nombre, u.email, u.rol
                FROM {$this->p}token t JOIN {$this->p}usuario u ON u.id = t.usuario_id
                WHERE t.token_hash = ? AND t.tipo = 'recuperar'", [$hash]);
            if ($f && ($proposito !== self::ALTA || $f['rol'] === 'trabajador')) {
                $f['estado'] = self::msDeFechaBD($f['caduca']) <= $this->ahora() ? 'caducado' : 'valido';
                return $f;
            }
        }
        return ['estado' => 'no_valido'];
    }

    private function exigirValido(array $f, string $proposito): void {
        if ($f['estado'] === 'valido') { return; }
        if ($proposito === self::RECUPERACION) {
            throw new DatosNoValidosException(self::INVALIDO, 'token');
        }
        if ($f['estado'] === 'caducado') {
            throw new ConflictoException('El enlace ha caducado. Pide a administración una contraseña nueva.');
        }
        throw new NoEncontradoException('Este enlace no es válido. Puede que ya se haya usado.');
    }

    public function validar(string $token, string $proposito): array {
        $this->exigirValido($this->consultar($token, $proposito), $proposito);
        return ['valido' => true];
    }

    /** Nunca abre una sesión. El resultado interno permite conservar la respuesta legada. */
    public function consumir(string $token, string $proposito, string $clave, ?string $confirmacion = null): array {
        $f = $this->consultar($token, $proposito);
        $this->exigirValido($f, $proposito);
        return TransaccionAutenticacion::ejecutar($this->bd, function () use ($f, $proposito, $clave, $confirmacion) {
            // Todas las operaciones de autenticación siguen usuario -> token.
            $u = $this->fila("SELECT * FROM {$this->p}usuario WHERE id = ?"
                . TransaccionAutenticacion::bloqueo($this->bd), [$f['id']]);
            $t = $this->fila("SELECT caduca FROM {$this->p}token WHERE token_hash = ? AND usuario_id = ? AND tipo = 'recuperar'"
                . TransaccionAutenticacion::bloqueo($this->bd), [$f['token_hash'], $f['id']]);
            $estado = !$u || !$t || ($proposito === self::ALTA && $u['rol'] !== 'trabajador')
                ? 'no_valido' : (self::msDeFechaBD($t['caduca']) <= $this->ahora() ? 'caducado' : 'valido');
            $this->exigirValido(['estado' => $estado], $proposito);
            $error = Cuentas::errorClave($clave, $u['email']);
            if ($proposito === self::ALTA) {
                if (!$error && password_verify($clave, $u['clave_hash'])) {
                    $error = 'Elige una contraseña distinta de la que te dieron.';
                }
                if ($error) { throw new DatosNoValidosException($error, 'clave'); }
            } else {
                $errores = $error ? ['clave' => $error] : [];
                if ($clave !== $confirmacion) { $errores['confirmacion'] = 'Las contraseñas no coinciden.'; }
                if ($errores) { throw new ErroresDeCamposException($errores); }
            }
            $this->ejecutar("UPDATE {$this->p}usuario SET clave_hash = ? WHERE id = ?",
                [password_hash($clave, PASSWORD_DEFAULT), $u['id']]);
            // Una contraseña nueva no confirma el correo ni cambia la vigencia de su enlace.
            $this->ejecutar("DELETE FROM {$this->p}token WHERE usuario_id = ? AND tipo IN ('app', 'web', 'recuperar')", [$u['id']]);
            return ['email' => $u['email']];
        });
    }
}
