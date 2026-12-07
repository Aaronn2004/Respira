param(
    [ValidateRange(1024, 65535)][int]$Puerto = 19092,
    [string]$Sdk = (Join-Path $env:LOCALAPPDATA 'Android/Sdk')
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$sdkReal = (Resolve-Path -LiteralPath $Sdk).Path
$qa = Join-Path $PSScriptRoot ('build/app01b-qa-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
$project = Join-Path $qa 'project'
New-Item -ItemType Directory -Path $project -Force | Out-Null
$gitOpts = @('-c', "safe.directory=$($repo.Replace('\','/'))", '-C', $repo)
$archivos = git @gitOpts ls-files --cached --others --exclude-standard -- android
if ($LASTEXITCODE -ne 0) { throw 'No se pudo listar el código Android.' }
foreach ($archivo in $archivos) {
    if ($archivo -match '(^|/)(local.properties|\.env|gradle-local.properties|config.php|config.js)$|\.(jks|keystore)$') {
        throw 'Archivo privado no permitido en la copia QA.'
    }
    $destino = Join-Path $project $archivo.Substring(8)
    New-Item -ItemType Directory -Path (Split-Path $destino -Parent) -Force | Out-Null
    Copy-Item -LiteralPath (Join-Path $repo $archivo) -Destination $destino
}
$utf8 = [Text.UTF8Encoding]::new($false)
$gradle = Join-Path $project 'app/build.gradle.kts'
$texto = [IO.File]::ReadAllText($gradle)
if (!$texto.Contains('applicationId = "com.nodia.respira"')) { throw 'Identificador de la aplicación inesperado.' }
[IO.File]::WriteAllText($gradle, $texto.Replace('applicationId = "com.nodia.respira"', 'applicationId = "com.nodia.respira.app01bqa"'), $utf8)
$props = "sdk.dir=$($sdkReal.Replace('\','/'))`nMAPS_API_KEY=`nURL_SERVIDOR=http://127.0.0.1:$Puerto/api/index.php`n"
[IO.File]::WriteAllText((Join-Path $project 'local.properties'), $props, $utf8)
$manifest = Join-Path $project 'app/src/main/AndroidManifest.xml'
$texto = [IO.File]::ReadAllText($manifest)
if (!$texto.Contains('android:usesCleartextTraffic="true"')) { throw 'Revisar el manifiesto QA antes de generar la copia.' }
$texto = $texto.Replace('android:usesCleartextTraffic="true"', 'android:networkSecurityConfig="@xml/app01b_qa_red"')
$texto = $texto.Replace('android:label="@string/app_name"', 'android:label="Respira QA"')
$texto = $texto -replace 'android:allowBackup="true"', 'android:allowBackup="false"'
[IO.File]::WriteAllText($manifest, $texto, $utf8)
$xmlDir = Join-Path $project 'app/src/main/res/xml'
New-Item -ItemType Directory -Path $xmlDir -Force | Out-Null
[IO.File]::WriteAllText((Join-Path $xmlDir 'app01b_qa_red.xml'), @'
<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <base-config cleartextTrafficPermitted="false"/>
    <domain-config cleartextTrafficPermitted="true">
        <domain includeSubdomains="false">127.0.0.1</domain>
    </domain-config>
</network-security-config>
'@, $utf8)
Write-Output $project
