# Sehatii - step 7, D6 - the evidence for skeleton guide 0.8, sections 27 to 30 (work-plan 1.2 section 4: the test
# setup and spike checks 7 to 41), with D1's to D5's chain run again.
#
# Version 1.1 (step 7's end-of-step check): the test-setup check strips Java comments before it looks for
# @ServiceConnection, so the word in TestcontainersConfiguration's comment no longer reads as a bean (D6's one FAIL,
# a false positive). Nothing else changed.
#
# What changed from tools\step7-d5_v1.0\run-d5-evidence.ps1:
#   - the files D6 needs: the two base classes, the shared container, SpikeChecksTests and TestSetupTests;
#   - T-2207 to T-2241 (SpikeChecksTests) join the per-test lines, one line per catalog test, read per method, and
#     the test setup gets its own line (TestSetupTests, no catalog id). T-3100 is now in the web context;
#   - one container per run: the verify log must show Testcontainers creating exactly one postgres:17 container
#     (Mailpit's own container for EmailSenderTests is separate and not counted);
#   - verify's time, the number of tests, and the Spring contexts Spring's test cache logged, for the guide's table.
#
# What it does, in Windows PowerShell 5.1 with Docker Desktop and JDK 21:
#   1. versions, the files D6 needs, the contract copy, and the BOM check;
#   2. ports, then Compose (project sehatii-skeleton) on a FRESH database volume (unless -KeepData);
#   3. check-pins.ps1;
#   4. .\mvnw.cmd verify (the previous jar removed first), with one line per catalog test, T-9001's report, and the
#      container count;
#   5. the library check, the security jars, and the swagger classpath;
#   6. the backend jar in the dev profile against Compose (skipped if verify failed);
#   7. Flyway's history and the first admin's row in the Compose database;
#   8. the demo container (skip with -SkipDemo; skipped if verify failed);
#   9. a summary; everything goes to d6-result.txt next to this script. It writes no source file.
#
#   powershell -ExecutionPolicy Bypass -File tools\step7-d6_v1.1\run-d6-evidence.ps1 -Repo C:\path\to\sehatii

param(
  [Parameter(Mandatory = $true)][string]$Repo,
  [switch]$KeepData,
  [switch]$SkipDemo
)

$ErrorActionPreference = 'Continue'
$here     = Split-Path -Parent $MyInvocation.MyCommand.Path
$result   = Join-Path $here 'd6-result.txt'
$docsRoot = (Resolve-Path (Join-Path $here '..\..')).Path
$repoRoot = (Resolve-Path $Repo).Path
$backend  = Join-Path $repoRoot 'backend'
$mvnw     = Join-Path $backend 'mvnw.cmd'
$jar      = Join-Path $backend 'target\sehatii-backend-0.1.0-SNAPSHOT.jar'
$project  = 'sehatii-skeleton'
$db       = "$project-postgres-1"
$mail     = "$project-mailpit-1"
$status   = [ordered]@{}
$script:rc = 0

function Step($text) { Write-Host ''; Write-Host "=== $text" -ForegroundColor Cyan }

function N {
  $exe = $args[0]
  $rest = @()
  if ($args.Count -gt 1) { $rest = @($args[1..($args.Count - 1)]) }
  & $exe @rest 2>&1 | ForEach-Object { "$_" }
  $script:rc = $LASTEXITCODE
}

function NFiltered {
  $pattern = $args[0]
  $logFile = $args[1]
  $exe = $args[2]
  $rest = @()
  if ($args.Count -gt 3) { $rest = @($args[3..($args.Count - 1)]) }
  & $exe @rest 2>&1 | ForEach-Object { "$_" } | Tee-Object -FilePath $logFile | Where-Object { $_ -match $pattern }
  $script:rc = $LASTEXITCODE
}

# The body as text, whatever Windows PowerShell 5.1 decided it was (D1's finding: bytes for Actuator's type).
function BodyText($response) {
  if ($response -eq $null) { return '' }
  if ($response.Content -is [byte[]]) { return [Text.Encoding]::UTF8.GetString($response.Content) }
  return [string]$response.Content
}

function WaitHttp($url, $seconds) {
  for ($i = 0; $i -lt $seconds; $i++) {
    try {
      $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3 -ErrorAction Stop
      if ($r.StatusCode -eq 200) { return $r }
    } catch { }
    Start-Sleep -Seconds 1
  }
  return $null
}

# One HTTP call that never throws: status (0 when nothing answered), body as text, and the X-Request-Id header.
function Http($method, $url, $session, $headers) {
  # PS 5.1 stores -Headers in the -WebSession; clear them after each call so a "without the header" call is.
  try {
    $r = Invoke-WebRequest -Method $method -Uri $url -WebSession $session -Headers $headers -UseBasicParsing -TimeoutSec 10 -ErrorAction Stop
    return @{ status = [int]$r.StatusCode; body = (BodyText $r); requestId = $r.Headers['X-Request-Id']; setCookie = [string]$r.Headers['Set-Cookie'] }
  } catch {
    $resp = $_.Exception.Response
    if ($resp -eq $null) { return @{ status = 0; body = $_.Exception.Message; requestId = ''; setCookie = '' } }
    $body = $_.ErrorDetails.Message
    if (-not $body) {
      $reader = New-Object IO.StreamReader($resp.GetResponseStream())
      $body = $reader.ReadToEnd()
      $reader.Close()
    }
    return @{ status = [int]$resp.StatusCode; body = $body; requestId = $resp.Headers['X-Request-Id']; setCookie = [string]$resp.Headers['Set-Cookie'] }
  } finally {
    if ($session -and $session.Headers) { $session.Headers.Clear() }
  }
}

# Who holds a TCP port on this machine: a container name, or $null when nothing listens.
function PortHolder($port) {
  $byDocker = & docker ps --format '{{.Names}} {{.Ports}}' 2>$null | Where-Object { $_ -match "[:\]]$port->" }
  if ($byDocker) { return (($byDocker | Select-Object -First 1) -split ' ')[0] }
  $listening = Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue
  if ($listening) { return "a local process (pid $($listening[0].OwningProcess))" }
  return $null
}

Start-Transcript -Path $result -Force | Out-Null
Push-Location $backend
try {
  Step 'Versions'
  N java -version
  N docker version --format 'docker client {{.Client.Version}}, server {{.Server.Version}}'
  if ($script:rc -ne 0) { Write-Host 'STOPPED: Docker Desktop is not running.' -ForegroundColor Red; return }
  N docker compose version
  N git --version
  Write-Host "PowerShell $($PSVersionTable.PSVersion) ($($PSVersionTable.PSEdition))"

  Step 'Files D6 needs'
  $missing = @()
  foreach ($f in @('pom.xml', 'compose.yaml', 'mvnw.cmd', '.env',
                   'src\main\java\com\sehatii\identity\internal\web\AuthController.java',
                   'src\test\java\com\sehatii\ContractCheckTests.java',
                   'src\test\java\com\sehatii\TestcontainersConfiguration.java',
                   'src\test\java\com\sehatii\DatabaseTestBase.java',
                   'src\test\java\com\sehatii\WebTestBase.java',
                   'src\test\java\com\sehatii\SpikeChecksTests.java',
                   'src\test\java\com\sehatii\TestSetupTests.java',
                   'src\test\java\com\sehatii\contract\ContractCheck.java',
                   'src\test\resources\contract\expected-operations.txt',
                   '..\docs\03-api\openapi.yaml', '..\README.md', '..\.github\workflows\backend.yml')) {
    $path = Join-Path $backend $f
    if (Test-Path $path) { Write-Host "  ok  backend\$f" } else { Write-Host "  MISSING  backend\$f" -ForegroundColor Red; $missing += $f }
  }
  if ($missing.Count -gt 0) {
    Write-Host 'STOPPED: copy D6''s files in first (guide section 27.1).' -ForegroundColor Red
    return
  }

  Step 'The test setup in the sources (guide section 28)'
  $tcc = Get-Content (Join-Path $backend 'src\test\java\com\sehatii\TestcontainersConfiguration.java') -Raw
  # 1.1: read the code, not the comments. D6's run failed here on the word in the class's own comment
  # ("Until D5 this class declared ... with @ServiceConnection"); the 1-container count proved there's no bean.
  $tccCode = [regex]::Replace($tcc, '(?s)/\*.*?\*/', '')
  $tccCode = [regex]::Replace($tccCode, '(?m)//.*$', '')
  $stillBean = $tccCode -match '@ServiceConnection'
  $direct = @(Get-ChildItem (Join-Path $backend 'src\test\java') -Recurse -Filter '*Tests.java' |
    Where-Object { (Get-Content $_.FullName -Raw) -match '@Import\(' } | ForEach-Object { $_.Name })
  Write-Host "  TestcontainersConfiguration still declares a @ServiceConnection bean: $stillBean (must be False)"
  Write-Host "  test classes with their own @Import (must be none; they extend a base class): $($direct.Count) $($direct -join ', ')"
  $status['test setup: shared container, every Spring test on a base class'] = (-not $stillBean) -and ($direct.Count -eq 0)

  Step 'The contract copy (CN7-11, P-18): docs\03-api\openapi.yaml must be contract 1.1'
  $copy = Join-Path $repoRoot 'docs\03-api\openapi.yaml'
  $source = Join-Path $docsRoot 'docs\03-api\openapi_v1.1.yaml'
  # Compared with CRLF read as LF, so Git's line-ending conversion on Windows can't make a false difference.
  function LfHash($file) {
    $text = [IO.File]::ReadAllText($file, (New-Object System.Text.UTF8Encoding($false))) -replace "`r`n", "`n"
    $sha = [Security.Cryptography.SHA256]::Create()
    try { return ([BitConverter]::ToString($sha.ComputeHash((New-Object System.Text.UTF8Encoding($false)).GetBytes($text)))) -replace '-', '' }
    finally { $sha.Dispose() }
  }
  $copyHash = LfHash $copy
  Write-Host "  monorepo  docs\03-api\openapi.yaml       $copyHash"
  if (Test-Path $source) {
    $sourceHash = LfHash $source
    Write-Host "  documents docs\03-api\openapi_v1.1.yaml  $sourceHash"
    $status['contract copy is contract 1.1 (SHA-256, line endings ignored)'] = ($copyHash -eq $sourceHash)
  } else {
    Write-Host "  no $source to compare with" -ForegroundColor Yellow
    $status['contract copy is contract 1.1 (SHA-256, line endings ignored)'] = $null
  }
  $versionLine = Select-String -Path $copy -Pattern "^\s+version:\s*'?([0-9.]+)'?" | Select-Object -First 1
  Write-Host "  info.version line: $($versionLine.Line.Trim())"

  $envFile = Join-Path $backend '.env'
  foreach ($name in 'SEHATII_FIRST_ADMIN_EMAIL', 'SEHATII_FIRST_ADMIN_PASSWORD') {
    $has = [bool](Select-String -Path $envFile -Pattern ('^' + $name + '=.+') -Quiet)
    Write-Host "  backend\.env sets ${name}: $has (the value is never printed; the demo needs both on a fresh database)"
  }
  $projectLine = Select-String -Path (Join-Path $backend 'compose.yaml') -Pattern '^name:\s*(\S+)' | Select-Object -First 1
  Write-Host "  compose project: $($projectLine.Matches[0].Groups[1].Value)"

  Step 'Byte-order marks in backend\ (a BOM broke CI''s compile on commit 2995faf)'
  $bom = @()
  Get-ChildItem -Path $backend -Recurse -File -Include *.java, *.xml, *.yml, *.yaml, *.sql, *.properties, *.cmd, mvnw, .env.example, Dockerfile |
    Where-Object { $_.FullName -notmatch '[\\/](target|\.mvn)[\\/]' } | ForEach-Object {
      $fs = [IO.File]::OpenRead($_.FullName)
      try { $b = New-Object byte[] 3; $n = $fs.Read($b, 0, 3) } finally { $fs.Close() }
      if ($n -eq 3 -and $b[0] -eq 0xEF -and $b[1] -eq 0xBB -and $b[2] -eq 0xBF) { $bom += $_.FullName.Substring($backend.Length + 1) }
    }
  if ($bom.Count -eq 0) { Write-Host '  no file starts with a UTF-8 BOM' } else { $bom | ForEach-Object { Write-Host "  BOM: backend\$_" -ForegroundColor Red } }
  $status['no UTF-8 BOM in backend sources'] = ($bom.Count -eq 0)

  Step "Compose: project $project, PostgreSQL 17 on 5433 and Mailpit"
  $blocked = @()
  foreach ($port in 5433, 1025, 8025) {
    $holder = PortHolder $port
    if ($holder -and $holder -notlike "$project-*") { $blocked += "port $port is held by $holder" }
  }
  if ($blocked.Count -gt 0) {
    $blocked | ForEach-Object { Write-Host "  $_" -ForegroundColor Red }
    Write-Host 'STOPPED: free those ports first (guide section 6.1 has the commands for D1''s old containers). Nothing was removed.' -ForegroundColor Red
    return
  }
  if (-not $KeepData) {
    Write-Host "  fresh database: docker compose down -v, for project $project only. It holds:"
    N docker compose ps -a --format '    container {{.Name}} ({{.Service}})'
    & docker volume ls --filter "label=com.docker.compose.project=$project" --format '    volume {{.Name}}' 2>&1 | ForEach-Object { "$_" }
    N docker compose down -v
  }
  N docker compose up -d
  if ($script:rc -ne 0) { Write-Host 'STOPPED: docker compose up failed; the error above is the finding.' -ForegroundColor Red; return }
  $healthy = $false
  for ($i = 0; $i -lt 60; $i++) {
    $h = (& docker inspect -f '{{.State.Health.Status}}' $db 2>$null | Select-Object -First 1)
    if ("$h".Trim() -eq 'healthy') { $healthy = $true; break }
    Start-Sleep -Seconds 1
  }
  N docker compose ps
  N docker exec $db psql -U sehatii -d sehatii -p 5433 -Atc 'select version()'
  N docker exec $mail /mailpit version
  $status['Compose healthy on 5433 (project sehatii-skeleton, Mailpit pinned)'] = $healthy

  Step 'Pins on Maven Central and Docker Hub (check-pins.ps1)'
  & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $here 'check-pins.ps1') -Repo $repoRoot 2>&1 | ForEach-Object { "$_" }
  $pinCode = $LASTEXITCODE
  $status['every pin on Central and Hub (RETRY = a registry did not answer)'] = $(if ($pinCode -eq 0) { $true } elseif ($pinCode -eq 2) { $null } else { $false })

  Step 'Maven: build and every test (mvnw verify); full log in target\d6-verify.log'
  # D4 v1.1: remove the previous build's jar first. A failing verify builds no jar, and D4's first run then started
  # D3's jar in the dev and demo steps, so their results said nothing about D4's code.
  if (Test-Path $jar) { Remove-Item $jar -Force; Write-Host '  removed the previous build''s jar' }
  New-Item -ItemType Directory -Force -Path (Join-Path $backend 'target') | Out-Null
  $verifyLog = Join-Path $backend 'target\d6-verify.log'
  $watch = [Diagnostics.Stopwatch]::StartNew()
  NFiltered '(Tests run:|BUILD|ERROR\]|FAIL|T-3100 outcomes|T-9002 modules|T-9001 )' $verifyLog $mvnw -B -ntp verify
  $verifyOk = ($script:rc -eq 0)
  $watch.Stop()
  Write-Host ("  mvnw verify took {0:0.0} minutes" -f $watch.Elapsed.TotalMinutes)
  $status['mvnw verify'] = $verifyOk
  # One line per catalog test, from Surefire's reports: a class, or Class#prefix for the methods of one catalog test.
  $reports = Join-Path $backend 'target\surefire-reports'
  $tests = [ordered]@{
    'T-1203' = 'FirstAdminTests'; 'T-2012' = 'RefreshRotationTests'; 'T-2101' = 'HibernateValidateTests';
    'T-2102' = 'SehatiiApplicationTests'; 'T-2103' = 'EventPublicationTests'; 'T-2104' = 'ConstraintCodesTests';
    'T-2201' = 'SeedChecksTests#t2201'; 'T-2202' = 'SeedChecksTests#t2202'; 'T-2203' = 'SeedChecksTests#t2203';
    'T-2204' = 'SeedChecksTests#t2204'; 'T-2205' = 'SeedChecksTests#t2205'; 'T-2206' = 'SeedChecksTests#t2206';
    'T-3100' = 'BookingConcurrencyTests';
    'T-4021' = 'SimulatedSmsPanelTests#t4021'; 'T-4022' = 'SimulatedSmsPanelTests#t4022'; 'T-5010' = 'SimulatedSmsPanelTests#t5010';
    'T-5009' = 'PermissionTests'; 'T-9001' = 'ContractCheckTests'; 'T-9002' = 'ModulithVerificationTests'; 'T-9003' = 'LogMaskingTests';
    'T-9004' = 'RateLimitTests'; 'T-9005' = 'ProblemDetailsTests'; 'T-9006' = 'CsrfTests'; 'T-9007' = 'CookieTests';
    'T-9008' = 'PasswordEncoderTests'; 'T-9013' = 'JwtTests';
    'mail to Mailpit (no catalog id)' = 'EmailSenderTests'; 'scheduler foundation (no catalog id)' = 'SchedulerFoundationTests';
    'test setup (no catalog id)' = 'TestSetupTests' }
  # D6: T-2207 to T-2241, one method each in SpikeChecksTests (t2207_..., t2241_...)
  foreach ($n in 2207..2241) { $tests["T-$n"] = "SpikeChecksTests#t$n" }
  foreach ($id in $tests.Keys) {
    $class, $prefix = $tests[$id] -split '#', 2
    $file = Get-ChildItem $reports -Filter "TEST-*.$class.xml" -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $file) {
      Write-Host "  FAIL  ${id}: no Surefire report for $class" -ForegroundColor Red
      $status["$id ($($tests[$id]))"] = $false
      continue
    }
    [xml]$x = Get-Content $file.FullName -Raw
    $cases = @($x.testsuite.testcase | Where-Object { (-not $prefix) -or $_.name.StartsWith($prefix + '_') })
    $bad = @($cases | Where-Object { $_.failure -or $_.error -or $_.skipped })
    $inv = [Globalization.CultureInfo]::InvariantCulture
    $time = 0.0
    foreach ($c in $cases) { $time += [double]::Parse(("$($c.time)" -replace ',', ''), $inv) }
    $ok = ($cases.Count -gt 0) -and ($bad.Count -eq 0)
    Write-Host ("  {0}  {1}: tests {2}, not passed {3}, {4} s ({5})" -f $(if ($ok) { 'PASS' } else { 'FAIL' }), $id, $cases.Count, $bad.Count, $time.ToString('0.000', $inv), $tests[$id])
    $status["$id ($($tests[$id]))"] = $ok
  }

  # D6: one postgres:17 container for the whole run (test plan 1.1, section 5)
  $created = @(Select-String -Path $verifyLog -Pattern 'Creating container for image: postgres:17' -SimpleMatch -ErrorAction SilentlyContinue)
  Write-Host "  Testcontainers created $($created.Count) postgres:17 container(s) during verify (must be 1)"
  $status['one postgres:17 container for the whole test run'] = ($created.Count -eq 1)
  # Spring Boot logs "Started <test class> in N seconds" once per context it starts (the test class that started it)
  $contexts = @(Select-String -Path $verifyLog -Pattern 'Started (\w+) in [0-9.]+ seconds' -ErrorAction SilentlyContinue)
  $starters = @($contexts | ForEach-Object { $_.Matches[0].Groups[1].Value })
  Write-Host "  Spring contexts started during verify: $($contexts.Count) ($($starters -join ', ')); D6 expects 2, one per base class"
  $status['two Spring test contexts (one per base class)'] = ($contexts.Count -eq 2)
  $totals = @(Select-String -Path $verifyLog -Pattern '^\[\w+\] Tests run: \d+, Failures: \d+, Errors: \d+, Skipped: \d+$' -ErrorAction SilentlyContinue)
  if ($totals.Count -gt 0) { Write-Host "  totals: $($totals[-1].Line)" }

  $reportFile = Join-Path $backend 'target\contract-check\report.txt'
  if (Test-Path $reportFile) {
    Write-Host '  T-9001 report (target\contract-check\report.txt):'
    Get-Content $reportFile | Select-Object -First 40 | ForEach-Object { '    ' + $_ }
  } else {
    Write-Host '  no T-9001 report (the build stopped before the contract check?)' -ForegroundColor Red
  }

  Step 'Library check (OP-06, TC-16): Op06LibraryCheck, with Bucket4j 8.20.0 from the pom'
  NFiltered '(OP-06|Tests run:|BUILD|ERROR|FAIL)' (Join-Path $backend 'target\d6-library-check.log') $mvnw -B -ntp test '-Dtest=Op06LibraryCheck' '-Dsurefire.failIfNoSpecifiedTests=false'
  $status['library check'] = ($script:rc -eq 0)
  NFiltered '(spring-security-(core|web|config|oauth2-jose)|nimbus-jose-jwt|postgresql:jar|bucket4j|spring-modulith-core|jakarta.mail|angus)' (Join-Path $backend 'target\d6-dependencies.log') $mvnw -B -ntp dependency:list

  Step 'The swagger classpath (S7-23): only springdoc''s Jakarta io.swagger.core.v3 artifacts'
  $tree = Join-Path $backend 'target\d6-swagger-tree.log'
  & $mvnw -B -ntp dependency:tree '-Dincludes=io.swagger.core.v3' *> $tree
  $swaggerLines = @(Get-Content $tree | Where-Object { $_ -match 'io\.swagger\.core\.v3:' })
  $swaggerLines | ForEach-Object { '  ' + $_.Trim() }
  $javax = @($swaggerLines | Where-Object { $_ -match 'io\.swagger\.core\.v3:swagger-(core|models|annotations):' })
  Write-Host "  javax swagger-core artifacts left: $($javax.Count) (must be 0)"
  $status['swagger classpath: no javax io.swagger.core.v3 next to springdoc''s Jakarta ones'] = ($swaggerLines.Count -gt 0) -and ($javax.Count -eq 0)

  Step 'Backend in the dev profile against Compose (java -jar, from backend\ so the dev profile imports .env)'
  $devOk = $false
  if (-not $verifyOk) {
    Write-Host '  SKIPPED: mvnw verify failed, so there is no jar of this code to run (fix the tests first).' -ForegroundColor Red
  } elseif (Test-Path $jar) {
    $out = Join-Path $backend 'target\d6-app-dev.log'
    $err = Join-Path $backend 'target\d6-app-dev.err.log'
    $app = Start-Process -FilePath 'java' -ArgumentList @('-jar', ('"' + $jar + '"'), '--spring.profiles.active=dev') -WorkingDirectory $backend `
             -RedirectStandardOutput $out -RedirectStandardError $err -PassThru -NoNewWindow
    $health = WaitHttp 'http://127.0.0.1:8080/actuator/health' 120
    Select-String -Path $out -Pattern '(The following|Database:|Successfully (applied|validated)|now at version|Schema .* is up to date|Started SehatiiApplication|Tomcat started|First admin|Scheduler:|ERROR|WARN)' |
      ForEach-Object { '  ' + $_.Line }
    if ($health) {
      $healthText = BodyText $health
      Write-Host "  GET /actuator/health -> $($health.StatusCode) $healthText"
      $docs = WaitHttp 'http://127.0.0.1:8080/v3/api-docs' 10
      $docsText = BodyText $docs
      if ($docs) { Write-Host "  GET /v3/api-docs -> $($docs.StatusCode), $($docsText.Length) characters" } else { Write-Host '  GET /v3/api-docs -> no 200' -ForegroundColor Red }
      $ui = WaitHttp 'http://127.0.0.1:8080/swagger-ui/index.html' 10
      if ($ui) { Write-Host "  GET /swagger-ui/index.html -> $($ui.StatusCode)" } else { Write-Host '  GET /swagger-ui/index.html -> no 200' -ForegroundColor Red }
      $devOk = ($healthText -match '"status"\s*:\s*"UP"') -and ($docs -ne $null) -and ($ui -ne $null)

      # D5: what springdoc describes is exactly the five operations step 7 exposes (S7-06 A)
      $ids = @()
      try {
        $api = $docsText | ConvertFrom-Json
        foreach ($path in $api.paths.PSObject.Properties) {
          foreach ($op in $path.Value.PSObject.Properties) { $ids += ('{0} {1} {2}' -f $op.Value.operationId, $op.Name.ToUpper(), $path.Name) }
        }
      } catch { Write-Host "  /v3/api-docs isn't JSON: $($_.Exception.Message)" -ForegroundColor Red }
      $ids = @($ids | Sort-Object)
      Write-Host "  /v3/api-docs describes $($ids.Count) operation(s):"
      $ids | ForEach-Object { '    ' + $_ }
      $wantIds = @('clearSimulatedSms', 'getCsrfToken', 'listSimulatedSms', 'logout', 'refreshSession')
      $haveIds = @($ids | ForEach-Object { ($_ -split ' ')[0] } | Sort-Object)
      $status['dev profile: /v3/api-docs describes exactly the five step 7 operations'] = (($haveIds -join ',') -eq ($wantIds -join ','))

      # The security foundation over real HTTP (T-9006, T-9007 and the sample 401 of S7-06, on a running app)
      $web = New-Object Microsoft.PowerShell.Commands.WebRequestSession
      $csrf = Http 'GET' 'http://127.0.0.1:8080/api/v1/auth/csrf' $web @{}
      $xsrfCookie = $web.Cookies.GetCookies('http://127.0.0.1:8080/')['XSRF-TOKEN']
      $xsrf = if ($xsrfCookie) { $xsrfCookie.Value } else { '' }
      Write-Host "  GET /api/v1/auth/csrf -> $($csrf.status), XSRF-TOKEN set: $($xsrf.Length -gt 0), httpOnly: $(if ($xsrfCookie) { $xsrfCookie.HttpOnly } else { '?' })"
      $noHeader = Http 'POST' 'http://127.0.0.1:8080/api/v1/auth/refresh' $web @{}
      Write-Host "  POST /api/v1/auth/refresh without X-XSRF-TOKEN -> $($noHeader.status) $($noHeader.body)"
      $withHeader = Http 'POST' 'http://127.0.0.1:8080/api/v1/auth/refresh' $web @{ 'X-XSRF-TOKEN' = $xsrf }
      Write-Host "  POST /api/v1/auth/refresh with the header, no refresh cookie -> $($withHeader.status) $($withHeader.body)"
      Write-Host "  X-Request-Id of that answer: $($withHeader.requestId)"
      $secOk = ($csrf.status -eq 204) -and ($xsrf.Length -gt 0) -and
               ($noHeader.status -eq 403) -and ($noHeader.body -match '"code"\s*:\s*"CSRF_INVALID"') -and
               ($withHeader.status -eq 401) -and ($withHeader.body -match '"code"\s*:\s*"NOT_AUTHENTICATED"') -and
               ($withHeader.requestId) -and ($withHeader.body -match [regex]::Escape('"requestId":"' + $withHeader.requestId + '"'))
      $generated = [bool](Select-String -Path $out -Pattern 'Using generated security password' -Quiet)
      Write-Host "  'Using generated security password' in the log: $generated (must be False)"
      $status['dev profile: CSRF 403, sample 401 body with request id, no generated password'] = $secOk -and (-not $generated)

      # D4: the SMS panel, open in dev (EP-021, EP-022; log 9.7), the first admin's line and the scheduler's line
      $list = Http 'GET' 'http://127.0.0.1:8080/api/v1/dev/sms-messages' (New-Object Microsoft.PowerShell.Commands.WebRequestSession) @{}
      Write-Host "  GET /api/v1/dev/sms-messages, no session -> $($list.status) $($list.body)"
      $clearNo = Http 'DELETE' 'http://127.0.0.1:8080/api/v1/dev/sms-messages' $web @{}
      Write-Host "  DELETE /api/v1/dev/sms-messages without X-XSRF-TOKEN -> $($clearNo.status) $($clearNo.body)"
      $clearYes = Http 'DELETE' 'http://127.0.0.1:8080/api/v1/dev/sms-messages' $web @{ 'X-XSRF-TOKEN' = $xsrf }
      Write-Host "  DELETE /api/v1/dev/sms-messages with the header -> $($clearYes.status)"
      $adminLine = [bool](Select-String -Path $out -Pattern 'First admin \(AC-07\): admin account \d+ created' -Quiet)
      $schedLine = Select-String -Path $out -Pattern 'Scheduler: \d+ job\(s\): .*EventResubmissionJob\.run every PT10M' | Select-Object -First 1
      Write-Host "  first admin created in the log: $adminLine; scheduler line with JB-09: $([bool]$schedLine)"
      $devPassword = [bool](Select-String -Path $out -Pattern 'dev-only-admin-password' -SimpleMatch -Quiet)
      Write-Host "  the first admin's password in the log: $devPassword (must be False)"
      $status['dev profile: SMS panel open (200, CSRF 403, 204)'] = ($list.status -eq 200) -and ($list.body -match '"items"') -and
               ($clearNo.status -eq 403) -and ($clearNo.body -match '"code"\s*:\s*"CSRF_INVALID"') -and ($clearYes.status -eq 204)
      $status['dev profile: first admin created, JB-09 scheduled every 10 minutes'] = $adminLine -and [bool]$schedLine -and (-not $devPassword)
    } else {
      Write-Host '  no healthy answer within 120 s; the tail of the logs:' -ForegroundColor Red
      Get-Content $out -Tail 40 | ForEach-Object { '  ' + $_ }
      Get-Content $err -Tail 20 | ForEach-Object { '  err: ' + $_ }
    }
    Stop-Process -Id $app.Id -Force -ErrorAction SilentlyContinue
    Start-Sleep -Seconds 2
  } else {
    Write-Host "  no jar at $jar (mvnw verify failed?)" -ForegroundColor Red
  }
  $status['dev profile: Flyway, health UP, /v3/api-docs, Swagger UI'] = $devOk

  Step 'The Compose database after the dev run: Flyway still at v014 (D6 adds no migration), and the first admin (AC-07)'
  N docker exec $db psql -U sehatii -d sehatii -p 5433 -c 'select installed_rank, version, description, success from flyway_schema_history order by installed_rank'
  $v14 = (& docker exec $db psql -U sehatii -d sehatii -p 5433 -Atc "select max(version) from flyway_schema_history where success" 2>&1 | Select-Object -First 1)
  $status['Flyway at v014 in the Compose database'] = ("$v14".Trim() -eq '014')
  $adminSql = "select a.id, a.role, a.status, a.language, a.setup_completed_at is not null as set_up, a.email_verified_at is not null as verified, " +
              "a.password_hash like '`$2_`$12`$%' as bcrypt12, (select count(*) from identity.channel_preference c where c.account_id = a.id and c.email_enabled and c.sms_enabled) as channels, " +
              "(select count(*) from identity.account_link l where l.account_id = a.id) as links from identity.account a where a.role = 'ADMIN'"
  N docker exec $db psql -U sehatii -d sehatii -p 5433 -c $adminSql
  $adminRow = (& docker exec $db psql -U sehatii -d sehatii -p 5433 -AtF '|' -c $adminSql 2>&1 | Select-Object -First 1)
  $parts = "$adminRow".Trim() -split '\|'
  $status['first admin in the Compose database: one, ADMIN, ACTIVE, set up, verified, bcrypt 12, channels on, no link'] =
    ($parts.Count -eq 9) -and ($parts[1] -eq 'ADMIN') -and ($parts[2] -eq 'ACTIVE') -and ($parts[4] -eq 't') -and ($parts[5] -eq 't') -and
    ($parts[6] -eq 't') -and ($parts[7] -eq '1') -and ($parts[8] -eq '0')

  if ((-not $SkipDemo) -and (-not $verifyOk)) {
    Step 'Demo profile: SKIPPED, mvnw verify failed, so there is no jar of this code to put in the image'
    $status['demo profile in Compose: health UP'] = $false
  } elseif (-not $SkipDemo) {
    Step 'Demo profile: the backend in Compose (docker compose --profile demo up -d --build backend)'
    N docker compose --profile demo up -d --build backend
    $demoHealth = WaitHttp 'http://127.0.0.1:8080/actuator/health' 120
    & docker compose --profile demo logs backend 2>&1 | ForEach-Object { "$_" } |
      Where-Object { $_ -match '(The following|Schema .* is up to date|Successfully|Started SehatiiApplication|ERROR|SEHATII_JWT|generated security password)' } | ForEach-Object { "  $_" }
    $demoText = BodyText $demoHealth
    if ($demoHealth) { Write-Host "  GET /actuator/health -> $($demoHealth.StatusCode) $demoText" }
    else { Write-Host '  the demo backend gave no healthy answer within 120 s' -ForegroundColor Red }
    $status['demo profile in Compose: health UP'] = ($demoText -match '"status"\s*:\s*"UP"')

    # D4: the panel behind the admin login (log 9.7), the forwarded headers (S7-18), the port, the JSON logs
    $panel = Http 'GET' 'http://127.0.0.1:8080/api/v1/dev/sms-messages' (New-Object Microsoft.PowerShell.Commands.WebRequestSession) @{}
    Write-Host "  GET /api/v1/dev/sms-messages, no session -> $($panel.status) $($panel.body)"
    $plain = Http 'GET' 'http://127.0.0.1:8080/api/v1/auth/csrf' (New-Object Microsoft.PowerShell.Commands.WebRequestSession) @{}
    $proxied = Http 'GET' 'http://127.0.0.1:8080/api/v1/auth/csrf' (New-Object Microsoft.PowerShell.Commands.WebRequestSession) @{ 'X-Forwarded-Proto' = 'https'; 'X-Forwarded-For' = '203.0.113.7' }
    $plainSecure = ($plain.setCookie -match 'XSRF-TOKEN=') -and ($plain.setCookie -match ';\s*Secure')
    $proxiedSecure = ($proxied.setCookie -match 'XSRF-TOKEN=') -and ($proxied.setCookie -match ';\s*Secure')
    Write-Host "  GET /api/v1/auth/csrf over plain HTTP -> $($plain.status), XSRF-TOKEN Secure: $plainSecure (must be False)"
    Write-Host "  the same with X-Forwarded-Proto: https from the laptop -> $($proxied.status), XSRF-TOKEN Secure: $proxiedSecure (must be True)"
    # If the Secure check fails, the address the container sees for the laptop is outside the trusted list. With
    # Docker Desktop that's normally the network's gateway; print it so the list can be adjusted (S7-18 A).
    $gateway = (& docker network inspect "${project}_default" --format '{{range .IPAM.Config}}{{.Gateway}} {{end}}' 2>&1 | ForEach-Object { "$_" }) -join ' '
    Write-Host "  Compose network gateway (how the laptop usually appears to the backend): $($gateway.Trim()); trusted by default: 127.0.0.0/8, ::1/128, 172.16.0.0/12"
    $binding = (& docker port "$project-backend-1" 8080 2>&1 | ForEach-Object { "$_" })
    Write-Host "  published port: $($binding -join ', ') (must be 127.0.0.1 only)"
    $demoLines = @(& docker compose --profile demo logs --no-log-prefix backend 2>&1 | ForEach-Object { "$_" })
    $json = @($demoLines | Where-Object { $_.StartsWith('{"@timestamp"') })
    $codeInLog = @($demoLines | Where-Object { $_ -match 'Simulated SMS \d+ to ' })
    Write-Host "  JSON log lines: $($json.Count) of $($demoLines.Count); a line with an SMS text: $($codeInLog.Count) (must be 0)"
    $status['demo profile: SMS panel 401 without a session (admin only)'] = ($panel.status -eq 401) -and ($panel.body -match '"code"\s*:\s*"NOT_AUTHENTICATED"')
    $status['demo profile: forwarded proto trusted from the laptop (Secure only with it), port on 127.0.0.1 only'] =
      (-not $plainSecure) -and $proxiedSecure -and (($binding -join ' ') -match '^127\.0\.0\.1:8080$')
    $status['demo profile: logs are JSON (ECS)'] = ($json.Count -gt 0) -and ($codeInLog.Count -eq 0)
    N docker compose --profile demo rm -s -f backend
  }

  Step 'Summary'
  foreach ($k in $status.Keys) {
    $v = $status[$k]
    $word = if ($v -eq $null) { 'RETRY' } elseif ($v) { 'PASS' } else { 'FAIL' }
    $color = if ($v -eq $null) { 'Yellow' } elseif ($v) { 'Green' } else { 'Red' }
    Write-Host ("  {0,-4}  {1}" -f $word, $k) -ForegroundColor $color
  }
  Write-Host ''
  Write-Host "PostgreSQL and Mailpit stay up for development (docker compose down stops project $project only)."
  Write-Host 'Send d6-result.txt back, then push and send the CI run (guide section 30).'
}
finally {
  Pop-Location
  Stop-Transcript | Out-Null
}
