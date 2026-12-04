<?php
require_once __DIR__ . '/Base.php';

/** Ventana deslizante compartida por procesos de UN servidor, sin migración SQL.
 * Archivo privado fuera del document root. Un fallo de almacenamiento cierra el acceso.
 * No guarda IP, correo ni token en claro. No sirve como limitador distribuido.
 */
final class LimiteRecuperacion {
    private $archivo;
    private $reloj;

    public function __construct(string $archivo, ?callable $reloj = null) {
        $this->archivo = $archivo;
        $this->reloj = $reloj ?? function () { return (int) round(microtime(true) * 1000); };
    }

    /** reglas: [clave privada, máximo de intentos, ventana en milisegundos]. */
    public function exigir(array $reglas): void {
        // El bloqueo vive separado: un estado vacío/corrupto nunca reinicia los contadores.
        $cerrojo = @fopen($this->archivo . '.lock', 'c+b');
        if (!$cerrojo) {
            throw new ErrorDeAlmacenamientoException('Limitador de recuperación no disponible.');
        }
        $f = null;
        try {
            if (!flock($cerrojo, LOCK_EX)) {
                throw new ErrorDeAlmacenamientoException('Limitador de recuperación no disponible.');
            }
            @chmod($this->archivo . '.lock', 0600);
            clearstatcache(true, $this->archivo);
            $existe = file_exists($this->archivo);
            $f = @fopen($this->archivo, 'c+b');
            if (!$f || fstat($f)['size'] > 8 * 1024 * 1024) {
                throw new ErrorDeAlmacenamientoException('Estado del limitador no disponible.');
            }
            @chmod($this->archivo, 0600);
            $texto = stream_get_contents($f);
            $estado = !$existe ? ['sal' => bin2hex(random_bytes(32)), 'entradas' => []]
                : json_decode($texto, true);
            if (!is_array($estado) || !isset($estado['sal'], $estado['entradas'])
                || !is_array($estado['entradas'])) {
                throw new ErrorDeAlmacenamientoException('Estado del limitador no válido.');
            }
            $ahora = (int) call_user_func($this->reloj);
            foreach ($estado['entradas'] as $k => $entrada) {
                if ($entrada['vence'] <= $ahora) {
                    unset($estado['entradas'][$k]);
                }
            }
            $denegado = false;
            foreach ($reglas as [$clave, $maximo, $ventana]) {
                $k = hash_hmac('sha256', $clave, $estado['sal']);
                $intentos = array_values(array_filter($estado['entradas'][$k]['intentos'] ?? [],
                    function ($t) use ($ahora, $ventana) { return $t > $ahora - $ventana; }));
                if (count($intentos) >= $maximo) {
                    $denegado = true;
                } else {
                    $intentos[] = $ahora;
                }
                $estado['entradas'][$k] = ['intentos' => $intentos, 'vence' => end($intentos) + $ventana];
            }
            // Capacidad acotada; no expulsar claves activas permitiría eludir el límite.
            if (count($estado['entradas']) > 10000) {
                throw new DemasiadasException('Demasiadas solicitudes. Inténtalo más tarde.');
            }
            $salida = json_encode($estado, JSON_THROW_ON_ERROR);
            rewind($f);
            if (fwrite($f, $salida) !== strlen($salida) || !ftruncate($f, strlen($salida)) || !fflush($f)) {
                throw new ErrorDeAlmacenamientoException('No se pudo guardar el limitador.');
            }
            if ($denegado) {
                throw new DemasiadasException('Demasiadas solicitudes. Inténtalo más tarde.');
            }
        } finally {
            if (is_resource($f)) { fclose($f); }
            flock($cerrojo, LOCK_UN);
            fclose($cerrojo);
        }
    }
}
