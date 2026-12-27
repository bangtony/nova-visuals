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
    $cp += Get-ChildItem "$Minecraft/libraries/org/ow2/asm" -Recurse -Filter 'asm*-9.10.1.jar' | ForEach-Object FullName
}
foreach ($lib in $version.libraries) {
    $path = Join-Path "$Minecraft/libraries" $lib.downloads.artifact.path
    if ($lib.name -notmatch 'natives-' -and (Test-Path -LiteralPath $path)) { $cp += $path }
}
# The mods inside this one. WorldShader talks to Iris.
$cp += Get-ChildItem src/main/resources/META-INF/jars -Filter '*.jar' | ForEach-Object FullName
$src = @(Get-ChildItem src/main/java/nova/visuals -File -Filter '*.java' | ForEach-Object FullName)
if (!$Standalone) {
    $classes = 'build/mod-classes'
    $release = (Get-Content src/main/resources/fabric.mod.json -Raw | ConvertFrom-Json).version
    $artifact = "build/nova-visuals-$release.jar"
    $hooks = @(Get-ChildItem src/main/java/nova/boot,src/main/java/nova/visuals/mixin -Filter '*.java' | Sort-Object Name)
    $src += $hooks.FullName
    # An update brings this one along, so it is not a part of the mark.
    $hooks = @($hooks | Where-Object Name -ne 'Live.java')
    $manifest = @()
} else {
    $classes = 'build/vanilla-classes'
    $artifact = 'build/Nova-Visuals-26.3.jar'
    $src += (Get-ChildItem src/standalone/java -Recurse -Filter '*.java').FullName
    $manifest = @('--manifest','src/standalone/MANIFEST.MF')
}
New-Item -ItemType Directory -Path "$classes/nova/visuals",build/tools -Force | Out-Null
if (!$Standalone) {
    Copy-Item src/main/resources/* $classes -Recurse -Force
    # The part that lives inside the game. A release with another mark needs a restart, see nova.boot.Boot.
    $text = (@($hooks) + (Get-Item src/main/resources/nova_visuals.mixins.json) | ForEach-Object { [IO.File]::ReadAllText($_.FullName) -replace "`r",'' }) -join "`n"
    $mark = [BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($text))).Replace('-','').Substring(0,16)
    New-Item -ItemType Directory -Path "$classes/nova/boot" -Force | Out-Null
    [IO.File]::WriteAllText("$PWD/$classes/nova/boot/build.properties","version=$release`nhooks=$mark`n")
    # The mark of 0.1.2. New places in the game belong into Patches.java, then nobody has to restart.
    if ($mark -ne 'D17D5D4859ED4343') { Write-Warning "The mixins or nova.boot have changed: this release will need a restart of the game." }
}
Copy-Item -Path src/shared/nova/visuals/* -Destination "$classes/nova/visuals" -Recurse -Force
# Windows allows 32767 characters in one command, and the paths of all sources are longer. Backslashes would be escapes there.
[IO.File]::WriteAllText("$PWD/build/sources.txt",((@('-classpath',($cp -join ';'))+$src | ForEach-Object { '"'+$_.Replace('\','/')+'"' }) -join "`n"))
& "$bin/javac" --release 25 -proc:none -encoding UTF-8 -d $classes '@build/sources.txt'
if ($LASTEXITCODE) { throw 'Compilation failed' }
# The classes that name Iris and Sodium, see Guests. A running game without the two must not find them while it updates.
$guests = "$classes/assets/nova_visuals/guests"
New-Item -ItemType Directory -Path $guests -Force | Out-Null
$parts = @(Get-ChildItem "$classes/nova/visuals" -Filter '*.class' | Where-Object Name -match '^(IrisBridge|IrisPatches|SodiumPatches)(\$.*)?\.class$')
$parts | Move-Item -Destination $guests -Force
[IO.File]::WriteAllText("$PWD/$guests/index.txt",(($parts.Name | Sort-Object) -join "`n"))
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



