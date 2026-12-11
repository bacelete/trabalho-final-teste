param(
    [Parameter(Mandatory = $true)][ValidateSet("A", "B")][string]$Experiment,
    [string]$Duration = "1m",
    [int]$ApiPort = 8080
)

$vus = if ($Experiment -eq "A") { 10 } else { 30 }
$root = Split-Path $PSScriptRoot -Parent
$log = Join-Path $PSScriptRoot "results\experimento-$Experiment-console.txt"
$env:API_PORT = "$ApiPort"

Push-Location $root
try {
    Write-Host "Reiniciando a API com banco limpo (condições equivalentes)"
    cmd /c "docker compose down -v --remove-orphans 2>&1" | Out-Null
    cmd /c "docker compose up -d --build api 2>&1" | Out-Null

    $ready = $false
    for ($i = 0; $i -lt 90 -and -not $ready; $i++) {
        try { Invoke-WebRequest -UseBasicParsing "http://localhost:$ApiPort/services" -TimeoutSec 2 | Out-Null; $ready = $true }
        catch { Start-Sleep -Seconds 1 }
    }
    if (-not $ready) { throw "API não respondeu em http://localhost:$ApiPort" }

    Write-Host "Aquecimento da JVM (15s, 5 VUs)"
    cmd /c "docker compose run --rm -e VUS=5 -e DURATION=15s -e EXPERIMENT=warmup-$Experiment k6 run --quiet availability-test.js 2>&1" | Out-Null
    Get-ChildItem (Join-Path $PSScriptRoot "results") -Filter "warmup-$Experiment-*" | ForEach-Object { [System.IO.File]::Delete($_.FullName) }

    $statsFile = Join-Path $PSScriptRoot "results\experimento-$Experiment-docker-stats.txt"
    $cpuBefore = cmd /c "docker exec agendafacil-api cat /sys/fs/cgroup/cpu.stat 2>&1"
    $sampler = Start-Job -ScriptBlock {
        param($file)
        for ($i = 0; $i -lt 11; $i++) {
            Start-Sleep -Seconds 5
            $line = cmd /c "docker stats --no-stream --format ""{{.CPUPerc}} CPU | {{.MemUsage}} RAM | {{.PIDs}} threads"" agendafacil-api 2>&1"
            "$(Get-Date -Format HH:mm:ss) $line" | Out-File -FilePath $file -Append -Encoding utf8
        }
    } -ArgumentList $statsFile

    Write-Host "Experimento $Experiment - $vus VUs por $Duration"
    cmd /c "docker compose run --rm -e VUS=$vus -e DURATION=$Duration -e EXPERIMENT=experimento-$Experiment -e K6_NO_COLOR=1 k6 run --quiet availability-test.js 2>&1" |
        Tee-Object -FilePath $log
    $sampler | Wait-Job | Remove-Job
    $cpuAfter = cmd /c "docker exec agendafacil-api cat /sys/fs/cgroup/cpu.stat 2>&1"
    $toMap = { param($lines) $m = @{}; foreach ($l in $lines) { $p = $l -split " "; if ($p.Count -eq 2) { $m[$p[0]] = [double]$p[1] } }; $m }
    $b = & $toMap $cpuBefore; $a = & $toMap $cpuAfter
    $cpuReport = @(
        "",
        "Amostras de uso de recursos da API durante o teste (limite: 2 CPUs / 1 GiB):",
        (Get-Content $statsFile),
        "",
        ("CPU consumida no teste: {0:N1} s de CPU" -f (($a["usage_usec"] - $b["usage_usec"]) / 1e6)),
        ("Períodos com throttling de CPU: {0} de {1}" -f ($a["nr_throttled"] - $b["nr_throttled"]), ($a["nr_periods"] - $b["nr_periods"])),
        ("Tempo total em throttling: {0:N1} s" -f (($a["throttled_usec"] - $b["throttled_usec"]) / 1e6))
    )
    $cpuReport | Tee-Object -FilePath $log -Append
}
finally {
    Pop-Location
}
