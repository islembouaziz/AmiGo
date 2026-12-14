# Run only when intentionally refreshing the bundled, SIL-OFL-licensed fonts.
$ErrorActionPreference = 'Stop'
$fontDir = Join-Path (Split-Path -Parent $PSScriptRoot) 'frontend/src/assets/fonts'
New-Item -ItemType Directory -Force -Path $fontDir | Out-Null
$userAgent = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36'
$css = (Invoke-WebRequest 'https://fonts.googleapis.com/css2?family=DM+Sans:wght@400..700&family=Manrope:wght@400..800&display=swap' -UserAgent $userAgent -UseBasicParsing -TimeoutSec 20).Content
$latinBlocks = [regex]::Matches($css, '/\* latin \*/\s*@font-face\s*\{[^}]+\}')
if ($latinBlocks.Count -ne 2) { throw 'Expected two Latin variable-font definitions. No fonts were changed.' }
$sources = @()
foreach ($block in $latinBlocks) {
    $name = if ($block.Value.Contains("'DM Sans'")) { 'dm-sans' } else { 'manrope' }
    $fontUrl = [regex]::Match($block.Value, 'src:\s*url\((https://fonts\.gstatic\.com/[^)]+\.woff2)\)').Groups[1].Value
    if (-not $fontUrl) { throw 'Expected a WOFF2 URL from fonts.gstatic.com.' }
    Invoke-WebRequest $fontUrl -OutFile (Join-Path $fontDir "$name-latin.woff2") -UseBasicParsing -TimeoutSec 20
    $licenseName = if ($name -eq 'dm-sans') { 'dmsans' } else { 'manrope' }
    Invoke-WebRequest "https://raw.githubusercontent.com/google/fonts/main/ofl/$licenseName/OFL.txt" -OutFile (Join-Path $fontDir "$name-OFL.txt") -UseBasicParsing -TimeoutSec 20
    $sources += "$name : $fontUrl"
}
$sources | Set-Content -LiteralPath (Join-Path $fontDir 'SOURCES.txt') -Encoding UTF8
Get-ChildItem -LiteralPath $fontDir | Select-Object Name,Length
