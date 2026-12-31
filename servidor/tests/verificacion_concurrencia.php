<?php
require_once __DIR__ . '/../logica/VerificacionCorreo.php';

function tokenVerificacion(string $texto): string {
    if (!preg_match('/#(U-[0-9]{5}\.[a-f0-9]{64})/', $texto, $m)) {
        throw new RuntimeException('Falta el enlace de verificación en el correo de prueba.');
    }
    return $m[1];
}

function comprobarConfirmacionConcurrente(PDO $bd, string $dsn, string $dir): void {
    $ahora = 1800000000000;
    $reloj = static fn() => $ahora;
    $u = (new Cuentas($bd, '', $reloj))->registrar('concurrente', 'concurrente@example.test', 'Validacion2026!', true);
    $token = null;
    $v = new VerificacionCorreo($bd, '', $dir, 'https://example.test/web',
        function ($para, $asunto, $texto) use (&$token): bool {
            $token = tokenVerificacion($texto);
            return true;
        }, $reloj);
    cierto($v->enviarInicial($u['id'], 'ip'));
    cierto($token !== null);
    $args = compact('dsn', 'dir', 'ahora', 'token') + ['accion' => 'verificar'];
    $trabajadores = [];
    try {
        $trabajadores[] = trabajadorAutenticacion($args + ['barrera' => 'UPDATE usuario']);
        [, $t1] = $trabajadores[0];
        igual('BLOQUEADO', trim(fgets($t1[1]) ?: 'sin barrera'));
        $trabajadores[] = trabajadorAutenticacion($args);
        [$p2, $t2] = $trabajadores[1];
        usleep(100000);
        cierto(proc_get_status($p2)['running'], 'la segunda confirmación espera');
        fwrite($t1[0], "liberar\n");
        igual('OK', trim(fgets($t1[1]) ?: 'sin resultado'));
        igual(DatosNoValidosException::class, trim(fgets($t2[1]) ?: 'sin resultado'));
        igual(null, (new Cuentas($bd))->usuarioPorId($u['id'])['correo_pendiente_desde']);
        $q = $bd->prepare('SELECT COUNT(*) FROM token WHERE usuario_id = ?');
        $q->execute([$u['id']]);
        igual(0, (int) $q->fetchColumn(), 'sin sesión ni enlace residual');
    } finally {
        foreach ($trabajadores as [$p, $tubos]) {
            foreach ($tubos as $tubo) { fclose($tubo); }
            if (proc_get_status($p)['running']) { proc_terminate($p); }
            proc_close($p);
        }
    }
}
