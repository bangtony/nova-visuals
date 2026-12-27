# Downloads or updates local agent CLI tools into ./bin (Windows x64) from official GitHub Releases.
param([switch]$Force)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$bin = Join-Path $root 'bin'
New-Item -ItemType Directory -Path $bin -Force | Out-Null
$headers = @{ 'User-Agent' = 'nova-visuals-bin-updater' }

function Install-ZipTool {
    param([string]$Repo, [string]$AssetRegex, [string]$ExeName)
    $rel = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/latest" -Headers $headers
    $tag = $rel.tag_name
    $asset = $rel.assets | Where-Object { $_.name -match $AssetRegex } | Select-Object -First 1
    if (!$asset) { throw "No matching asset in $Repo ($tag) for /$AssetRegex/" }
    $dest = Join-Path $bin $ExeName
    if (!$Force -and (Test-Path -LiteralPath $dest)) {
        $ver = (& $dest --version 2>$null | Select-Object -First 1)
        $clean = $tag.TrimStart('v')
        if ($ver -and $ver.Contains($clean)) {
            Write-Host "$ExeName already up to date ($clean)"
            return
        }
    }
    $tmp = Join-Path ([IO.Path]::GetTempPath()) ("nova-bin-" + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $tmp -Force | Out-Null
    try {
        $zip = Join-Path $tmp $asset.name
        Write-Host "Downloading $Repo $tag ($($asset.name))..."
        Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $zip -Headers $headers
        $unpacked = Join-Path $tmp 'out'
        Expand-Archive -LiteralPath $zip -DestinationPath $unpacked -Force
        $exe = Get-ChildItem -Path $unpacked -Recurse -Filter $ExeName -File | Select-Object -First 1
        if (!$exe) { throw "$ExeName not found inside $($asset.name)" }
        Copy-Item -LiteralPath $exe.FullName -Destination $dest -Force
        Write-Host "Installed $ExeName -> $tag"
    } finally {
        Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue
    }
}

Install-ZipTool -Repo 'BurntSushi/ripgrep' -AssetRegex 'x86_64-pc-windows-msvc\.zip$' -ExeName 'rg.exe'
Install-ZipTool -Repo 'ast-grep/ast-grep' -AssetRegex 'app-x86_64-pc-windows-msvc\.zip$' -ExeName 'ast-grep.exe'
Install-ZipTool -Repo 'rtk-ai/rtk' -AssetRegex 'x86_64-pc-windows-msvc\.zip$' -ExeName 'rtk.exe'
