param(
    [string]$Minecraft = (Join-Path $env:APPDATA 'NOVA Utilities\minecraft'),
    [string]$Jdk = $env:JAVA_HOME,
    [switch]$Standalone,
    [ValidateSet('None','NavigationMask','NavigationMotion','Full')]
    [string]$Check = 'None'
)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (!$Jdk -or !(Test-Path "$Jdk/bin/javac.exe")) {
    $Jdk = (Get-Item "$env:USERPROFILE/.cache/codex-runtimes/language-servers/java-*/extension/jre/25*" | Select-Object -First 1).FullName
}
$bin = Join-Path $Jdk 'bin'
$version = Get-Content "$Minecraft/versions/26.3/26.3.json" -Raw | ConvertFrom-Json
$cp = @("$Minecraft/versions/26.3/26.3.jar")
if (!$Standalone) {
    $cp += "$Minecraft/libraries/net/fabricmc/sponge-mixin/0.17.5+mixin.0.8.7/sponge-mixin-0.17.5+mixin.0.8.7.jar"
}
foreach ($lib in $version.libraries) {
    $path = Join-Path "$Minecraft/libraries" $lib.downloads.artifact.path
    if ($lib.name -notmatch 'natives-' -and (Test-Path -LiteralPath $path)) { $cp += $path }
}
$src = @(Get-ChildItem src/main/java/nova/visuals -File -Filter '*.java' | ForEach-Object FullName)
if (!$Standalone) {
    $classes = 'build/mod-classes'
    $artifact = 'build/nova-visuals-0.1.0.jar'
    $src += (Get-ChildItem src/main/java/nova/visuals/mixin -Filter '*.java').FullName
    $manifest = @()
} else {
    $classes = 'build/vanilla-classes'
    $artifact = 'build/Nova-Visuals-26.3.jar'
    $src += (Get-ChildItem src/standalone/java -Recurse -Filter '*.java').FullName
    $manifest = @('--manifest','src/standalone/MANIFEST.MF')
}
New-Item -ItemType Directory -Path "$classes/nova/visuals",build/tools -Force | Out-Null
if (!$Standalone) { Copy-Item src/main/resources/* $classes -Recurse -Force }
Copy-Item -Path src/shared/nova/visuals/* -Destination "$classes/nova/visuals" -Recurse -Force
& "$bin/javac" --release 25 -proc:none -encoding UTF-8 -classpath ($cp -join ';') -d $classes $src
if ($LASTEXITCODE) { throw 'Compilation failed' }
$toolSources = @('tools/Contours.java')
if ($Check -in 'NavigationMask','Full') { $toolSources += 'tools/NavigationMaskTest.java' }
if ($Check -in 'NavigationMotion','Full') { $toolSources += 'tools/NavigationMotionTest.java' }
if ($Check -eq 'Full') { $toolSources += @('tools/ThemePreview.java','tools/Preview.java') }
& "$bin/javac" --release 25 -proc:none -encoding UTF-8 -cp $classes -d build/tools $toolSources
if ($LASTEXITCODE) { throw 'Tool compilation failed' }
& "$bin/java" '-Djava.awt.headless=true' -cp build/tools nova.visuals.Contours "$classes/nova/visuals/contours.png"
if ($LASTEXITCODE) { throw 'Wallpaper generation failed' }
if ($Check -in 'NavigationMotion','Full') {
    & "$bin/java" '-Djava.awt.headless=true' -ea -cp "$classes;build/tools" nova.visuals.NavigationMotionTest
    if ($LASTEXITCODE) { throw 'Navigation motion check failed' }
}
if ($Check -in 'NavigationMask','Full') {
    & "$bin/java" '-Djava.awt.headless=true' -ea -cp "$classes;build/tools" nova.visuals.NavigationMaskTest
    if ($LASTEXITCODE) { throw 'Navigation mask check failed' }
}
if ($Check -eq 'Full') {
    & "$bin/java" '-Djava.awt.headless=true' -ea -cp "$classes;build/tools" nova.visuals.Preview
    if ($LASTEXITCODE) { throw 'UI check failed' }
}
& "$bin/jar" --create --file $artifact --date=2026-01-01T00:00:00Z @manifest -C $classes .
if ($LASTEXITCODE) { throw 'Packaging failed' }
Get-Item $artifact | Select-Object FullName,Length



