param(
  [int]$Port = 5055,
  [switch]$NoBrowser
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Web
. (Join-Path $PSScriptRoot 'scenarios.ps1')

$prefix = "http://localhost:$Port/"
$listener = [System.Net.HttpListener]::new()
$listener.Prefixes.Add($prefix)

$html = @'
<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>Achat Demo Console</title>
  <style>
    body { font-family: Segoe UI, Arial, sans-serif; margin: 0; background:#0f172a; color:#e5e7eb; }
    header { padding: 20px 24px; background:#111827; border-bottom:1px solid #334155; }
    h1 { margin:0; font-size: 24px; }
    p { color:#cbd5e1; }
    .wrap { padding: 20px 24px; display:grid; grid-template-columns: 1.2fr 1fr; gap:20px; }
    .card { background:#111827; border:1px solid #334155; border-radius:12px; padding:16px; }
    .scenarios { display:grid; grid-template-columns: repeat(auto-fit,minmax(260px,1fr)); gap:12px; }
    .scenario { border:1px solid #334155; border-radius:10px; padding:12px; background:#0b1220; }
    .scenario h3 { margin:0 0 6px 0; font-size:15px; }
    .scenario p { margin:0 0 10px 0; font-size:13px; min-height:36px; }
    button { background:#2563eb; color:white; border:none; padding:8px 12px; border-radius:8px; cursor:pointer; }
    button:hover { background:#1d4ed8; }
    button.warn { background:#b45309; }
    button.warn:hover { background:#92400e; }
    button.good { background:#047857; }
    .row { display:flex; gap:8px; align-items:center; flex-wrap:wrap; margin-bottom:10px; }
    input, select { background:#0b1220; color:#e5e7eb; border:1px solid #475569; border-radius:8px; padding:8px; }
    pre { white-space:pre-wrap; word-break:break-word; background:#020617; padding:12px; border-radius:10px; max-height:70vh; overflow:auto; font-size:12px; }
    .links a { color:#93c5fd; margin-right:12px; }
    .status { margin-top:8px; font-size:13px; color:#93c5fd; }
    .pill { display:inline-block; padding:2px 8px; border-radius:999px; font-size:12px; margin-left:8px; background:#334155; }
    @media (max-width: 1000px) { .wrap { grid-template-columns: 1fr; } }
  </style>
</head>
<body>
  <header>
    <h1>Achat Microservices — Demo / Test Console</h1>
    <p>Run health checks, end-to-end flows, and failure scenarios (service down, DB down, network cut, timeout). Disruptive scenarios auto-restore.</p>
    <div class="links">
      <a href="http://localhost:4200" target="_blank">Frontend</a>
      <a href="http://localhost:8080/swagger-ui.html" target="_blank">Swagger</a>
      <a href="http://localhost:8761" target="_blank">Eureka</a>
      <a href="http://localhost:9090/targets" target="_blank">Prometheus</a>
      <a href="http://localhost:3000" target="_blank">Grafana</a>
      <a href="http://localhost:9411" target="_blank">Zipkin</a>
      <a href="http://localhost:8024" target="_blank">Axon</a>
    </div>
  </header>
  <div class="wrap">
    <div class="card">
      <div class="row">
        <label>Target (for DB/network/pause):</label>
        <select id="target">
          <option value="mysql-procurement">mysql-procurement</option>
          <option value="mysql-product">mysql-product</option>
          <option value="mysql-inventory">mysql-inventory</option>
          <option value="mysql-supplier">mysql-supplier</option>
          <option value="mysql-user">mysql-user</option>
          <option value="mysql-payment">mysql-payment</option>
          <option value="product-service">product-service</option>
          <option value="product-service-2">product-service-2</option>
          <option value="inventory-service">inventory-service</option>
          <option value="supplier-service">supplier-service</option>
          <option value="user-service">user-service</option>
          <option value="procurement-service">procurement-service</option>
          <option value="payment-service">payment-service</option>
        </select>
        <button class="good" onclick="runScenario('status')">Refresh status</button>
        <button class="good" onclick="runScenario('restore-all')">Restore all</button>
      </div>
      <div id="scenarios" class="scenarios"></div>
      <div class="status" id="status">Ready.</div>
    </div>
    <div class="card">
      <h2 style="margin-top:0">Result</h2>
      <pre id="output">No scenario run yet.</pre>
    </div>
  </div>
<script>
const disruptive = new Set(['service-down','db-down','network-cut','timeout-pause','restore-all']);
async function loadScenarios() {
  const res = await fetch('/api/scenarios');
  const list = await res.json();
  const root = document.getElementById('scenarios');
  root.innerHTML = '';
  for (const s of list) {
    const el = document.createElement('div');
    el.className = 'scenario';
    const warn = disruptive.has(s.id);
    el.innerHTML = `<h3>${s.label} ${warn ? '<span class="pill">disruptive</span>' : ''}</h3>
      <p>${s.description}</p>
      <button class="${warn ? 'warn' : ''}" onclick="runScenario('${s.id}')">Run</button>`;
    root.appendChild(el);
  }
}
async function runScenario(name) {
  const target = document.getElementById('target').value;
  if (disruptive.has(name) && !confirm(`Run disruptive scenario "${name}" on target "${target}"? It will modify running containers but should auto-restore.`)) return;
  document.getElementById('status').textContent = `Running ${name} (${target})...`;
  document.getElementById('output').textContent = 'Running...';
  try {
    const res = await fetch(`/api/run?name=${encodeURIComponent(name)}&target=${encodeURIComponent(target)}`);
    const data = await res.json();
    document.getElementById('output').textContent = JSON.stringify(data, null, 2);
    document.getElementById('status').textContent = `${data.status || 'DONE'}: ${data.name} - ${data.summary || ''}`;
  } catch (e) {
    document.getElementById('output').textContent = String(e);
    document.getElementById('status').textContent = 'Error running scenario.';
  }
}
loadScenarios();
</script>
</body>
</html>
'@

function Send-Json($Context, [object]$Data, [int]$StatusCode = 200) {
  $json = $Data | ConvertTo-Json -Depth 30
  $bytes = [System.Text.Encoding]::UTF8.GetBytes($json)
  $Context.Response.StatusCode = $StatusCode
  $Context.Response.ContentType = 'application/json; charset=utf-8'
  $Context.Response.OutputStream.Write($bytes, 0, $bytes.Length)
  $Context.Response.OutputStream.Close()
}

function Send-Html($Context, [string]$Html) {
  $bytes = [System.Text.Encoding]::UTF8.GetBytes($Html)
  $Context.Response.StatusCode = 200
  $Context.Response.ContentType = 'text/html; charset=utf-8'
  $Context.Response.OutputStream.Write($bytes, 0, $bytes.Length)
  $Context.Response.OutputStream.Close()
}

try {
  $listener.Start()
  Write-Host "Demo console running at $prefix" -ForegroundColor Green
  Write-Host "Press Ctrl+C to stop." -ForegroundColor Yellow
  if (-not $NoBrowser) {
    try { Start-Process $prefix | Out-Null } catch {}
  }
  while ($listener.IsListening) {
    $context = $listener.GetContext()
    try {
      $path = $context.Request.Url.AbsolutePath
      $query = $context.Request.Url.Query
      if ($path -eq '/' -or $path -eq '/index.html') {
        Send-Html -Context $context -Html $html
      }
      elseif ($path -eq '/api/scenarios') {
        Send-Json -Context $context -Data @(Get-DemoScenarios)
      }
      elseif ($path -eq '/api/run') {
        $qs = [System.Web.HttpUtility]::ParseQueryString($query)
        $name = $qs['name']
        $target = $qs['target']
        if (-not $target) { $target = 'mysql-procurement' }
        $res = Invoke-DemoScenario -Name $name -Target $target
        Send-Json -Context $context -Data $res
      }
      elseif ($path -eq '/api/status') {
        $res = Invoke-DemoScenario -Name 'status'
        Send-Json -Context $context -Data $res
      }
      else {
        Send-Json -Context $context -Data @{ error = 'Not found' } -StatusCode 404
      }
    } catch {
      try { Send-Json -Context $context -Data @{ error = $_.Exception.Message } -StatusCode 500 } catch {}
    }
  }
}
finally {
  if ($listener.IsListening) { $listener.Stop() }
  $listener.Close()
}
