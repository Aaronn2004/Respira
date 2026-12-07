param([string]$MariaBin = 'C:/xampp/mysql/bin', [string]$Php = 'C:/xampp/php/php.exe', [string]$PhpExt = 'C:/xampp/php/ext')
$ErrorActionPreference = 'Stop'
# No servicios de Windows, configuraciones existentes ni datadir de XAMPP.
$qa = Join-Path ([IO.Path]::GetTempPath()) ('respira-app01b-mariadb-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $qa | Out-Null
Set-Content -LiteralPath (Join-Path $qa 'instancia-qa') -Value 'instancia temporal exclusiva de APP-01b'
$data = Join-Path $qa 'data'
$listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
$listener.Start(); $port = $listener.LocalEndpoint.Port; $listener.Stop()
$server = $null
$anteriorDsn = $env:RESPIRA_MARIADB_DSN; $anteriorData = $env:RESPIRA_MARIADB_DATADIR
try {
    & (Join-Path $MariaBin 'mysql_install_db.exe') "--datadir=$data" '--password=SoloPruebas2026!' "--port=$port" *> (Join-Path $qa 'init.log')
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo inicializar la instancia nueva. Consultar init.log en QA.' }
    $arguments = @('--no-defaults', ('--basedir="' + (Split-Path $MariaBin -Parent) + '"'), ('--datadir="' + $data + '"'),
        "--port=$port", '--bind-address=127.0.0.1', '--skip-log-bin', '--innodb-buffer-pool-size=64M', '--console',
        ('--pid-file="' + (Join-Path $qa 'server.pid') + '"'), ('--log-error="' + (Join-Path $qa 'server.log') + '"'))
    $server = Start-Process -FilePath (Join-Path $MariaBin 'mysqld.exe') -ArgumentList $arguments -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $qa 'stdout.log') -RedirectStandardError (Join-Path $qa 'stderr.log')
    $ready = $false
    for ($i = 0; $i -lt 100; $i++) {
        if ($server.HasExited) { throw "La instancia QA termino antes de iniciar: $($server.ExitCode)" }
        $client = [Net.Sockets.TcpClient]::new()
        try { $client.Connect('127.0.0.1', $port); $ready = $true; break } catch { Start-Sleep -Milliseconds 100 } finally { $client.Dispose() }
    }
    if (!$ready) { throw 'La instancia QA no respondió.' }
    $env:RESPIRA_MARIADB_DATADIR = $data
    $env:RESPIRA_MARIADB_DSN = "mysql:host=127.0.0.1;port=$port;dbname=respira_qa_$([guid]::NewGuid().ToString('N').Substring(0,16));charset=utf8mb4"
    & $Php -n -d "extension_dir=$PhpExt" -d extension=pdo_mysql -d extension=pdo_sqlite -d extension=mbstring -d extension=openssl (Join-Path $PSScriptRoot 'MariaDBSeguridadTest.php')
    $result = $LASTEXITCODE
} finally {
    # Solo detiene el proceso creado aquí; no busca ni detiene servicios existentes.
    if ($null -ne $server -and !$server.HasExited) { Stop-Process -Id $server.Id; $server.WaitForExit() }
    $env:RESPIRA_MARIADB_DSN = $anteriorDsn; $env:RESPIRA_MARIADB_DATADIR = $anteriorData
    Write-Output "Artefactos QA retenidos (instancia detenida): $qa"
}
exit $result
