<?php
require_once __DIR__ . '/Base.php';
/** Cola pequeña de solicitudes (NO de tokens). Un solo host, almacenamiento privado.
 * Entrega como máximo una vez: un crash puede perder una solicitud, nunca reenviarla indefinidamente.
 */
final class ColaRecuperacion {
    const CAPACIDAD = 200;
    const ESPERA_MAX_MS = 15 * 60000;
    private $dir;
    private $reloj;
    public function __construct(string $dir, ?callable $reloj = null) {
        $this->dir = $dir;
        $this->reloj = $reloj ?? function () { return (int) round(microtime(true) * 1000); };
    }
    private function conBloqueo(callable $fn) {
        $f = @fopen($this->dir . '/cola.lock', 'c+b');
        if (!$f) { throw new ErrorDeAlmacenamientoException('Cola no disponible.'); }
        try {
            @chmod($this->dir . '/cola.lock', 0600);
            if (!flock($f, LOCK_EX)) { throw new ErrorDeAlmacenamientoException('Cola no disponible.'); }
            return $fn();
        } finally { flock($f, LOCK_UN); fclose($f); }
    }
    public function agregar(string $email, ?string $version = null): void {
        $this->conBloqueo(function () use ($email, $version) {
            $archivos = glob($this->dir . '/solicitud-*.json');
            if ($archivos === false || count($archivos) >= self::CAPACIDAD) {
                throw new ErrorDeAlmacenamientoException('Cola no disponible.');
            }
            $ruta = $this->dir . '/solicitud-' . bin2hex(random_bytes(16)) . '.json';
            $f = @fopen($ruta, 'xb');
            if (!$f) { throw new ErrorDeAlmacenamientoException('Cola no disponible.'); }
            try {
                @chmod($ruta, 0600);
                $json = json_encode(['email' => $email, 'creada' => call_user_func($this->reloj), 'version' => $version], JSON_THROW_ON_ERROR);
                if (fwrite($f, $json) !== strlen($json) || !fflush($f)) {
                    throw new ErrorDeAlmacenamientoException('Cola no disponible.');
                }
            } finally { fclose($f); }
        });
    }
    private function retirar(): ?array {
        return $this->conBloqueo(function () {
            $archivos = glob($this->dir . '/solicitud-*.json');
            if (!$archivos) { return null; }
            usort($archivos, function ($a, $b) { return filemtime($a) <=> filemtime($b); });
            $ruta = $archivos[0];
            $datos = json_decode(file_get_contents($ruta, false, null, 0, 2048), true);
            // Retirar ANTES de enviar: un worker interrumpido no repite un mensaje aceptado por SMTP.
            if (!unlink($ruta)) { throw new ErrorDeAlmacenamientoException('Cola no disponible.'); }
            return is_array($datos) ? $datos : [];
        });
    }
    public function procesar(callable $enviar, int $maximo = 10): array {
        $f = @fopen($this->dir . '/worker.lock', 'c+b');
        if (!$f) { throw new ErrorDeAlmacenamientoException('Worker no disponible.'); }
        $resumen = ['procesadas' => 0, 'fallos' => 0, 'descartadas' => 0];
        try {
            @chmod($this->dir . '/worker.lock', 0600);
            if (!flock($f, LOCK_EX | LOCK_NB)) { return $resumen; }
            for ($i = 0; $i < min(20, max(0, $maximo)); $i++) {
                $datos = $this->retirar();
                if ($datos === null) { break; }
                $ahora = call_user_func($this->reloj);
                if (!isset($datos['email'], $datos['creada']) || !is_string($datos['email'])
                    || !array_key_exists('version', $datos)
                    || ($datos['version'] !== null && (!is_string($datos['version']) || !preg_match('/^[a-f0-9]{64}$/D', $datos['version'])))
                    || !is_int($datos['creada']) || $datos['creada'] > $ahora
                    || $datos['creada'] + self::ESPERA_MAX_MS <= $ahora) {
                    $resumen['descartadas']++;
                    continue;
                }
                try {
                    if ($enviar($datos['email'], $datos['version']) !== true) { $resumen['fallos']++; }
                } catch (Throwable $e) { $resumen['fallos']++; }
                $resumen['procesadas']++;
            }
            return $resumen;
        } finally { flock($f, LOCK_UN); fclose($f); }
    }
}
