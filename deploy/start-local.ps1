$ErrorActionPreference = 'Stop'
$project = (Resolve-Path "$PSScriptRoot/..").Path
if (Test-Path "$project/.env") {
    foreach ($line in Get-Content "$project/.env") {
        if ($line -match '^\s*(HMDP_[A-Z0-9_]+)=(.*)$') {
            Set-Item -LiteralPath "Env:$($Matches[1])" -Value $Matches[2].Trim()
        }
    }
}
if (!$env:HMDP_SERVICE_PASSWORD) { throw 'Set HMDP_SERVICE_PASSWORD in .env.' }
$runtime = if ($env:HMDP_RUNTIME_ROOT) { $env:HMDP_RUNTIME_ROOT } else { "$project/.runtime" }
$runtime = [IO.Path]::GetFullPath($runtime)
$site = "$runtime/site"
$logs = "$runtime/logs"
New-Item -ItemType Directory -Force $runtime, $site, $logs, "$runtime/temp" | Out-Null
Copy-Item "$project/frontend/*" $site -Recurse -Force
Copy-Item "$PSScriptRoot/nginx.conf" $runtime -Force
if (!(Test-Path "$runtime/nginx.exe")) {
    if (!$env:HMDP_NGINX_HOME) { throw 'Set HMDP_NGINX_HOME in .env.' }
    Copy-Item "$env:HMDP_NGINX_HOME/nginx.exe" $runtime
    Copy-Item "$env:HMDP_NGINX_HOME/conf/mime.types" $runtime
}
function Test-Port([int]$Port) {
    $tcp = [Net.Sockets.TcpClient]::new()
    try { $tcp.ConnectAsync('127.0.0.1', $Port).Wait(350) -and $tcp.Connected }
    catch { $false }
    finally { $tcp.Dispose() }
}
function Start-Local([string]$Name, [string]$File, [string[]]$Arguments, [string]$Directory) {
    $params = @{
        FilePath=$File; ArgumentList=$Arguments; WorkingDirectory=$Directory; WindowStyle='Hidden'; PassThru=$true
        RedirectStandardOutput="$logs/$Name.log"; RedirectStandardError="$logs/$Name-errors.log"
    }
    $process = Start-Process @params
    Set-Content "$runtime/$Name.pid" $process.Id
    return $process
}
function Wait-Port([int]$Port, $Process) {
    for ($i = 0; $i -lt 90; $i++) {
        if ($Process.HasExited) { throw "Process for port $Port exited. See $logs." }
        if (Test-Port $Port) { return }
        Start-Sleep -Milliseconds 500
    }
    throw "Port $Port did not start. See $logs."
}
& wsl.exe -u root --exec systemctl start mysql
if ($LASTEXITCODE) { throw 'WSL MySQL could not start.' }
$listeners = & wsl.exe --exec ss -lnt
if (!(($listeners -join "`n") -match ':6379\s')) {
    & wsl.exe -u root --exec redis-server /etc/redis/redis.conf --daemonize yes
    if ($LASTEXITCODE) { throw 'WSL Redis could not start.' }
}
$oldWslEnv = $env:WSLENV
try {
    $env:REDISCLI_AUTH = if ($env:HMDP_REDIS_PASSWORD) { $env:HMDP_REDIS_PASSWORD } else { $env:HMDP_SERVICE_PASSWORD }
    $env:WSLENV = (@($oldWslEnv, 'REDISCLI_AUTH') | Where-Object { $_ }) -join ':'
    $redisResult = & wsl.exe --exec redis-cli CONFIG SET appendonly yes
    if ($LASTEXITCODE -or "$redisResult" -notmatch 'OK') { throw 'Could not enable Redis AOF.' }
} finally {
    $env:WSLENV = $oldWslEnv
    $env:REDISCLI_AUTH = $null
}
if (!$env:HMDP_ROCKETMQ_NAMESERVER) {
    $mqHome = if ($env:HMDP_ROCKETMQ_HOME_WSL) { $env:HMDP_ROCKETMQ_HOME_WSL } else { '/opt/hmdp-rocketmq' }
    Get-Content "$PSScriptRoot/start-rocketmq-wsl.sh" -Raw | & wsl.exe -u root --exec bash -s -- $mqHome
    if ($LASTEXITCODE) { throw 'RocketMQ or the order topic did not start.' }
    $wslAddress = @((& wsl.exe --exec hostname -I) -split '\s+' | Where-Object { $_ -match '^\d+\.\d+\.\d+\.\d+$' })[0]
    if (!$wslAddress) { throw 'Cannot determine the WSL IPv4 address.' }
    $env:HMDP_ROCKETMQ_NAMESERVER = $wslAddress + ':9876'
}
if ($env:HMDP_LOCAL_MODEL_EXE -and $env:HMDP_LOCAL_MODEL_FILE -and !(Test-Port 18090)) {
    $keys = "$runtime/llama-keys.txt"
    Set-Content -LiteralPath $keys -Encoding ascii -Value $env:HMDP_AI_API_KEY
    $arguments = @('--model', ('"' + $env:HMDP_LOCAL_MODEL_FILE + '"'), '--host', '127.0.0.1',
        '--port', '18090', '--alias', 'hmdp-qwen', '--ctx-size', '4096', '--threads', '8',
        '--api-key-file', ('"' + $keys + '"'))
    $model = Start-Local 'model' $env:HMDP_LOCAL_MODEL_EXE $arguments (Split-Path $env:HMDP_LOCAL_MODEL_EXE)
    Wait-Port 18090 $model
}
$env:HMDP_UPLOAD_DIR = "$site/imgs"
$env:HMDP_PORT = '8081'
$jar = "$project/target/hm-dianping-0.0.1-SNAPSHOT.jar"
if (!(Test-Path $jar)) { throw 'Build the project with Java 17 and mvn -DskipTests package.' }
$java = if ($env:HMDP_JAVA_HOME) { "$env:HMDP_JAVA_HOME/bin/java.exe" } else { (Get-Command java.exe).Source }
if (!(Test-Port 8081)) {
    $backend = Start-Local 'backend' $java @('-Dfile.encoding=UTF-8','-jar',('"' + $jar + '"')) $runtime
    Wait-Port 8081 $backend
}
$prefix = $runtime.Replace('\','/') + '/'
$argsNginx = @('-p', ('"' + $prefix + '"'), '-c', 'nginx.conf')
$nginxParams = @{FilePath="$runtime/nginx.exe"; WorkingDirectory=$runtime; WindowStyle='Hidden'; PassThru=$true}
$check = Start-Process @nginxParams -ArgumentList ($argsNginx + '-t') -RedirectStandardError "$logs/nginx-check.log" -Wait
if ($check.ExitCode) { throw "Nginx configuration failed. See $logs." }
if (Test-Port 8080) {
    $reload = Start-Process @nginxParams -ArgumentList ($argsNginx + @('-s','reload')) -Wait
    if ($reload.ExitCode) { throw 'Another listener is using port 8080 or Nginx reload failed.' }
} else {
    $server = Start-Process @nginxParams -ArgumentList $argsNginx
    Wait-Port 8080 $server
}
for ($i = 0; $i -lt 40; $i++) {
    try {
        if ((Invoke-RestMethod 'http://127.0.0.1:8080/api/shop-type/list' -TimeoutSec 3).success) {
            Write-Output 'http://127.0.0.1:8080/'
            return
        }
    } catch { }
    Start-Sleep -Milliseconds 500
}
throw "Nginx did not serve the shop type API. See $logs."
