$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$csc = Join-Path $env:WINDIR 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
$refs = Join-Path ${env:ProgramFiles(x86)} 'Reference Assemblies/Microsoft/Framework/.NETFramework/v4.8'
$vb = Join-Path $refs 'Microsoft.VisualBasic.dll'
& $csc /nologo /target:winexe /codepage:65001 /out:LanDrop.exe /r:System.Drawing.dll /r:System.Net.Http.dll /r:System.Web.Extensions.dll "/r:$vb" DesktopClient.cs
if ($LASTEXITCODE -ne 0) { throw 'Windows build failed' }
