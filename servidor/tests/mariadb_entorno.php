<?php
/** Exclusivamente para la instancia desechable del runner; nunca config.php ni DSN de usuario. */
function comprobarMariaDBPrueba(PDO $bd): void {
    if (PHP_SAPI !== 'cli') { throw new RuntimeException('Solo CLI de pruebas'); }
    $esperado = realpath(getenv('RESPIRA_MARIADB_DATADIR') ?: '');
    $temporal = realpath(sys_get_temp_dir());
    $normal = static fn($s) => strtolower(str_replace('\\', '/', $s));
    if (!$esperado || !$temporal || strpos($normal($esperado), $normal($temporal) . '/respira-app01b-mariadb-') !== 0
        || !is_file(dirname($esperado) . '/instancia-qa')) { throw new RuntimeException('No es una instancia QA propia'); }
    if ($normal(realpath($bd->query('SELECT @@datadir')->fetchColumn()) ?: '') !== $normal($esperado)) {
        throw new RuntimeException('El servidor no pertenece al directorio QA');
    }
    $bd->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
    $bd->exec("SET time_zone = '+00:00'");
    $bd->exec('SET SESSION innodb_lock_wait_timeout = 5');
}
function dsnMariaDBPrueba(): string {
    $dsn = getenv('RESPIRA_MARIADB_DSN') ?: '';
    if (!preg_match('/^mysql:host=127\.0\.0\.1;port=[0-9]{4,5};dbname=respira_qa_[a-f0-9]{16};charset=utf8mb4$/D', $dsn)) {
        throw new RuntimeException('DSN de QA no válido');
    }
    return $dsn;
}
