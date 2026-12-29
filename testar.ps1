$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
# Testes de JVM das partes Java puras (favoritos de fábrica, catálogo e estados, HTTPS, download pelo link permanente, ABI, falhas).
# Rode depois de compilar.ps1. Precisa de internet (baixa o UniTV.apk do GitHub duas vezes).
$jdk=Get-ChildItem "$env:LOCALAPPDATA\LuizLauncherTools" -Directory | Where-Object { Test-Path ($_.FullName+'\bin\javac.exe') } | Select-Object -First 1
if(!$jdk){throw 'JDK nao encontrado'}
$jar="$env:LOCALAPPDATA\Android\Sdk\platforms\android-35\android.jar"
if(!(Test-Path 'build\classes')){throw 'Rode compilar.ps1 antes'}
New-Item -ItemType Directory -Force 'build\testes' | Out-Null
# org.json de verdade: no android.jar ele e so um esqueleto
$json="$env:LOCALAPPDATA\LuizLauncherTools\json-20240303.jar"
if(!(Test-Path $json)){curl.exe -sSfL -o $json 'https://repo1.maven.org/maven2/org/json/json/20240303/json-20240303.jar'}
if((Get-FileHash $json -Algorithm SHA256).Hash -ne '3CF6CD6892E32E2B4C1C39E0F52F5248A2F5B37646FDFBB79A66B46B618414ED'){Remove-Item $json;throw 'org.json diferente do esperado'}
& "$($jdk.FullName)\bin\javac.exe" -encoding UTF-8 -cp "build\classes;$jar" -d 'build\testes' 'testes\br\luiz\launcher\TestesLauncher.java'
if($LASTEXITCODE -ne 0){throw 'Falha ao compilar os testes'}
& "$($jdk.FullName)\bin\java.exe" '-Dfile.encoding=UTF-8' -cp "build\testes;build\classes;$json;$jar" br.luiz.launcher.TestesLauncher $env:TEMP
exit $LASTEXITCODE
