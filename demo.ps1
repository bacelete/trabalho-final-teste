<#
  Demonstração do AgendaFácil, bloco a bloco, seguindo o roteiro de apresentação.
  O script para entre os blocos: aperte Enter para seguir.

  Uso (PowerShell, na raiz do projeto):
    powershell -ExecutionPolicy Bypass -File .\demo.ps1 -Preparar   # uma vez, antes de gravar
    powershell -ExecutionPolicy Bypass -File .\demo.ps1             # a apresentação
    powershell -ExecutionPolicy Bypass -File .\demo.ps1 -SemExperimento   # pula o k6 ao vivo
#>
param(
    [switch]$Preparar,
    [switch]$SemExperimento,
    [int]$ApiPort = 8080,
    [int]$PerfPort = 8081
)

$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
Set-Location $root
$base = "http://localhost:$ApiPort"
$tmp = Join-Path $env:TEMP "agendafacil-demo"
New-Item -ItemType Directory -Force -Path $tmp | Out-Null

function Titulo($numero, $quem, $texto) {
    Write-Host ""
    Write-Host ("=" * 70) -ForegroundColor DarkCyan
    Write-Host "  BLOCO $numero - $texto" -ForegroundColor Cyan
    Write-Host "  Quem fala: $quem" -ForegroundColor DarkGray
    Write-Host ("=" * 70) -ForegroundColor DarkCyan
}

function Proximo($texto) {
    Write-Host ""
    Read-Host ">> Enter para: $texto" | Out-Null
}

function Abrir($caminho) {
    $completo = Join-Path $root $caminho
    if (Get-Command code -ErrorAction SilentlyContinue) { code $completo }
    else { Start-Process notepad.exe $completo }
}

function Mvn($argumentos) {
    cmd /c ".\mvnw.cmd $argumentos 2>&1"
    if ($LASTEXITCODE -ne 0) { throw "Falhou: mvnw $argumentos" }
}

# Faz a requisição com curl.exe e mostra método, URL, status e corpo
function Chamar($metodo, $caminho, $corpo) {
    $saida = Join-Path $tmp "resposta.json"
    $parametros = @("-s", "-o", $saida, "-w", "%{http_code}", "-X", $metodo, "$base$caminho")
    if ($corpo) {
        $arquivo = Join-Path $tmp "corpo.json"
        [System.IO.File]::WriteAllText($arquivo, $corpo)
        $parametros += @("-H", "Content-Type: application/json", "--data-binary", "@$arquivo")
    }
    Write-Host ""
    Write-Host "> $metodo $caminho" -ForegroundColor Yellow
    $status = [int](& curl.exe @parametros)
    $texto = [System.IO.File]::ReadAllText($saida, [System.Text.Encoding]::UTF8)
    $json = $null
    try { $json = $texto | ConvertFrom-Json } catch { }
    $cor = if ($status -lt 300) { "Green" } elseif ($status -lt 500) { "Magenta" } else { "Red" }
    Write-Host "  HTTP $status" -ForegroundColor $cor
    return [pscustomobject]@{ Status = $status; Json = $json; Texto = $texto }
}

function Mostrar($objeto) {
    Write-Host ($objeto | ConvertTo-Json -Depth 5)
}

function EsperarApi($url, $segundos) {
    for ($i = 0; $i -lt $segundos; $i++) {
        try { Invoke-WebRequest -UseBasicParsing "$url/services" -TimeoutSec 2 | Out-Null; return }
        catch { Start-Sleep -Seconds 1 }
    }
    throw "A API não respondeu em $url"
}

# ---------------------------------------------------------------- preparação
if ($Preparar) {
    Write-Host "Preparando o ambiente (rode uma vez, antes de gravar)..." -ForegroundColor Cyan
    docker info *> $null
    if ($LASTEXITCODE -ne 0) { throw "O Docker Desktop não está rodando. Abra-o e tente de novo." }
    Write-Host "1/4 Gerando o jar"; Mvn "-q package -DskipTests"
    Write-Host "2/4 Rodando todos os testes uma vez (baixa dependências)"; Mvn "-q test"
    Write-Host "3/4 Construindo a imagem da API"; cmd /c "docker compose build api 2>&1" | Out-Null
    Write-Host "4/4 Baixando a imagem do k6"; cmd /c "docker pull grafana/k6 2>&1" | Out-Null
    Write-Host "Pronto. Agora rode: powershell -ExecutionPolicy Bypass -File .\demo.ps1" -ForegroundColor Green
    exit 0
}

# ---------------------------------------------------------------- abertura
Clear-Host
Write-Host "AgendaFácil - demonstração do Trabalho Final de Teste de Software" -ForegroundColor Cyan
Write-Host "Subindo a API com banco limpo numa janela separada..." -ForegroundColor DarkGray
try {
    if (Test-Path (Join-Path $root "data")) { Remove-Item (Join-Path $root "data") -Recurse -Force }
} catch {
    throw "Não consegui apagar a pasta data. Feche qualquer API do AgendaFácil que esteja rodando e tente de novo."
}
$comandoApi = "`$env:SERVER_PORT = '$ApiPort'; Set-Location -LiteralPath '$root'; .\mvnw.cmd spring-boot:run"
$codificado = [Convert]::ToBase64String([System.Text.Encoding]::Unicode.GetBytes($comandoApi))
$api = Start-Process powershell -PassThru -ArgumentList "-NoExit -EncodedCommand $codificado"
EsperarApi $base 120
Write-Host "API no ar em $base" -ForegroundColor Green

Titulo 1 "Kaio" "Abertura e o sistema"
Abrir "README.md"
Abrir "docs\01-requisitos-e-regras.md"
Proximo "bloco 2 (demo da API)"

# ---------------------------------------------------------------- bloco 2
Titulo 2 "Arthur" "API funcionando"
Start-Process "$base/swagger-ui.html"

$servicos = Chamar "GET" "/services"
$servicos.Json | Format-Table name, price, durationMinutes -AutoSize | Out-String | Write-Host
$corte = $servicos.Json | Where-Object { $_.name -eq "Corte de cabelo" } | Select-Object -First 1
$dia = (Get-Date).AddDays(30).ToString("yyyy-MM-dd")
$pedido = "{""customerName"":""Maria Silva"",""customerContact"":""(31) 99999-0000"",""serviceId"":$($corte.id),""startTime"":""$($dia)T10:00:00""}"
Proximo "agendar a Maria em $dia às 10:00"

$criado = Chamar "POST" "/appointments" $pedido
Mostrar ($criado.Json | Select-Object id, customerName, serviceName, startTime, endTime, status)
Proximo "tentar o mesmo horário de novo"

$conflito = Chamar "POST" "/appointments" $pedido
Mostrar ($conflito.Json | Select-Object status, code, message)
Proximo "ver a disponibilidade das 10:00"

function HorarioDas10 {
    $grade = Chamar "GET" "/appointments/availability?serviceId=$($corte.id)&date=$dia"
    $slot = $grade.Json.slots | Where-Object { ([datetime]$_.start).ToString("HH:mm") -eq "10:00" }
    Mostrar ($slot | Select-Object start, end, available)
}
HorarioDas10
Proximo "cancelar o agendamento"

$cancelado = Chamar "PATCH" "/appointments/$($criado.Json.id)/cancel"
Mostrar ($cancelado.Json | Select-Object id, status, cancelledAt)
Write-Host ""
Write-Host "Disponibilidade depois do cancelamento (RN06):" -ForegroundColor DarkGray
HorarioDas10
Proximo "bloco 3 (BDD - Mateus)"

# ---------------------------------------------------------------- blocos 3 e 4
Titulo 3 "Mateus" "BDD: conceito e cenários"
Abrir "src\test\resources\features\realizar_agendamento.feature"
Abrir "src\test\resources\features\cancelar_agendamento.feature"
Proximo "bloco 4 (rodar o BDD)"

Titulo 4 "Arthur" "BDD rodando"
try { Mvn "test `"-Dtest=RunCucumberTest`"" }
catch { Write-Host "Algum cenário falhou. Mostre docs\evidencias\bdd\cucumber.html" -ForegroundColor Red }
$relatorio = Join-Path $root "target\cucumber-reports\cucumber.html"
if (Test-Path $relatorio) { Start-Process $relatorio }
Proximo "bloco 5 (Fault Injection - Kaio)"

# ---------------------------------------------------------------- blocos 5 e 6
Titulo 5 "Kaio" "Fault Injection: conceito e pontos de injeção"
Abrir "docs\03-fault-injection.md"
Abrir "src\test\java\br\com\agendafacil\faultinjection\FaultInjectionTest.java"
Proximo "bloco 6 (rodar a Fault Injection)"

Titulo 6 "Arthur" "Fault Injection rodando"
$logFi = Join-Path $tmp "fault-injection.log"
cmd /c ".\mvnw.cmd test `"-Dtest=FaultInjectionTest`" 2>&1" | Tee-Object -FilePath $logFi
Write-Host ""
Write-Host "Resumo do que aconteceu em cada falha:" -ForegroundColor Cyan
Select-String -Path $logFi -Pattern "\[FI-0\d\]|Tests run: \d+, Failures" |
    ForEach-Object { Write-Host $_.Line -ForegroundColor Yellow }
Proximo "bloco 7 (desempenho - Mateus; o experimento A começa agora)"

# ---------------------------------------------------------------- blocos 7, 8 e 9
Titulo 7 "Mateus" "Desempenho: conceito e método"
Abrir "performance\availability-test.js"
if ($SemExperimento) {
    Write-Host "Experimento ao vivo desligado (-SemExperimento): serão mostrados os resultados salvos." -ForegroundColor DarkGray
} else {
    try { & (Join-Path $root "performance\run-experiment.ps1") -Experiment A -ApiPort $PerfPort }
    catch { Write-Host "O experimento falhou ($_). Seguindo com os resultados salvos." -ForegroundColor Red }
}
Proximo "bloco 8 (resultados)"

Titulo 8 "Arthur" "Resultados do k6"
Write-Host ""
Write-Host "Experimento A - 10 usuários:" -ForegroundColor Cyan
Get-Content (Join-Path $root "performance\results\experimento-A-summary.txt") -Encoding UTF8 | Write-Host
Write-Host ""
Write-Host "Experimento B - 30 usuários (resultado salvo):" -ForegroundColor Cyan
Get-Content (Join-Path $root "performance\results\experimento-B-summary.txt") -Encoding UTF8 | Write-Host
Proximo "bloco 9 (análise - Mateus)"

Titulo 9 "Mateus" "Análise A x B"
Abrir "docs\04-desempenho.md"
Proximo "bloco 10 (conclusão - Kaio)"

# ---------------------------------------------------------------- bloco 10
Titulo 10 "Kaio" "Conclusão"
Proximo "encerrar e desligar a API"

cmd /c "taskkill /PID $($api.Id) /T /F 2>&1" | Out-Null
if (-not $SemExperimento) { cmd /c "docker compose down 2>&1" | Out-Null }
Write-Host "Fim da demonstração." -ForegroundColor Green
