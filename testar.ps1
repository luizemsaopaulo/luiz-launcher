$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
# Testes de JVM das partes Java puras (favoritos de fábrica, download pelo link permanente, ABI, falhas).
# Rode depois de compilar.ps1. Precisa de internet (baixa o UniTV.apk do GitHub duas vezes).
$jdk=Get-ChildItem "$env:LOCALAPPDATA\LuizLauncherTools" -Directory | Where-Object { Test-Path ($_.FullName+'\bin\javac.exe') } | Select-Object -First 1
if(!$jdk){throw 'JDK nao encontrado'}
$jar="$env:LOCALAPPDATA\Android\Sdk\platforms\android-35\android.jar"
if(!(Test-Path 'build\classes')){throw 'Rode compilar.ps1 antes'}
New-Item -ItemType Directory -Force 'build\testes' | Out-Null
& "$($jdk.FullName)\bin\javac.exe" -encoding UTF-8 -cp "build\classes;$jar" -d 'build\testes' 'testes\br\luiz\launcher\TestesLauncher.java'
if($LASTEXITCODE -ne 0){throw 'Falha ao compilar os testes'}
& "$($jdk.FullName)\bin\java.exe" '-Dfile.encoding=UTF-8' -cp "build\testes;build\classes;$jar" br.luiz.launcher.TestesLauncher $env:TEMP
exit $LASTEXITCODE
