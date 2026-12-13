# Windows PowerShell 5.1. Run as administrator under the WSL owner's account.
param([switch]$Status,[string]$MailpitDatabase="C:\Users\nitis\mailpit.db",[switch]$EnableFreshClam)
$ErrorActionPreference='Stop'
$homeDir='C:\Users\nitis'
$java='C:\Program Files\Java\jdk-21.0.12'
$kafka=Join-Path $homeDir 'kafka_2.13-4.4.0'
$logDir=Join-Path $PSScriptRoot 'infra-logs'
$targets=[ordered]@{MySQL=3306;Kafka=9092;Redis=6379;MinIO=9000;MinIOConsole=9001;ClamAV=3310;MailpitSMTP=1025;MailpitUI=8025;Zipkin=9411}
function Test-Port([int]$Port) {
 $c=New-Object System.Net.Sockets.TcpClient
 try { $a=$c.BeginConnect('127.0.0.1',$Port,$null,$null); if($a.AsyncWaitHandle.WaitOne(500)){ $c.EndConnect($a); return $c.Connected }; return $false } catch {return $false} finally {$c.Close()}
}
function Report { foreach($n in $targets.Keys){$p=$targets[$n]; if(Test-Port $p){Write-Host "$n [$p] - REACHABLE" -ForegroundColor Green}else{Write-Host "$n [$p] - UNREACHABLE" -ForegroundColor Red}} }
function Require-Path($p){if(!(Test-Path -LiteralPath $p)){throw "Missing path: $p"}}
function Start-Logged($name,$exe,$arguments,$dir){Require-Path $exe; Start-Process -FilePath $exe -ArgumentList $arguments -WorkingDirectory $dir -RedirectStandardOutput (Join-Path $logDir "$name.out.log") -RedirectStandardError (Join-Path $logDir "$name.err.log") -WindowStyle Hidden | Out-Null}
function Wsl-Run($arguments){ & wsl.exe -d Ubuntu -u root -- @arguments; if($LASTEXITCODE -ne 0){throw "WSL command failed: $arguments"}}
function Step($name,[scriptblock]$action){try{Write-Host "Checking $name" -ForegroundColor Cyan; & $action}catch{Write-Warning "$name : $_"}}
if($Status){Report;exit}
$identity=[Security.Principal.WindowsIdentity]::GetCurrent();$principal=New-Object Security.Principal.WindowsPrincipal($identity)
if(!$principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)){throw 'Open PowerShell as Administrator using your normal Windows account.'}
New-Item -ItemType Directory -Force $logDir | Out-Null
Step 'MySQL' {if(!(Test-Port 3306)){Start-Service MySQL91}}
Step 'Ubuntu services' {
 if(!(Get-CimInstance Win32_Process | Where-Object {$_.Name -eq 'wsl.exe' -and $_.CommandLine -match 'sleep infinity'})){Start-Logged 'wsl-keepalive' (Join-Path $env:SystemRoot 'System32\wsl.exe') '-d Ubuntu -- /bin/sleep infinity' $homeDir}
 Wsl-Run @('systemctl','start','redis-server','clamav-daemon.socket','clamav-daemon.service','clamav-freshclam');if($EnableFreshClam){Wsl-Run @('systemctl','enable','clamav-freshclam')};Wsl-Run @('systemctl','is-active','redis-server','clamav-daemon.socket','clamav-daemon.service','clamav-freshclam')}
Step 'Kafka' {if(!(Test-Port 9092)){if(Get-CimInstance Win32_Process | Where-Object {$_.CommandLine -match 'kafka\.Kafka' -and $_.CommandLine -match 'server\.properties'}){throw 'Kafka process exists but port is not ready; inspect existing logs.'};$bat=Join-Path $kafka 'bin\windows\kafka-server-start.bat';$cfg=Join-Path $kafka 'config\server.properties';Require-Path $bat;Require-Path $cfg;$env:JAVA_HOME=$java;if(!$env:KAFKA_HEAP_OPTS){$env:KAFKA_HEAP_OPTS="-Xms512m -Xmx1g"};Start-Logged 'kafka' $env:ComSpec ('/d /s /c ""'+$bat+'" "'+$cfg+'""') $kafka}}
Step 'MinIO' {if(!(Test-Port 9000)){if(Get-Process minio -ErrorAction SilentlyContinue){throw 'MinIO process already exists; inspect its logs.'};Require-Path 'C:\minio\data';if(!$env:MINIO_ROOT_USER -or !$env:MINIO_ROOT_PASSWORD){$cred=Get-Credential -Message 'Enter existing MinIO root credentials';if(!$cred){throw 'MinIO credentials cancelled'};$env:MINIO_ROOT_USER=$cred.UserName;$env:MINIO_ROOT_PASSWORD=$cred.GetNetworkCredential().Password;if(!$env:MINIO_ROOT_USER -or !$env:MINIO_ROOT_PASSWORD){throw 'Empty MinIO credentials'}};Start-Logged 'minio' (Join-Path $homeDir 'go\bin\minio.exe') 'server C:\minio\data --address 127.0.0.1:9000 --console-address 127.0.0.1:9001' $homeDir}}
Step 'Mailpit' {if(!(Test-Port 1025) -and !(Test-Port 8025)){if(Get-Process mailpit -ErrorAction SilentlyContinue){throw 'Mailpit process already exists.'};if(!$MailpitDatabase){throw 'Supply -MailpitDatabase with the existing absolute database path.'};Require-Path $MailpitDatabase;$db=(Resolve-Path -LiteralPath $MailpitDatabase).Path;Start-Logged 'mailpit' (Join-Path $homeDir 'mailpit.exe') ('--listen 127.0.0.1:8025 --smtp 127.0.0.1:1025 --database "'+$db+'"') (Split-Path $db)}}
Step 'Zipkin' {if(!(Test-Port 9411)){$jar=Join-Path $homeDir 'zipkin\zipkin.jar';Require-Path $jar;if(Get-CimInstance Win32_Process | Where-Object {$_.Name -match '^javaw?\.exe$' -and $_.CommandLine -like '*zipkin.jar*'}){throw 'Zipkin process already exists.'};Start-Logged 'zipkin' (Join-Path $java 'bin\java.exe') ('-jar "'+$jar+'"') (Split-Path $jar)}}
Write-Host 'Waiting up to 120 seconds for endpoints...'
$deadline=(Get-Date).AddSeconds(120)
do {$missing=@($targets.Values | Where-Object {!(Test-Port $_)});if(!$missing.Count){break};Start-Sleep -Seconds 3} while((Get-Date) -lt $deadline)
Report
Write-Host "Startup logs: $logDir"
if($missing.Count){exit 1}
