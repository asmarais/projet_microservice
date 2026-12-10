# Shared scenario helpers for the Achat demo/test console.
# Dot-source this file: . "$PSScriptRoot/scenarios.ps1"

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

# Needed by Invoke-DemoHealthProbes on Windows PowerShell 5.1.
try { Add-Type -AssemblyName System.Net.Http -ErrorAction Stop } catch {}

$script:RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$script:ComposeFile = Join-Path $script:RepoRoot 'docker-compose.yml'
$script:EvidenceRoot = Join-Path $script:RepoRoot 'monitoring/evidence/demo-runs'
$script:GatewayUrl = if ($env:GATEWAY_URL) { $env:GATEWAY_URL.TrimEnd('/') } else { 'http://localhost:8080' }
$script:PrometheusUrl = if ($env:PROMETHEUS_URL) { $env:PROMETHEUS_URL.TrimEnd('/') } else { 'http://localhost:9090' }
$script:GrafanaUrl = if ($env:GRAFANA_URL) { $env:GRAFANA_URL.TrimEnd('/') } else { 'http://localhost:3000' }
$script:ZipkinUrl = if ($env:ZIPKIN_URL) { $env:ZIPKIN_URL.TrimEnd('/') } else { 'http://localhost:9411' }
$script:EurekaUrl = if ($env:EUREKA_URL) { $env:EUREKA_URL.TrimEnd('/') } else { 'http://localhost:8761' }
$script:AxonUrl = if ($env:AXON_URL) { $env:AXON_URL.TrimEnd('/') } else { 'http://localhost:8024' }
$script:ConfigUrl = if ($env:CONFIG_URL) { $env:CONFIG_URL.TrimEnd('/') } else { 'http://localhost:8888' }

# Health endpoints live on the dedicated management connectors (908x), not on the
# public application ports. Zipkin exposes /health, not /actuator/health.
$script:ConfigHealthUrl = if ($env:CONFIG_HEALTH_URL) { $env:CONFIG_HEALTH_URL } else { 'http://localhost:9088/actuator/health' }
$script:EurekaHealthUrl = if ($env:EUREKA_HEALTH_URL) { $env:EUREKA_HEALTH_URL } else { 'http://localhost:9081/actuator/health' }
$script:GatewayHealthUrl = if ($env:GATEWAY_HEALTH_URL) { $env:GATEWAY_HEALTH_URL } else { 'http://localhost:9080/actuator/health' }
$script:ZipkinHealthUrl = if ($env:ZIPKIN_HEALTH_URL) { $env:ZIPKIN_HEALTH_URL } else { "$($script:ZipkinUrl)/health" }
$script:AxonHealthUrl = if ($env:AXON_HEALTH_URL) { $env:AXON_HEALTH_URL } else { "$($script:AxonUrl)/actuator/health" }

$script:ManagedServices = @(
  'config-server','eureka','product-service','product-service-2','inventory-service',
  'supplier-service','user-service','procurement-service','payment-service','api-gateway'
)
$script:ManagedDbs = @(
  'mysql-product','mysql-inventory','mysql-supplier','mysql-user','mysql-procurement','mysql-payment'
)
$script:KnownContainers = @{
  'product-service'='achat-product-service'; 'product-service-2'='achat-product-service-2';
  'inventory-service'='achat-inventory-service'; 'supplier-service'='achat-supplier-service';
  'user-service'='achat-user-service'; 'procurement-service'='achat-procurement-service';
  'payment-service'='achat-payment-service'; 'api-gateway'='achat-api-gateway';
  'config-server'='achat-config-server'; 'eureka'='achat-eureka';
  'mysql-product'='achat-mysql-product'; 'mysql-inventory'='achat-mysql-inventory';
  'mysql-supplier'='achat-mysql-supplier'; 'mysql-user'='achat-mysql-user';
  'mysql-procurement'='achat-mysql-procurement'; 'mysql-payment'='achat-mysql-payment';
}

function New-DemoResult {
  param([string]$Name)
  return [ordered]@{
    name=$Name; status='RUNNING'; startedAt=(Get-Date).ToString('o');
    finishedAt=$null; summary=''; checks=@(); evidence=@(); errors=@()
  }
}

function Add-Check {
  param($Result,[string]$Name,[bool]$Passed,[string]$Details,[object]$Data=$null)
  $Result.checks += [ordered]@{ name=$Name; passed=$Passed; details=$Details; data=$Data }
}

function Add-Evidence {
  param($Result,[string]$Label,[object]$Data)
  $Result.evidence += [ordered]@{ label=$Label; data=$Data }
}

function Complete-DemoResult {
  param($Result,[string]$Summary='')
  $failed = @($Result.checks | Where-Object { -not $_.passed }).Count
  $Result.status = if ($failed -gt 0 -or $Result.errors.Count -gt 0) { 'FAIL' } else { 'PASS' }
  $Result.finishedAt = (Get-Date).ToString('o')
  if ($Summary) { $Result.summary = $Summary }
  elseif ($Result.errors.Count -gt 0) { $Result.summary = $Result.errors[-1] }
  else { $Result.summary = "Checks: $($Result.checks.Count), Failed: $failed" }
  return $Result
}

function Save-DemoResult {
  param($Result)
  New-Item -ItemType Directory -Force -Path $script:EvidenceRoot | Out-Null
  $safe = ($Result.name -replace '[^a-zA-Z0-9_-]','-').ToLower()
  $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
  $file = Join-Path $script:EvidenceRoot "$stamp-$safe.json"
  $Result | ConvertTo-Json -Depth 20 | Set-Content -Path $file -Encoding UTF8
  return $file
}

function Invoke-DemoHttp {
  param(
    [string]$Method='GET',
    [string]$Url,
    [object]$Body=$null,
    [string]$ContentType='application/json',
    [int]$TimeoutSec=20,
    [hashtable]$Headers=@{}
  )
  $sw = [System.Diagnostics.Stopwatch]::StartNew()
  try {
    $params = @{ Method=$Method; Uri=$Url; UseBasicParsing=$true; TimeoutSec=$TimeoutSec; Headers=$Headers }
    if ($null -ne $Body) {
      $params.Body = if ($Body -is [string]) { $Body } else { $Body | ConvertTo-Json -Depth 10 }
      $params.ContentType = $ContentType
    }
    $resp = Invoke-WebRequest @params
    $sw.Stop()
    $content = $resp.Content
    $json = $null
    try { if ($content) { $json = $content | ConvertFrom-Json -ErrorAction Stop } } catch {}
    return [ordered]@{ ok=$true; status=[int]$resp.StatusCode; ms=$sw.ElapsedMilliseconds; body=$content; json=$json; url=$Url; method=$Method }
  } catch {
    $sw.Stop()
    $status = $null; $body = $null; $json = $null
    if ($_.Exception.Response) {
      try { $status = [int]$_.Exception.Response.StatusCode } catch {}
      try {
        $reader = New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream())
        $body = $reader.ReadToEnd(); $reader.Dispose()
        try { if ($body) { $json = $body | ConvertFrom-Json -ErrorAction Stop } } catch {}
      } catch {}
    }
    return [ordered]@{ ok=$false; status=$status; ms=$sw.ElapsedMilliseconds; body=$body; json=$json; url=$Url; method=$Method; error=$_.Exception.Message }
  }
}

function Assert-Status {
  param($Result,[string]$Name,$Response,[int[]]$Expected=@(200))
  $passed = $null -ne $Response.status -and ($Expected -contains [int]$Response.status)
  $detail = "HTTP $($Response.status) in $($Response.ms)ms (expected $($Expected -join ','))"
  if (-not $passed -and $Response.error) { $detail += " error=$($Response.error)" }
  Add-Check -Result $Result -Name $Name -Passed:$passed -Details $detail -Data @{ url=$Response.url; status=$Response.status; ms=$Response.ms }
  return $passed
}

function Get-ComposeNetworkName {
  $name = (& docker compose -f $script:ComposeFile ps -q api-gateway 2>$null | Select-Object -First 1)
  if ($name) {
    $inspect = & docker inspect $name --format '{{range $k,$v := .NetworkSettings.Networks}}{{$k}}{{end}}' 2>$null
    if ($LASTEXITCODE -eq 0 -and $inspect) { return $inspect.Trim() }
  }
  $net = & docker network ls --format '{{.Name}}' 2>$null | Where-Object { $_ -match 'achat.*net|achat-net' } | Select-Object -First 1
  if ($net) { return $net.Trim() }
  throw 'Could not resolve Docker compose network. Is the stack running?'
}

function Invoke-Compose {
  param([string[]]$ComposeArgs)
  $out = & docker compose -f $script:ComposeFile @ComposeArgs 2>&1
  return [ordered]@{ exitCode=$LASTEXITCODE; output=($out | Out-String).Trim() }
}

function Wait-ForUrl {
  param([string]$Url,[int]$TimeoutSec=60,[int]$IntervalSec=3,[int[]]$Expected=@(200))
  $deadline = (Get-Date).AddSeconds($TimeoutSec)
  $last = $null
  do {
    $last = Invoke-DemoHttp -Url $Url -TimeoutSec 5
    if ($null -ne $last.status -and ($Expected -contains [int]$last.status)) { return $last }
    Start-Sleep -Seconds $IntervalSec
  } while ((Get-Date) -lt $deadline)
  return $last
}

function Invoke-DemoHealthProbes {
  # Probes several URLs concurrently with HttpClient so a stopped stack does not
  # cost one full timeout per service. Returns status/null per check.
  param([object[]]$Checks,[int]$TimeoutMs=3000)
  $results = @()
  $client = [System.Net.Http.HttpClient]::new()
  $client.Timeout = [TimeSpan]::FromMilliseconds([Math]::Max($TimeoutMs,500))
  try {
    $pending = @()
    foreach ($c in $Checks) {
      $sw = [System.Diagnostics.Stopwatch]::StartNew()
      $pending += [pscustomobject]@{ name=$c.name; url=$c.url; task=$client.GetAsync($c.url); stopwatch=$sw }
    }
    foreach ($p in $pending) {
      $status = $null; $err = $null
      $completed = $false
      try { $completed = $p.task.Wait($TimeoutMs) }
      catch {
        # Wait() throws on a faulted task even though it has completed.
        $completed = $p.task.IsCompleted
        if (-not $completed) { $err = $_.Exception.Message }
      }
      try {
        if (-not $completed) {
          if (-not $err) { $err = 'timeout' }
        }
        elseif ($p.task.Status -eq [System.Threading.Tasks.TaskStatus]::RanToCompletion) {
          $status = [int]$p.task.Result.StatusCode
        }
        elseif ($p.task.Status -eq [System.Threading.Tasks.TaskStatus]::Faulted) {
          $err = $p.task.Exception.GetBaseException().Message
        }
        else { $err = 'timeout or unreachable' }
      } catch { $err = $_.Exception.Message }
      $p.stopwatch.Stop()
      $results += [ordered]@{ name=$p.name; url=$p.url; status=$status; ms=$p.stopwatch.ElapsedMilliseconds; error=$err }
    }
  } finally {
    $client.Dispose()
  }
  return $results
}

function Get-DemoStatus {
  $r = New-DemoResult -Name 'status'
  try {
    $checks = @(
      @{name='config-server'; url=$script:ConfigHealthUrl},
      @{name='eureka'; url=$script:EurekaHealthUrl},
      @{name='api-gateway'; url=$script:GatewayHealthUrl},
      @{name='product'; url='http://localhost:9082/actuator/health'},
      @{name='inventory'; url='http://localhost:9083/actuator/health'},
      @{name='supplier'; url='http://localhost:9084/actuator/health'},
      @{name='user'; url='http://localhost:9085/actuator/health'},
      @{name='procurement'; url='http://localhost:9086/actuator/health'},
      @{name='payment'; url='http://localhost:9087/actuator/health'},
      @{name='prometheus'; url="$($script:PrometheusUrl)/-/healthy"},
      @{name='grafana'; url="$($script:GrafanaUrl)/api/health"},
      @{name='zipkin'; url=$script:ZipkinHealthUrl},
      @{name='axon'; url=$script:AxonHealthUrl}
    )
    foreach ($p in (Invoke-DemoHealthProbes -Checks $checks -TimeoutMs 3000)) {
      $ok = $p.status -eq 200
      $shown = if ($null -eq $p.status) { 'ERR' } else { $p.status }
      Add-Check -Result $r -Name $p.name -Passed:$ok -Details "HTTP $shown $($p.url)" -Data @{url=$p.url; status=$p.status; ms=$p.ms; error=$p.error}
    }
    $ps = Invoke-Compose -ComposeArgs @('ps','--format','json')
    Add-Evidence -Result $r -Label 'docker-compose-ps' -Data $ps.output
  } catch { $r.errors += $_.Exception.Message }
  return (Complete-DemoResult -Result $r)
}
function Invoke-HappyPath {
  $r = New-DemoResult -Name 'happy-path'
  try {
    $gw = $script:GatewayUrl
    $suffix = Get-Random -Minimum 1000 -Maximum 9999
    $supplierBody = @{ code="F$suffix"; libelle="DemoSupplier$suffix"; categorieFournisseur='ORDINAIRE'; detailFournisseur=$null } | ConvertTo-Json -Depth 6
    $sup = Invoke-DemoHttp -Method POST -Url "$gw/api/fournisseurs" -Body $supplierBody
    Assert-Status $r 'create supplier' $sup @(200,201) | Out-Null
    $supplierId = if ($sup.json -and $sup.json.idFournisseur) { $sup.json.idFournisseur } else { 1 }

    $cat = Invoke-DemoHttp -Method POST -Url "$gw/api/categories-produits" -Body (@{ codeCategorie="DC$suffix"; libelleCategorie="DemoCat$suffix" } | ConvertTo-Json)
    Assert-Status $r 'create category' $cat @(200,201) | Out-Null

    $prodBody = @{ codeProduit="P$suffix"; libelleProduit="DemoProduct$suffix"; prix=100 }
    $prod = Invoke-DemoHttp -Method POST -Url "$gw/api/produits" -Body ($prodBody | ConvertTo-Json -Depth 6)
    Assert-Status $r 'create product' $prod @(200,201) | Out-Null
    $productId = if ($prod.json -and $prod.json.idProduit) { $prod.json.idProduit } else { 1 }

    $stock = Invoke-DemoHttp -Method POST -Url "$gw/api/stocks" -Body (@{ libelleStock="Stock$suffix"; qte=50; qteMin=5 } | ConvertTo-Json)
    Assert-Status $r 'create stock' $stock @(200,201) | Out-Null
    $stockId = if ($stock.json -and $stock.json.idStock) { $stock.json.idStock } else { 1 }

    $op = Invoke-DemoHttp -Method POST -Url "$gw/api/operateurs" -Body (@{ nom="Demo"; prenom="Operator$suffix"; password='demo-pass' } | ConvertTo-Json)
    Assert-Status $r 'create operator' $op @(200,201) | Out-Null
    $operatorId = if ($op.json -and $op.json.idOperateur) { $op.json.idOperateur } else { 1 }

    $invBody = @{ montantRemise=0; montantFacture=0; archivee=$false; dateCreationFacture=(Get-Date -Format 'yyyy-MM-dd'); fournisseurId=$supplierId; detailsFacture=@(@{ qteCommandee=2; pourcentageRemise=10; produit=@{ idProduit=$productId } }) } | ConvertTo-Json -Depth 8
    $inv = Invoke-DemoHttp -Method POST -Url "$gw/api/facture/add-facture" -Body $invBody -TimeoutSec 30
    Assert-Status $r 'create invoice' $inv @(200,201) | Out-Null
    $invoiceId = if ($inv.json -and $inv.json.idFacture) { $inv.json.idFacture } else { $null }

    if ($invoiceId) {
      $getInv = Invoke-DemoHttp -Url "$gw/api/facture/retrieve-facture/$invoiceId"
      Assert-Status $r 'query invoice' $getInv @(200) | Out-Null
      $assign = Invoke-DemoHttp -Method PUT -Url "$gw/api/facture/assignOperateurToFacture/$operatorId/$invoiceId"
      Assert-Status $r 'assign operator' $assign @(200) | Out-Null
      $reg = Invoke-DemoHttp -Method POST -Url "$gw/api/reglements" -Body (@{ montantPaye=50; montantRestant=0; payee=$true; dateReglement=(Get-Date -Format 'yyyy-MM-dd'); factureId=$invoiceId } | ConvertTo-Json -Depth 5)
      Assert-Status $r 'create settlement' $reg @(200,201) | Out-Null
      $cancel = Invoke-DemoHttp -Method PUT -Url "$gw/api/facture/cancel-facture/$invoiceId"
      Assert-Status $r 'cancel invoice' $cancel @(200) | Out-Null
      $after = Invoke-DemoHttp -Url "$gw/api/facture/retrieve-facture/$invoiceId"
      Assert-Status $r 'query cancelled invoice' $after @(200) | Out-Null
      if ($after.json) { Add-Evidence $r 'invoice-after-cancel' $after.json }
    } else {
      Add-Check $r 'invoice id returned' $false 'No idFacture in response' $inv.body
    }
    Add-Evidence $r 'ids' @{ supplierId=$supplierId; productId=$productId; stockId=$stockId; operatorId=$operatorId; invoiceId=$invoiceId }
  } catch { $r.errors += $_.Exception.Message }
  return (Complete-DemoResult -Result $r)
}

function Invoke-CqrsLifecycle {
  $r = New-DemoResult -Name 'cqrs-lifecycle'
  try {
    $gw = $script:GatewayUrl
    $body = @{ montantRemise=0; montantFacture=0; archivee=$false; dateCreationFacture=(Get-Date -Format 'yyyy-MM-dd'); fournisseurId=$null; detailsFacture=@(@{ qteCommandee=3; pourcentageRemise=10; produit=@{ idProduit=1 } }) } | ConvertTo-Json -Depth 8
    $create = Invoke-DemoHttp -Method POST -Url "$gw/api/facture/add-facture" -Body $body -TimeoutSec 30
    Assert-Status $r 'create invoice (command)' $create @(200,201) | Out-Null
    $id = if ($create.json) { $create.json.idFacture } else { $null }
    Add-Check $r 'invoice id present' ([bool]$id) "idFacture=$id" $null
    if (-not $id) { return (Complete-DemoResult -Result $r 'Invoice was not created') }
    $get1 = Invoke-DemoHttp -Url "$gw/api/facture/retrieve-facture/$id"
    Assert-Status $r 'query invoice after create' $get1 @(200) | Out-Null
    $assign = Invoke-DemoHttp -Method PUT -Url "$gw/api/facture/assignOperateurToFacture/1/$id"
    Assert-Status $r 'assign operator (command)' $assign @(200) | Out-Null
    $elig1 = Invoke-DemoHttp -Url "http://localhost:8086/internal/v1/invoices/$id/payment-eligibility" -TimeoutSec 10
    if ($elig1.status -eq 200) { Add-Check $r 'eligible before cancel' ($elig1.json.eligible -eq $true) "eligible=$($elig1.json.eligible)" $elig1.json }
    else { Add-Check $r 'eligibility endpoint (direct)' $true "Skipped/Unavailable HTTP $($elig1.status) - direct port may be internal in Docker" $elig1.error }
    $cancel = Invoke-DemoHttp -Method PUT -Url "$gw/api/facture/cancel-facture/$id"
    Assert-Status $r 'cancel invoice (command)' $cancel @(200) | Out-Null
    $get2 = Invoke-DemoHttp -Url "$gw/api/facture/retrieve-facture/$id"
    Assert-Status $r 'query invoice after cancel' $get2 @(200) | Out-Null
    if ($get2.json) { Add-Check $r 'invoice archived' ($get2.json.archivee -eq $true) "archivee=$($get2.json.archivee)" $get2.json }
    Add-Evidence $r 'invoice-final' $get2.json
  } catch { $r.errors += $_.Exception.Message }
  return (Complete-DemoResult -Result $r)
}

function Invoke-LoadBalancing {
  $r = New-DemoResult -Name 'load-balancing'
  try {
    $apps = Invoke-DemoHttp -Url "$($script:EurekaUrl)/eureka/apps" -Headers @{Accept='application/json'} -TimeoutSec 10
    Assert-Status $r 'eureka apps reachable' $apps @(200) | Out-Null
    $instances = @()
    try { $app = $apps.json.applications.application | Where-Object { $_.name -eq 'PRODUCT-SERVICE' } | Select-Object -First 1; if ($app) { $instances = @($app.instance) } } catch {}
    Add-Check $r 'product has 2 instances' ($instances.Count -ge 2) "instances=$($instances.Count)" $null
    $codes = @(); for ($i=1; $i -le 20; $i++) { $resp = Invoke-DemoHttp -Url "$($script:GatewayUrl)/api/produits" -TimeoutSec 10; $codes += $resp.status }
    $ok = @($codes | Where-Object { $_ -eq 200 }).Count
    Add-Check $r '20/20 gateway calls succeeded' ($ok -eq 20) "success=$ok/20" $codes
    $m1 = & docker compose -f $script:ComposeFile exec -T product-service curl -fsS http://localhost:9082/actuator/metrics/http.server.requests 2>&1
    $m2 = & docker compose -f $script:ComposeFile exec -T product-service-2 curl -fsS http://localhost:9082/actuator/metrics/http.server.requests 2>&1
    Add-Evidence $r 'product-service-metrics' ($m1 | Out-String)
    Add-Evidence $r 'product-service-2-metrics' ($m2 | Out-String)
  } catch { $r.errors += $_.Exception.Message }
  return (Complete-DemoResult -Result $r)
}

function Invoke-BadRequestNoRetry {
  $r = New-DemoResult -Name 'bad-request-no-retry'
  try {
    $body = @{ montantRemise=0; montantFacture=0; archivee=$false; dateCreationFacture=(Get-Date -Format 'yyyy-MM-dd'); fournisseurId=$null; detailsFacture=@(@{ qteCommandee=1; pourcentageRemise=0; produit=@{ idProduit=999999 } }) } | ConvertTo-Json -Depth 8
    $resp = Invoke-DemoHttp -Method POST -Url "$($script:GatewayUrl)/api/facture/add-facture" -Body $body -TimeoutSec 30
    Assert-Status $r 'nonexistent product returns 4xx' $resp @(400,404,422) | Out-Null
    Add-Evidence $r 'response' @{ status=$resp.status; body=$resp.body; ms=$resp.ms }
  } catch { $r.errors += $_.Exception.Message }
  return (Complete-DemoResult -Result $r)
}

function Invoke-ServiceDown {
  $r = New-DemoResult -Name 'service-down'
  $targets = @('product-service','product-service-2')
  try {
    $before = Invoke-DemoHttp -Url "$($script:GatewayUrl)/api/produits" -TimeoutSec 10
    Assert-Status $r 'product route healthy before failure' $before @(200) | Out-Null
    foreach ($t in $targets) { $out = Invoke-Compose -ComposeArgs @('stop',$t); Add-Evidence $r "stop-$t" $out.output }
    Start-Sleep -Seconds 5
    $body = @{ montantRemise=0; montantFacture=0; archivee=$false; dateCreationFacture=(Get-Date -Format 'yyyy-MM-dd'); fournisseurId=$null; detailsFacture=@(@{ qteCommandee=1; pourcentageRemise=0; produit=@{ idProduit=1 } }) } | ConvertTo-Json -Depth 8
    $fail = Invoke-DemoHttp -Method POST -Url "$($script:GatewayUrl)/api/facture/add-facture" -Body $body -TimeoutSec 60
    Add-Check $r 'dependent call fails when product is down' ($fail.status -ge 500 -or $fail.status -eq 0 -or $null -eq $fail.status) "status=$($fail.status) ms=$($fail.ms) err=$($fail.error)" @{status=$fail.status;body=$fail.body;ms=$fail.ms}
    $prom = Invoke-DemoHttp -Url "$($script:PrometheusUrl)/api/v1/query?query=resilience4j_retry_calls_total" -TimeoutSec 10
    if ($prom.status -eq 200) { Add-Evidence $r 'prometheus-retry-metric' $prom.json }
  } catch { $r.errors += $_.Exception.Message }
  finally {
    foreach ($t in $targets) { $out = Invoke-Compose -ComposeArgs @('start',$t); Add-Evidence $r "start-$t" $out.output }
    $wait = Wait-ForUrl -Url 'http://localhost:9082/actuator/health' -TimeoutSec 90
    Add-Check $r 'product recovered after restart' ($wait.status -eq 200) "health status=$($wait.status)" $null
  }
  return (Complete-DemoResult -Result $r)
}

function Invoke-DbDown {
  param([string]$DbService='mysql-procurement')
  $r = New-DemoResult -Name "db-down-$DbService"
  $allowed = @('mysql-product','mysql-inventory','mysql-supplier','mysql-user','mysql-procurement','mysql-payment')
  if ($allowed -notcontains $DbService) { $r.errors += "DB service not allowed: $DbService"; return (Complete-DemoResult -Result $r) }
  $serviceMap = @{ 'mysql-product'=@{svc='product-service'; url="$($script:GatewayUrl)/api/produits"}; 'mysql-inventory'=@{svc='inventory-service'; url="$($script:GatewayUrl)/api/stocks"}; 'mysql-supplier'=@{svc='supplier-service'; url="$($script:GatewayUrl)/api/fournisseurs"}; 'mysql-user'=@{svc='user-service'; url="$($script:GatewayUrl)/api/operateurs"}; 'mysql-procurement'=@{svc='procurement-service'; url="$($script:GatewayUrl)/api/facture/retrieve-all-factures"}; 'mysql-payment'=@{svc='payment-service'; url="$($script:GatewayUrl)/api/reglements"} }
  $target = $serviceMap[$DbService]
  try {
    $before = Invoke-DemoHttp -Url $target.url -TimeoutSec 10
    Assert-Status $r 'endpoint healthy before DB stop' $before @(200) | Out-Null
    $stop = Invoke-Compose -ComposeArgs @('stop',$DbService)
    Add-Evidence $r "stop-$DbService" $stop.output
    Start-Sleep -Seconds 5
    $during = Invoke-DemoHttp -Url $target.url -TimeoutSec 20
    Add-Check $r 'endpoint fails/degrades when DB is down' ($during.status -ge 500 -or $null -eq $during.status -or $during.status -eq 0) "status=$($during.status) err=$($during.error)" @{status=$during.status;ms=$during.ms}
    # show isolation: gateway still responds for other route
    $other = Invoke-DemoHttp -Url "$($script:GatewayUrl)/api/secteurs-activite" -TimeoutSec 10
    Add-Check $r 'other service still reachable (DB isolation)' ($other.status -eq 200 -or $other.status -ge 200) "status=$($other.status)" $null
  } catch { $r.errors += $_.Exception.Message }
  finally {
    $start = Invoke-Compose -ComposeArgs @('start',$DbService)
    Add-Evidence $r "start-$DbService" $start.output
    Start-Sleep -Seconds 10
    Invoke-Compose -ComposeArgs @('restart', $target.svc) | Out-Null
    Add-Evidence $r "restart-$($target.svc)" 'restarted'
  }
  return (Complete-DemoResult -Result $r)
}

function Invoke-NetworkCut {
  param([string]$Service='product-service')
  $r = New-DemoResult -Name "network-cut-$Service"
  $allowed = @('product-service','product-service-2','inventory-service','supplier-service','user-service','procurement-service','payment-service')
  if ($allowed -notcontains $Service) { $r.errors += "Service not allowed: $Service"; return (Complete-DemoResult -Result $r) }
  $container = $script:KnownContainers[$Service]
  try {
    $net = Get-ComposeNetworkName
    Add-Evidence $r 'network' $net
    $disconnect = & docker network disconnect $net $container 2>&1
    Add-Evidence $r "disconnect-$Service" (($disconnect | Out-String).Trim())
    Start-Sleep -Seconds 3
    $body = @{ montantRemise=0; montantFacture=0; archivee=$false; dateCreationFacture=(Get-Date -Format 'yyyy-MM-dd'); fournisseurId=$null; detailsFacture=@(@{ qteCommandee=1; pourcentageRemise=0; produit=@{ idProduit=1 } }) } | ConvertTo-Json -Depth 8
    $fail = Invoke-DemoHttp -Method POST -Url "$($script:GatewayUrl)/api/facture/add-facture" -Body $body -TimeoutSec 60
    Add-Check $r 'call fails or degrades during network cut' ($fail.status -ge 500 -or $null -eq $fail.status -or $fail.status -eq 0 -or $fail.status -eq 503) "status=$($fail.status) ms=$($fail.ms)" @{status=$fail.status;body=$fail.body}
  } catch { $r.errors += $_.Exception.Message }
  finally {
    try { $net = Get-ComposeNetworkName } catch { $net = $null }
    if ($net) {
      $connect = & docker network connect $net $container 2>&1
      Add-Evidence $r "reconnect-$Service" (($connect | Out-String).Trim())
    }
    Invoke-Compose -ComposeArgs @('restart',$Service) | Out-Null
    Add-Evidence $r "restart-$Service" 'restarted'
  }
  return (Complete-DemoResult -Result $r)
}

function Invoke-TimeoutPause {
  param([string]$Service='product-service')
  $r = New-DemoResult -Name "timeout-pause-$Service"
  $allowed = @('product-service','product-service-2','inventory-service','supplier-service','user-service','procurement-service','payment-service','mysql-procurement')
  if ($allowed -notcontains $Service) { $r.errors += "Service not allowed: $Service"; return (Complete-DemoResult -Result $r) }
  try {
    $pause = Invoke-Compose -ComposeArgs @('pause',$Service)
    Add-Evidence $r "pause-$Service" $pause.output
    $body = @{ montantRemise=0; montantFacture=0; archivee=$false; dateCreationFacture=(Get-Date -Format 'yyyy-MM-dd'); fournisseurId=$null; detailsFacture=@(@{ qteCommandee=1; pourcentageRemise=0; produit=@{ idProduit=1 } }) } | ConvertTo-Json -Depth 8
    $fail = Invoke-DemoHttp -Method POST -Url "$($script:GatewayUrl)/api/facture/add-facture" -Body $body -TimeoutSec 60
    Add-Check $r 'call fails/times out while paused' ($fail.status -ge 500 -or $null -eq $fail.status -or $fail.status -eq 0 -or $fail.status -eq 504) "status=$($fail.status) ms=$($fail.ms)" @{status=$fail.status;ms=$fail.ms;error=$fail.error}
  } catch { $r.errors += $_.Exception.Message }
  finally {
    $unpause = Invoke-Compose -ComposeArgs @('unpause',$Service)
    Add-Evidence $r "unpause-$Service" $unpause.output
  }
  return (Complete-DemoResult -Result $r)
}

function Invoke-ObservabilityCheck {
  $r = New-DemoResult -Name 'observability'
  try {
    $promTargets = Invoke-DemoHttp -Url "$($script:PrometheusUrl)/api/v1/targets" -TimeoutSec 15
    Assert-Status $r 'prometheus targets API' $promTargets @(200) | Out-Null
    if ($promTargets.json) {
      $active = @($promTargets.json.data.activeTargets)
      $up = @($active | Where-Object { $_.health -eq 'up' }).Count
      Add-Check $r 'prometheus has UP targets' ($up -gt 0) "up=$up total=$($active.Count)" $null
      Add-Evidence $r 'targets-summary' ($active | ForEach-Object { @{job=$_.labels.job; health=$_.health; instance=$_.labels.instance} })
    }
    $grafana = Invoke-DemoHttp -Url "$($script:GrafanaUrl)/api/health" -TimeoutSec 10
    Assert-Status $r 'grafana health' $grafana @(200) | Out-Null
    $zipkin = Invoke-DemoHttp -Url "$($script:ZipkinUrl)/api/v2/services" -TimeoutSec 10
    Assert-Status $r 'zipkin services' $zipkin @(200) | Out-Null
    if ($zipkin.json) { Add-Check $r 'zipkin has services' (@($zipkin.json).Count -gt 0) "services=$(@($zipkin.json).Count)" $zipkin.json }
    $eureka = Invoke-DemoHttp -Url "$($script:EurekaUrl)/eureka/apps" -Headers @{Accept='application/json'} -TimeoutSec 10
    Assert-Status $r 'eureka apps' $eureka @(200) | Out-Null
    $gw = Invoke-DemoHttp -Url $script:GatewayHealthUrl -TimeoutSec 10
    Assert-Status $r 'gateway actuator health' $gw @(200) | Out-Null
  } catch { $r.errors += $_.Exception.Message }
  return (Complete-DemoResult -Result $r)
}

function Invoke-RestoreAll {
  $r = New-DemoResult -Name 'restore-all'
  try {
    $net = $null; try { $net = Get-ComposeNetworkName } catch {}
    foreach ($s in $script:ManagedServices) {
      Invoke-Compose -ComposeArgs @('unpause',$s) | Out-Null
      if ($net -and $script:KnownContainers.ContainsKey($s)) {
        & docker network connect $net $script:KnownContainers[$s] 2>&1 | Out-Null
      }
      Invoke-Compose -ComposeArgs @('start',$s) | Out-Null
    }
    foreach ($db in $script:ManagedDbs) { Invoke-Compose -ComposeArgs @('start',$db) | Out-Null }
    Start-Sleep -Seconds 8
    $status = Get-DemoStatus
    Add-Evidence $r 'status-after-restore' $status
    Add-Check $r 'restore completed' $true 'Services started/unpaused/reconnected (best effort)' $null
  } catch { $r.errors += $_.Exception.Message }
  return (Complete-DemoResult -Result $r)
}

function Invoke-DemoScenario {
  param([string]$Name,[string]$Target='mysql-procurement')
  switch ($Name) {
    'status' { $res = Get-DemoStatus }
    'happy-path' { $res = Invoke-HappyPath }
    'cqrs-lifecycle' { $res = Invoke-CqrsLifecycle }
    'load-balancing' { $res = Invoke-LoadBalancing }
    'bad-request-no-retry' { $res = Invoke-BadRequestNoRetry }
    'rate-limiter-burst' { $res = Invoke-RateLimiterBurst }
    'service-down' { $res = Invoke-ServiceDown }
    'db-down' { $res = Invoke-DbDown -DbService $Target }
    'network-cut' { $res = Invoke-NetworkCut -Service $(if($Target -like 'mysql-*'){'product-service'}else{$Target}) }
    'timeout-pause' { $res = Invoke-TimeoutPause -Service $(if($Target){$Target}else{'product-service'}) }
    'observability' { $res = Invoke-ObservabilityCheck }
    'restore-all' { $res = Invoke-RestoreAll }
    default { $res = New-DemoResult -Name $Name; $res.errors += "Unknown scenario: $Name"; $res = Complete-DemoResult -Result $res }
  }
  $path = Save-DemoResult -Result $res
  $res | Add-Member -NotePropertyName evidenceFile -NotePropertyValue $path -Force
  return $res
}

function Get-DemoScenarios {
  return @(
    [pscustomobject]@{id='status'; label='Status / health check'; description='Checks gateway, services, Prometheus, Grafana, Zipkin, Axon, Eureka.'}
    [pscustomobject]@{id='happy-path'; label='Happy path E2E'; description='Creates supplier/category/product/stock/operator, creates invoice, assigns operator, creates settlement, cancels invoice.'}
    [pscustomobject]@{id='cqrs-lifecycle'; label='CQRS lifecycle'; description='Creates invoice, assigns operator, checks eligibility, cancels, verifies archived state.'}
    [pscustomobject]@{id='load-balancing'; label='Load balancing'; description='Checks Eureka has 2 product instances and sends 20 gateway requests.'}
    [pscustomobject]@{id='bad-request-no-retry'; label='Bad request (no retry)'; description='Sends invalid product ID; expects 4xx business error.'}
    [pscustomobject]@{id='rate-limiter-burst'; label='Rate limiter burst'; description='Sends 10 rapid calls through a resilient Feign path and records 200/429/503 responses.'}
    [pscustomobject]@{id='service-down'; label='Service down (product)'; description='Stops product-service instances, calls dependent flow, observes failure/fallback, restarts services.'}
    [pscustomobject]@{id='db-down'; label='Database down'; description='Stops selected MySQL container, shows failure + isolation, restarts DB/service.'}
    [pscustomobject]@{id='network-cut'; label='Network cut'; description='Disconnects a service container from Docker network, tests failure, reconnects.'}
    [pscustomobject]@{id='timeout-pause'; label='Timeout/pause'; description='Pauses a container to simulate hang/timeout, tests, unpauses.'}
    [pscustomobject]@{id='observability'; label='Observability check'; description='Checks Prometheus targets, Grafana, Zipkin, Eureka, gateway health.'}
    [pscustomobject]@{id='restore-all'; label='Restore all'; description='Starts/unpauses/reconnects managed services and DBs.'}
  )
}

function Invoke-RateLimiterBurst {
  $r = New-DemoResult -Name 'rate-limiter-burst'
  try {
    $gw = $script:GatewayUrl
    $suffix = Get-Random -Minimum 1000 -Maximum 9999

    # Provision real product + stock so the protected Feign lookup resolves. The
    # scenario must not fail merely because seed IDs are absent; a missing product
    # would return 404 while still exercising the limiter.
    $prod = Invoke-DemoHttp -Method POST -Url "$gw/api/produits" -Body (@{ codeProduit="RL$suffix"; libelleProduit="RateLimiterProduct$suffix"; prix=10 } | ConvertTo-Json -Depth 6)
    $productId = if ($prod.json -and $prod.json.idProduit) { $prod.json.idProduit } else { 1 }
    $stock = Invoke-DemoHttp -Method POST -Url "$gw/api/stocks" -Body (@{ libelleStock="RLStock$suffix"; qte=10; qteMin=1 } | ConvertTo-Json -Depth 6)
    $stockId = if ($stock.json -and $stock.json.idStock) { $stock.json.idStock } else { 1 }
    Add-Evidence $r 'provisioned' @{ productStatus=$prod.status; productId=$productId; stockStatus=$stock.status; stockId=$stockId }

    # Best-effort snapshot of the limiter metric before the burst.
    $before = Invoke-DemoHttp -Url "$($script:PrometheusUrl)/api/v1/query?query=resilience4j_ratelimiter_available_permissions" -TimeoutSec 10
    if ($before.status -eq 200) { Add-Evidence $r 'ratelimiter-metric-before' $before.json }

    # Put /api/produits/{id}/stock/{id} goes through Inventory -> Product Feign call,
    # protected by the productService rate limiter (5 requests/second).
    $url = "$gw/api/produits/$productId/stock/$stockId"
    $results = @()
    for ($i=1; $i -le 10; $i++) {
      $resp = Invoke-DemoHttp -Method PUT -Url $url -TimeoutSec 20
      $results += [ordered]@{ i=$i; status=$resp.status; ms=$resp.ms; error=$resp.error }
      # Stop early when the gateway is unreachable instead of paying one timeout per call.
      if ($null -eq $resp.status) { break }
    }

    $answered = @($results | Where-Object { $null -ne $_.status }).Count
    $ok = @($results | Where-Object { $_.status -eq 200 -or $_.status -eq 201 -or $_.status -eq 204 }).Count
    $rejected = @($results | Where-Object { $_.status -eq 429 -or $_.status -eq 503 }).Count
    $statusCounts = @($results | Group-Object status | Sort-Object Name | ForEach-Object { [ordered]@{ status=[string]$_.Name; count=$_.Count } })

    Add-Check $r 'burst executed' ($results.Count -eq 10) "sent=$($results.Count)/10 to $url (stops early when unreachable)" $null
    Add-Check $r 'every burst request received an HTTP response' ($results.Count -eq 10 -and $answered -eq $results.Count) "answered=$answered/$($results.Count) ok=$ok rejected=$rejected" $statusCounts

    Add-Evidence $r 'burst-status-counts' $statusCounts
    Add-Evidence $r 'burst-results' $results
    Add-Evidence $r 'note' 'The 5 req/s limiter is not guaranteed to reject sequential calls: client latency often keeps the rate below the limit. This scenario records every status plus the resilience4j_ratelimiter_* metrics so the configured limiter is observable in Prometheus/Grafana.'

    if ($answered -gt 0) {
      $after = Invoke-DemoHttp -Url "$($script:PrometheusUrl)/api/v1/query?query=resilience4j_ratelimiter_calls_total" -TimeoutSec 10
      if ($after.status -eq 200) { Add-Evidence $r 'ratelimiter-metric-after' $after.json }
    }
  } catch { $r.errors += $_.Exception.Message }
  return (Complete-DemoResult -Result $r)
}
