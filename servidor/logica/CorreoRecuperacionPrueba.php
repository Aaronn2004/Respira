<?php
/** Artefactos privados y efímeros para pruebas; NO son registros de producción. */
final class CorreoRecuperacionPrueba {
    private $dir;
    public function __construct(string $dir) { $this->dir = $dir; }
    public function __invoke(string $para, string $asunto, string $texto, string $html = ''): bool {
        $f = @fopen($this->dir . '/mensaje-' . bin2hex(random_bytes(12)) . '.json', 'xb');
        if (!$f) { return false; }
        try {
            $ruta = stream_get_meta_data($f)['uri'];
            @chmod($ruta, 0600);
            $mensaje = json_encode(compact('para', 'asunto', 'texto', 'html'), JSON_THROW_ON_ERROR);
            return fwrite($f, $mensaje) === strlen($mensaje) && fflush($f);
        } finally { fclose($f); }
    }
}
