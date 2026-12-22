$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Set-Location $root

try {
    $port = 18149
    $url = "http://127.0.0.1:$port/new-case"
    $running = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
    if ($running) {
        $response = Invoke-WebRequest -Uri "http://127.0.0.1:$port/prescription/7602" -TimeoutSec 5 -UseBasicParsing
        if ($response.Content -notmatch 'rx-training') {
            throw "端口 $port 已被其他程序占用，请关闭占用端口的程序后重试。"
        }
        Start-Process $url
        exit 0
    }

    foreach ($name in @('DEEPSEEK_API_KEY', 'DEEPSEEK_MODEL')) {
        if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($name))) {
            $value = [Environment]::GetEnvironmentVariable($name, 'User')
            if ($value) { [Environment]::SetEnvironmentVariable($name, $value, 'Process') }
        }
        if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($name))) {
            throw "缺少本机模型配置 $name，请先配置后重试。"
        }
    }
    $passwordPath = Join-Path $root '.build/team-pass'
    $databasePath = 'E:\Application\rx-preview-team'
    $maven = Join-Path $root '../代码/.local/apache-maven-3.9.16/bin/mvn.cmd'
    foreach ($path in @($passwordPath, $databasePath, $maven, '.build/m2', 'frontend/dist/index.html')) {
        if (-not (Test-Path -LiteralPath $path)) { throw "缺少启动所需文件：$path" }
    }
    $env:DB_PASSWORD = (Get-Content -LiteralPath $passwordPath -Raw).Trim()
    $env:DB_USERNAME = 'rxtest'
    $env:DB_URL = 'jdbc:mysql://127.0.0.1:33549/rx_preview?connectionTimeZone=Asia/Shanghai&sslMode=REQUIRED'
    $env:AI_BASE_URL = 'https://api.deepseek.com'
    $env:AI_MODEL = $env:DEEPSEEK_MODEL
    $env:AI_API_KEY = $env:DEEPSEEK_API_KEY
    $env:RX_PREVIEW_PORT = "$port"
    $index = Join-Path $root '.build/tfda.jsonl'
    if (Test-Path -LiteralPath $index) { $env:RX_TFDA_INDEX = $index }
    $env:JAVA_TOOL_OPTIONS = '-Djdk.attach.allowAttachSelf=true'
    if (-not (Get-NetTCPConnection -LocalPort 33549 -State Listen -ErrorAction SilentlyContinue)) {
        $mysqld = (Get-Command mysqld.exe -ErrorAction Stop).Source
        Start-Process -FilePath $mysqld -WindowStyle Hidden -ArgumentList @('--no-defaults', "--datadir=$databasePath", '--log-error=E:\Application\rx-team.err', '--port=33549', '--bind-address=127.0.0.1', '--mysqlx=OFF')
    }
    $repo = (Resolve-Path '.build/m2').Path
    $backend = Join-Path $root 'backend'
    $arguments = @('-o', '-s', '../.build/settings.xml', '-gs', '../.build/settings.xml', "`"-Dmaven.repo.local=$repo`"", '-B', 'spring-boot:test-run', '-Dspring-boot.run.main-class=preview.ClinicPreview')
    Start-Process -FilePath $maven -ArgumentList $arguments -WorkingDirectory $backend -WindowStyle Hidden -RedirectStandardOutput (Join-Path $root '.build/launcher.log') -RedirectStandardError (Join-Path $root '.build/launcher-error.log')
    Write-Host '正在启动处方助手，请稍候……'
    for ($attempt = 0; $attempt -lt 90; $attempt++) {
        Start-Sleep -Seconds 1
        try {
            $response = Invoke-WebRequest -Uri "http://127.0.0.1:$port/prescription/7602" -TimeoutSec 2 -UseBasicParsing
            if ($response.Content -match 'rx-training') { Start-Process $url; exit 0 }
        } catch { }
    }
    throw '启动超时，请检查 .build/launcher.log。'
} catch {
    Write-Host "启动失败：$($_.Exception.Message)"
    exit 1
}
