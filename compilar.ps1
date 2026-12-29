param([string]$Saida=(Join-Path $env:USERPROFILE 'Desktop\Luiz Launcher 1.8\Luiz Launcher 1.8.apk'))
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$jdk=Get-ChildItem "$env:LOCALAPPDATA\LuizLauncherTools" -Directory | Where-Object { Test-Path ($_.FullName+'\bin\javac.exe') } | Select-Object -First 1
if(!$jdk){throw 'JDK nao encontrado'}
$env:JAVA_HOME=$jdk.FullName
$env:Path="$env:JAVA_HOME\bin;$env:Path"
$sdk="$env:LOCALAPPDATA\Android\Sdk"
$bt="$sdk\build-tools\35.0.0"
$jar="$sdk\platforms\android-35\android.jar"
$build=Join-Path $PSScriptRoot 'build'
Remove-Item -Recurse -Force $build -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$build\classes","$build\dex" | Out-Null
function Check { if($LASTEXITCODE -ne 0){throw "Falha de compilacao ($LASTEXITCODE)"} }
& "$bt\aapt2.exe" compile --dir res -o "$build\res.zip"; Check
& "$bt\aapt2.exe" link -o "$build\base.apk" -I $jar --manifest AndroidManifest.xml "$build\res.zip"; Check
& "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 --release 8 -classpath $jar -d "$build\classes" @(Get-ChildItem src -Filter *.java | ForEach-Object FullName); Check
& "$env:JAVA_HOME\bin\jar.exe" cf "$build\classes.jar" -C "$build\classes" .; Check
& "$bt\d8.bat" --lib $jar --min-api 21 --output "$build\dex" "$build\classes.jar"; Check
Push-Location "$build\dex"
& "$env:JAVA_HOME\bin\jar.exe" uf "$build\base.apk" classes.dex; Check
Pop-Location
& "$bt\zipalign.exe" -f 4 "$build\base.apk" "$build\aligned.apk"; Check
$key="$env:USERPROFILE\.android\debug.keystore"
if(!(Test-Path $key)){throw 'Chave debug nao encontrada'}
$out=$Saida
New-Item -ItemType Directory -Force (Split-Path $out) | Out-Null
& "$bt\apksigner.bat" sign --ks $key --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out $out "$build\aligned.apk"; Check
& "$bt\apksigner.bat" verify --verbose --print-certs $out; Check
& "$bt\aapt.exe" dump badging $out | Select-String 'package:|sdkVersion|targetSdkVersion|application-label|uses-permission|launchable-activity'
Get-Item $out | Select-Object FullName,Length
