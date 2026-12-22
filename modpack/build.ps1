# Fabrique les quatre .mrpack du Gamble dans build\modpack.
# Usage : .\modpack\build.ps1 -Jar <cobblemongamble.jar> -PixelArt <pokemon-pixel-art.zip> -Logo <gamble.png>
param(
    [Parameter(Mandatory)][string]$Jar,
    [Parameter(Mandatory)][string]$PixelArt,
    [Parameter(Mandatory)][string]$Logo
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$out = Join-Path $PSScriptRoot '..\build\modpack'
New-Item -ItemType Directory -Force $out | Out-Null
$out = (Resolve-Path $out).Path

foreach ($pack in 'tournage', 'apres-record', 'lunar-tournage', 'lunar-apres-record') {
    $src = Join-Path $PSScriptRoot $pack
    # Les chemins d'un .mrpack doivent utiliser "/" : Compress-Archive ne le garantit pas.
    $entries = [ordered]@{
        'modrinth.index.json'                           = Join-Path $src 'modrinth.index.json'
        'overrides/options.txt'                         = Join-Path $src 'options.txt'
        'overrides/config/iris.properties'              = Join-Path $PSScriptRoot 'config\iris.properties'
        'overrides/config/DistantHorizons.toml'         = Join-Path $PSScriptRoot 'config\DistantHorizons.toml'
        'overrides/icon.png'                            = $Logo
        'overrides/resourcepacks/pokemon-pixel-art.zip' = $PixelArt
        "overrides/mods/$(Split-Path $Jar -Leaf)"       = $Jar
    }
    $file = Join-Path $out "gamble-$pack.mrpack"
    if (Test-Path $file) { Remove-Item $file }
    $zip = [System.IO.Compression.ZipFile]::Open($file, 'Create')
    try {
        foreach ($name in $entries.Keys) {
            $path = (Resolve-Path $entries[$name]).Path
            [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $path, $name) | Out-Null
        }
    } finally {
        $zip.Dispose()
    }
    Write-Host "$file"
}
