<?php
// Solo proceso CLI hijo. Entrada sensible por stdin, nunca por argumentos ni stdout.
require_once __DIR__ . '/../logica/Recuperacion.php';
require_once __DIR__ . '/../logica/VerificacionCorreo.php';
if (PHP_SAPI !== 'cli') { http_response_code(404); exit; }
final class PDOConBarrera extends PDO {
    public $barrera = '';
    public function prepare(string $query, array $options = []): PDOStatement|false {
        if ($this->barrera !== '' && strpos($query, $this->barrera) === 0) {
            $this->barrera = '';
            echo "BLOQUEADO\n";
            flush();
            fgets(STDIN);
        }
        return parent::prepare($query, $options);
    }
}
try {
    $d = json_decode(fgets(STDIN), true, 512, JSON_THROW_ON_ERROR);
    if (strpos($d['dsn'], 'sqlite:') === 0) {
        $bd = new PDOConBarrera($d['dsn']);
        $bd->exec('PRAGMA foreign_keys = ON');
        $bd->exec('PRAGMA busy_timeout = 5000');
    } else {
        require_once __DIR__ . '/mariadb_entorno.php';
        if ($d['dsn'] !== dsnMariaDBPrueba()) { throw new RuntimeException('DSN no autorizado'); }
        $bd = new PDOConBarrera($d['dsn'], 'root', 'SoloPruebas2026!');
        comprobarMariaDBPrueba($bd);
    }
    $bd->barrera = $d['barrera'] ?? '';
    $reloj = function () use ($d) { return $d['ahora']; };
    $r = new Recuperacion($bd, new LimiteRecuperacion($d['dir'] . '/limites.json', $reloj),
        function () { return false; }, 'https://respira.example.test/restablecer', '', $reloj);
    $c = new Cuentas($bd, '', $reloj);
    echo "LISTO\n";
    flush();
    fgets(STDIN);
    echo "EJECUTANDO\n";
    flush();
    if ($d['accion'] === 'login') {
        $c->iniciarSesion('persona@example.test', 'Anterior2026!', 'app');
    } elseif ($d['accion'] === 'alta') {
        $c->usarEnlace($d['token'], 'NuevaSegura2027!');
    } elseif ($d['accion'] === 'verificar') {
        $v = new VerificacionCorreo($bd, '', $d['dir'], null, static fn() => false, $reloj);
        $v->confirmar($d['token'], 'ip-concurrencia');
    } else {
        $r->restablecer($d['token'], 'NuevaSegura2027!', 'NuevaSegura2027!', 'ip-concurrencia');
    }
    echo "OK\n";
} catch (Throwable $e) {
    echo get_class($e) . "\n";
}
