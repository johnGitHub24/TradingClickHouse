# verify-runner-served.ps1 - 確認 bootRun 端點與磁碟一致（非舊進程／舊快取）
# TradingClickHouse — 須含 OHLCV-001／REPORT-001、不得含金樣（Settlement／Saga／Payment）殘留
param(
    [string]$BaseUrl = 'http://localhost:8109',
    [string[]]$MustContain = @('OHLCV-001', 'REPORT-001'),
    [string[]]$MustNotContain = @('SETTLE-001', 'RECON-002', 'SAGA-001', 'PAY-001')
)

$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')
$paths = @('/test/runner.html', '/test/suite.js')

Write-Host "Verify runner served <- $BaseUrl" -ForegroundColor Cyan

foreach ($path in $paths) {
    $url = $BaseUrl + $path
    try {
        $body = (Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 10).Content
    } catch {
        throw "Cannot fetch $url — is bootRun UP? ($($_.Exception.Message))"
    }
    foreach ($needle in $MustContain) {
        if ($needle -and $body -notmatch [regex]::Escape($needle)) {
            throw "${path}: missing expected '$needle' in served content. Restart bootRun after editing static/test/."
        }
    }
    foreach ($bad in $MustNotContain) {
        if ($bad -and $body -match [regex]::Escape($bad)) {
            throw "${path}: still contains golden drift marker '$bad'. Align Case IDs in suite.js/runner.html/smoke scripts."
        }
    }
    Write-Host "  OK $path" -ForegroundColor Green
}

Write-Host 'ALL_RUNNER_SERVED_OK' -ForegroundColor Green
