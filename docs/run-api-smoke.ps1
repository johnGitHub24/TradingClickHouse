# run-api-smoke.ps1 - L1 API Runtime Smoke（真開埠；bootRun 後執行）
# 【職責】用 HTTP 走一遍種子 → K 線 → 報表 → Top-N → 冪等 → 查詢保護，數字對齊 docs/testing.md。
# 【技巧】每次執行用隨機交易日（2041～2099），同一個 bootRun 內重跑不會被前一輪資料影響。
param(
    [string]$BaseUrl = 'http://localhost:8109'
)

$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')
$api = '{0}/api/v1' -f $BaseUrl
$healthUrl = '{0}/actuator/health' -f $BaseUrl
$d = [datetime]::new((Get-Random -Minimum 2041 -Maximum 2099), (Get-Random -Minimum 1 -Maximum 13), (Get-Random -Minimum 1 -Maximum 28))
$day = $d.ToString('yyyy-MM-dd')
$next = $d.AddDays(1).ToString('yyyy-MM-dd')
$window = "from=${day}T00:00:00&to=${next}T00:00:00"

function Assert-Eq([string]$label, $actual, $expected) {
    if ([decimal]$actual -ne [decimal]$expected) { throw "$label expected $expected got $actual" }
}

function Get-Status([string]$url) {
    try {
        Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 10 | Out-Null
        return 200
    } catch {
        if ($_.Exception.Response) { return [int]$_.Exception.Response.StatusCode }
        throw
    }
}

Write-Host "API Smoke L1 -> $BaseUrl (tradeDate=$day)" -ForegroundColor Cyan

$h = Invoke-RestMethod -Uri $healthUrl -TimeoutSec 5
if ($h.status -ne 'UP') { throw "health not UP: $($h.status)" }
Write-Host 'health=UP' -ForegroundColor Green

$ui = Invoke-WebRequest -Uri $BaseUrl -UseBasicParsing -TimeoutSec 5
if ($ui.StatusCode -ne 200) { throw "UI home not 200: $($ui.StatusCode)" }
if ($ui.Content -notmatch 'data-eos-demo-entry') { throw 'demo-entry missing on home' }
Write-Host 'UI=200 demo-entry=OK' -ForegroundColor Green

$results = [ordered]@{}

# SEED-001：12 筆，重種全部重複
$seed = Invoke-RestMethod -Method Post -Uri "$api/demo/seed?tradeDate=$day"
Assert-Eq 'SEED-001 inserted' $seed.inserted 12
$again = Invoke-RestMethod -Method Post -Uri "$api/demo/seed?tradeDate=$day"
Assert-Eq 'SEED-001 duplicates' $again.duplicates 12
$results['SEED-001'] = "12 -> dup 12 (symbols=$($seed.symbols -join ','))"
Write-Host 'SEED-001 PASS' -ForegroundColor Green

# OHLCV-001／002：TXF 1m 第一根、5m 第一根
$m1 = Invoke-RestMethod -Uri "$api/ohlcv?symbol=TXF&interval=1m&$window"
Assert-Eq 'OHLCV-001 candles' $m1.candles.Count 5
Assert-Eq 'OHLCV-001 close' $m1.candles[0].close 17995
Assert-Eq 'OHLCV-001 volume' $m1.candles[0].volume 6
$m5 = Invoke-RestMethod -Uri "$api/ohlcv?symbol=TXF&interval=5m&$window"
Assert-Eq 'OHLCV-002 candles' $m5.candles.Count 2
Assert-Eq 'OHLCV-002 high' $m5.candles[0].high 18040
Assert-Eq 'OHLCV-002 volume' $m5.candles[0].volume 14
$results['OHLCV-001/002'] = "1m=5 5m=2 first5m V=$($m5.candles[0].volume) store=$($m5.store)"
Write-Host 'OHLCV-001/002 PASS' -ForegroundColor Green

# OHLCV-003：查詢保護
$status = Get-Status "$api/ohlcv?symbol=TXF&interval=1m&from=2041-01-01T00:00:00&to=2041-01-08T00:00:00"
if ($status -ne 400) { throw "OHLCV-003 expected 400 got $status" }
$results['OHLCV-003'] = '1m x 7d -> 400'
Write-Host 'OHLCV-003 PASS' -ForegroundColor Green

# REPORT-001：VWAP
$report = Invoke-RestMethod -Uri "$api/reports/daily?tradeDate=$day"
$txf = $report.rows | Where-Object { $_.symbol -eq 'TXF' }
$mtx = $report.rows | Where-Object { $_.symbol -eq 'MTX' }
Assert-Eq 'REPORT-001 TXF vwap' $txf.vwap 18019.69
Assert-Eq 'REPORT-001 MTX vwap' $mtx.vwap 18012.00
$results['REPORT-001'] = "TXF VWAP=$($txf.vwap) MTX VWAP=$($mtx.vwap)"
Write-Host 'REPORT-001 PASS' -ForegroundColor Green

# STATS-001：Top-N
$top = Invoke-RestMethod -Uri "$api/stats/top-symbols?$window&limit=5"
if ($top.rows[0].symbol -ne 'MTX') { throw "STATS-001 expected MTX first got $($top.rows[0].symbol)" }
$results['STATS-001'] = "MTX $($top.rows[0].turnover) > TXF $($top.rows[1].turnover)"
Write-Host 'STATS-001 PASS' -ForegroundColor Green

# INGEST-002：API 重送
$tag = [guid]::NewGuid().ToString('N').Substring(0, 8)
$body = @{ trades = @(@{ tradeId = "SMOKE-$tag"; symbol = 'TXF'; tradeTime = "${day}T10:00:00"; price = 18000; quantity = 1; side = 'BUY' }) } | ConvertTo-Json -Depth 4
$i1 = Invoke-RestMethod -Method Post -Uri "$api/trades" -ContentType 'application/json' -Body $body
$i2 = Invoke-RestMethod -Method Post -Uri "$api/trades" -ContentType 'application/json' -Body $body
Assert-Eq 'INGEST-002 first' $i1.inserted 1
Assert-Eq 'INGEST-002 resend' $i2.duplicates 1
$results['INGEST-002'] = '1 -> dup 1'
Write-Host 'INGEST-002 PASS' -ForegroundColor Green

$summary = Invoke-RestMethod -Uri "$api/stats/summary"
$results['SUMMARY'] = "store=$($summary.store) total=$($summary.totalTrades) partitions=$($summary.partitions -join ',')"

Write-Host 'ALL_API_SMOKE_OK' -ForegroundColor Green
$results.GetEnumerator() | ForEach-Object { Write-Host ("  {0}={1}" -f $_.Key, $_.Value) }
