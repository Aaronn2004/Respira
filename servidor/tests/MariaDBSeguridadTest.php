<?php
require_once __DIR__ . '/../logica/Recuperacion.php';
require_once __DIR__ . '/mariadb_entorno.php';
require_once __DIR__ . '/bd_prueba.php';
require_once __DIR__ . '/proceso_prueba.php';
require_once __DIR__ . '/mini_test.php';
if (PHP_SAPI !== 'cli' || !getenv('RESPIRA_MARIADB_DSN')) {
    echo "NO EJECUTADO: usar el runner mariadb_aislada.ps1; no conectar a bases existentes.\n"; exit(2);
}
define('PRUEBA_MARIADB', true);
$dsn = dsnMariaDBPrueba();
preg_match('/;dbname=(respira_qa_[a-f0-9]{16});/', $dsn, $m);
$nombreBD = $m[1];
$adminQA = new PDO(str_replace(';dbname=' . $nombreBD, '', $dsn), 'root', 'SoloPruebas2026!');
comprobarMariaDBPrueba($adminQA);
// CREATE sin IF NOT EXISTS: nunca reutiliza ni vacía una base preexistente.
$adminQA->exec("CREATE DATABASE `$nombreBD` CHARACTER SET utf8mb4");
register_shutdown_function(function () use ($adminQA, $nombreBD) { $adminQA->exec("DROP DATABASE `$nombreBD`"); });
$maria = new PDO($dsn, 'root', 'SoloPruebas2026!'); comprobarMariaDBPrueba($maria);
echo 'Motor local: ' . $maria->query('SELECT VERSION()')->fetchColumn() . "\n";
// Solo CREATE de tablas de fixtures; no ejecuta el script esquema.sql ni ninguna migración.
$esquema = file_get_contents(__DIR__ . '/../bd/esquema.sql');
preg_match_all('/CREATE TABLE (\w+) \((.*?)\) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;/s', $esquema, $tablas, PREG_SET_ORDER);
$maria->exec('SET FOREIGN_KEY_CHECKS=0');
foreach ($tablas as $tabla) { $maria->exec($tabla[0]); }
$maria->exec('SET FOREIGN_KEY_CHECKS=1');
prueba('tablas de fixture reales InnoDB y aislamiento REPEATABLE-READ', function () use ($maria) {
    igual(['InnoDB'], $maria->query('SELECT DISTINCT ENGINE FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()')->fetchAll(PDO::FETCH_COLUMN));
    igual('REPEATABLE-READ', $maria->query('SELECT @@tx_isolation')->fetchColumn());
});
function escenarioRecuperacion(string $rol = 'vecino'): array {
    global $maria;
    $maria->exec('DELETE FROM token'); $maria->exec('DELETE FROM usuario');
    crearUsuario($maria, 'U-10001', $rol, 'persona@example.test', 'Anterior2026!');
    $dir = directorioRecuperacionPrueba();
    $s = (object) ['ahora' => 1800000000000, 'mensajes' => []];
    $reloj = function () use ($s) { return $s->ahora; };
    $r = new Recuperacion($maria, new LimiteRecuperacion($dir . '/limites.json', $reloj),
        function ($para, $asunto, $texto) use ($s) { $s->mensajes[] = $texto; return true; },
        'https://example.test/reset', '', $reloj);
    return [$maria, $r, $s, new Cuentas($maria, '', $reloj), $dir];
}
function tokenDeMensaje(object $s, int $i = 0): string {
    if (!preg_match('/#token=([a-f0-9]{64})/', $s->mensajes[$i], $m)) { throw new Exception('Sin mensaje'); }
    return $m[1];
}
require __DIR__ . '/recuperacion_concurrencia.php';
foreach ([Restablecimiento::ALTA, Restablecimiento::RECUPERACION] as $proposito) {
    prueba('InnoDB rollback al revocar: ' . $proposito, function () use ($proposito) {
        [$bd, $r, $s, $c] = escenarioRecuperacion('trabajador');
        $sesion = $c->iniciarSesion('persona@example.test', 'Anterior2026!', 'app')['token'];
        $t = bin2hex(random_bytes(32));
        $bd->prepare("INSERT INTO token VALUES (?, 'U-10001', 'recuperar', ?)")
            ->execute([Restablecimiento::hashToken($t, $proposito), Base::fechaBD($s->ahora + Base::HORA_MS)]);
        $bd->exec("CREATE TRIGGER fallo_qa BEFORE DELETE ON token FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fallo de prueba'");
        try {
            lanza(PDOException::class, function () use ($r, $c, $t, $proposito) {
                if ($proposito === Restablecimiento::ALTA) { $c->usarEnlace($t, 'NuevaSegura2027!'); }
                else { $r->restablecer($t, 'NuevaSegura2027!', 'NuevaSegura2027!', 'ip'); }
            });
            cierto(password_verify('Anterior2026!', $c->usuarioPorId('U-10001')['clave_hash']));
            cierto($c->usuarioDeSesion($sesion) !== null);
            igual(2, (int) $bd->query('SELECT COUNT(*) FROM token')->fetchColumn());
        } finally { $bd->exec('DROP TRIGGER fallo_qa'); }
    });
}
resumen();
