$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
if (!$env:JAVA_HOME -or !$env:ANDROID_HOME) { throw 'Set JAVA_HOME and ANDROID_HOME first' }
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
$bt=Join-Path $env:ANDROID_HOME 'build-tools/36.1.0'
$android=Join-Path $env:ANDROID_HOME 'platforms/android-36/android.jar'

function check { if ($LASTEXITCODE -ne 0){throw "Build failed: $LASTEXITCODE"} }
New-Item -Force -ItemType Directory -Path build\classes,build\dex | Out-Null
& javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$android;$bt\core-lambda-stubs.jar" -d build\classes Main.java UpdateFile.java
check
& jar cf build\classes.jar -C build\classes .
check
& "$bt\d8.bat" --min-api 24 --lib "$android" --output build\dex build\classes.jar
check
& "$bt\aapt2.exe" link -I "$android" --manifest AndroidManifest.xml -o build\base.apk
check
& jar uf build\base.apk -C build\dex classes.dex
check
& "$bt\zipalign.exe" -f 4 build\base.apk build\aligned.apk
check
