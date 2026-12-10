param(
  [string]$Collection = 'postman/Achat-Automated-Scenarios.postman_collection.json',
  [string]$Environment = 'postman/Achat-Automated-Scenarios.postman_environment.json',
  [string]$ReportDir = 'monitoring/evidence/newman',
  [switch]$UseGlobalNewman
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$collectionPath = Join-Path $root $Collection
$envPath = Join-Path $root $Environment
$reportPath = Join-Path $root $ReportDir
New-Item -ItemType Directory -Force -Path $reportPath | Out-Null

if (-not (Test-Path $collectionPath)) { throw "Collection not found: $collectionPath" }
if (-not (Test-Path $envPath)) { throw "Environment not found: $envPath" }

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$jsonReport = Join-Path $reportPath "newman-$stamp.json"
$htmlReport = Join-Path $reportPath "newman-$stamp.html"

$newman = if ($UseGlobalNewman) { 'newman' } else { 'npx' }
# npx must install the HTML reporter next to Newman, otherwise the htmlextra
# reporter cannot be resolved at runtime.
$prefix = if ($UseGlobalNewman) { @() } else { @('--yes','--package','newman','--package','newman-reporter-htmlextra','newman') }

Write-Host "Running Newman collection: $collectionPath" -ForegroundColor Cyan
& $newman @prefix run $collectionPath -e $envPath `
  --reporters cli,json,htmlextra `
  --reporter-json-export $jsonReport `
  --reporter-htmlextra-export $htmlReport `
  --reporter-htmlextra-title 'Achat Automated Scenarios'

$code = $LASTEXITCODE
if (Test-Path $jsonReport) { Write-Host "JSON report: $jsonReport" -ForegroundColor Green }
if (Test-Path $htmlReport) { Write-Host "HTML report: $htmlReport" -ForegroundColor Green }
exit $code
