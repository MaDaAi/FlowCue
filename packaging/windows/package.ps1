<#
.SYNOPSIS
  Builds the FlowCue Windows distribution with a bundled Java runtime (jlink + jpackage).

.DESCRIPTION
  -Type app-image  portable folder (no extra tools needed)
  -Type exe / msi  installer; requires WiX Toolset 3.x on PATH (candle.exe, light.exe) for JDK 21

  Run from the repository root:  .\packaging\windows\package.ps1 -Type app-image
#>
param(
    [ValidateSet("app-image", "exe", "msi")] [string] $Type = "app-image",
    [string] $Version = "0.1.0",
    [switch] $SkipBuild
)
$ErrorActionPreference = "Stop"
$root = Resolve-Path (Join-Path $PSScriptRoot "..\..")
Set-Location $root

if (-not $env:JAVA_HOME) { throw "Set JAVA_HOME to a JDK 21+ (jlink and jpackage are required)." }
$jlink = Join-Path $env:JAVA_HOME "bin\jlink.exe"
$jpackage = Join-Path $env:JAVA_HOME "bin\jpackage.exe"

if (-not $SkipBuild) {
    & mvn -B -q -DskipTests package
    if ($LASTEXITCODE -ne 0) { throw "Maven build failed" }
}

$dist = Join-Path $root "dist"
$staging = Join-Path $dist "staging"
$runtime = Join-Path $dist "runtime"
Remove-Item -Recurse -Force $staging, $runtime -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $staging | Out-Null

Copy-Item "app\target\flowcue.jar" $staging
Copy-Item -Recurse "app\target\lib" (Join-Path $staging "lib")
# optional Python utilities (no tests, no caches)
$py = Join-Path $staging "python"
New-Item -ItemType Directory -Force $py | Out-Null
Copy-Item "python\run_flowcue_tools.py" $py
Copy-Item -Recurse "python\flowcue_tools" (Join-Path $py "flowcue_tools")
Get-ChildItem -Recurse -Directory -Filter "__pycache__" $py | Remove-Item -Recurse -Force
Copy-Item "LICENSE", "THIRD_PARTY_NOTICES.md" $staging

$modules = "java.base,java.desktop,java.logging,java.sql,java.net.http,jdk.httpserver,jdk.unsupported," +
           "java.xml,java.management,java.naming,java.prefs,java.scripting,jdk.crypto.ec,jdk.localedata,jdk.zipfs"
& $jlink --add-modules $modules --strip-debug --no-header-files --no-man-pages --compress zip-6 --output $runtime
if ($LASTEXITCODE -ne 0) { throw "jlink failed" }

$args = @(
    "--type", $Type,
    "--name", "FlowCue",
    "--app-version", $Version,
    "--vendor", "FlowCue",
    "--description", "Your music. Your focus. Your flow.",
    "--input", $staging,
    "--main-jar", "flowcue.jar",
    "--main-class", "app.flowcue.app.Launcher",
    "--runtime-image", $runtime,
    "--icon", "assets\icons\flowcue.ico",
    "--java-options", "-Dfile.encoding=UTF-8",
    "--java-options", "--enable-native-access=ALL-UNNAMED",
    "--java-options", "-Xmx256m",
    "--dest", $dist
)
if ($Type -ne "app-image") {
    $args += @("--win-menu", "--win-menu-group", "FlowCue", "--win-shortcut-prompt", "--win-dir-chooser",
               "--win-per-user-install", "--win-upgrade-uuid", "5b0f3c9e-6a1d-4f4b-9a63-2d1f6e7c8a41",
               "--license-file", "LICENSE")
}
& $jpackage @args
if ($LASTEXITCODE -ne 0) { throw "jpackage failed" }
Write-Host "Done. Output in $dist"
