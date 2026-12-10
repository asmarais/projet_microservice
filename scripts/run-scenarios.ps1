param(
  [string]$Scenario = 'status',
  [string]$Target = 'mysql-procurement',
  [switch]$List,
  [switch]$Json
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'scenarios.ps1')

if ($List) {
  Get-DemoScenarios | Select-Object id,label,description | Format-Table -AutoSize -Wrap
  exit 0
}

$allowed = @((Get-DemoScenarios | ForEach-Object { $_.id }) + 'all')
if ($allowed -notcontains $Scenario) {
  Write-Error "Unknown scenario '$Scenario'. Use -List to see options."
}

$toRun = @()
if ($Scenario -eq 'all') {
  # Safe default set (no disruptive actions). Disruptive ones must be run explicitly.
  $toRun = @('status','happy-path','cqrs-lifecycle','load-balancing','bad-request-no-retry','rate-limiter-burst','observability')
} else {
  $toRun = @($Scenario)
}

$results = @()
foreach ($s in $toRun) {
  Write-Host "=== Running scenario: $s ===" -ForegroundColor Cyan
  $res = Invoke-DemoScenario -Name $s -Target $Target
  $results += $res
  $color = if ($res.status -eq 'PASS') { 'Green' } else { 'Red' }
  Write-Host "[$($res.status)] $($res.name): $($res.summary)" -ForegroundColor $color
  Write-Host "Evidence: $($res.evidenceFile)"
}

if ($Json) {
  $results | ConvertTo-Json -Depth 20
} else {
  foreach ($res in $results) {
    Write-Host ""
    Write-Host "--- $($res.name) ---" -ForegroundColor Yellow
    $res.checks | ForEach-Object {
      $mark = if ($_.passed) { '[PASS]' } else { '[FAIL]' }
      Write-Host " $mark $($_.name) - $($_.details)"
    }
    if ($res.errors.Count -gt 0) {
      Write-Host " Errors:" -ForegroundColor Red
      $res.errors | ForEach-Object { Write-Host "  - $_" -ForegroundColor Red }
    }
  }
}

if (@($results | Where-Object { $_.status -ne 'PASS' }).Count -gt 0) { exit 1 }
exit 0
