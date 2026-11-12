# Sehatii - step 7, D3 - every version we pin, checked where it is actually downloaded from: Maven Central for the
# Maven artifacts, Docker Hub for the images (your rule of 6 November 2026). A release tag or a README is not
# evidence that a version can be built.
#
# What changed from tools\step7-d2_v1.0\check-pins.ps1 (your D2 finding): a lookup that fails is tried once more
# after 5 seconds, and a registry that can't be reached is reported as UNREACHABLE, apart from a version that is
# really MISSING. D2's second run said "MISSING postgres:17" only because Docker Hub didn't answer at that moment.
#
#   powershell -ExecutionPolicy Bypass -File tools\step7-d3_v1.0\check-pins.ps1 -Repo C:\path\to\sehatii
# It prints one line per pin and ends with one of:
#   PINS: ALL n OK                         exit code 0
#   PINS: m MISSING, u UNREACHABLE OF n    exit code 1 (something is missing)
#   PINS: u UNREACHABLE OF n               exit code 2 (nothing missing, but not everything could be checked)
# It changes nothing.

param([Parameter(Mandatory = $true)][string]$Repo)

$ErrorActionPreference = 'Continue'
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
$backend = Join-Path (Resolve-Path $Repo).Path 'backend'
[xml]$pom = Get-Content (Join-Path $backend 'pom.xml') -Raw
$props = $pom.project.properties

function Text($response) {
  if ($response.Content -is [byte[]]) { return [Text.Encoding]::UTF8.GetString($response.Content) }
  return [string]$response.Content
}

# HTTP status of a failed Invoke-WebRequest, or 0 when no server answered (DNS, TLS, timeout, connection).
function StatusOf($errorRecord) {
  $resp = $errorRecord.Exception.Response
  if ($resp -ne $null) { return [int]$resp.StatusCode }
  return 0
}

$maven = @(
  @{ g = 'org.springframework.boot';      a = 'spring-boot-starter-parent';          v = $pom.project.parent.version; why = 'the parent (TC-16)' },
  @{ g = 'org.springframework.modulith';  a = 'spring-modulith-bom';                 v = $props.'spring-modulith.version'; why = 'Initializr''s mapping for Boot 4.1.x' },
  @{ g = 'org.springdoc';                 a = 'springdoc-openapi-starter-webmvc-ui'; v = $props.'springdoc.version'; why = 'Initializr''s mapping for Boot 4.1.x' },
  @{ g = 'com.bucket4j';                  a = 'bucket4j_jdk17-core';                 v = $props.'bucket4j.version'; why = 'rate limits (log 16.4)' },
  @{ g = 'com.googlecode.libphonenumber'; a = 'libphonenumber';                      v = $props.'libphonenumber.version'; why = 'pinned by log 4.8' },
  @{ g = 'org.openapitools.openapidiff';  a = 'openapi-diff-core';                   v = '2.1.7'; why = 'the contract check (S7-07 A)' }
)

$missing = 0
$unreachable = 0
$checked = 0

Write-Host '=== Maven Central'
foreach ($m in $maven) {
  $checked++
  $url = 'https://repo.maven.apache.org/maven2/' + $m.g.Replace('.', '/') + '/' + $m.a + '/maven-metadata.xml'
  $meta = $null
  $code = 0
  for ($try = 1; $try -le 2 -and $meta -eq $null; $try++) {
    try {
      [xml]$meta = Text (Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 20)
    } catch {
      $code = StatusOf $_
      if ($code -eq 404) { break }
      if ($try -eq 1) { Start-Sleep -Seconds 5 }
    }
  }
  $coords = "{0}:{1}:{2}" -f $m.g, $m.a, $m.v
  if ($meta -ne $null) {
    $versions = @($meta.metadata.versioning.versions.version)
    $latest = $meta.metadata.versioning.release
    if ($versions -contains $m.v) {
      Write-Host ("  ok          {0}  (newest release on Central: {1}; {2})" -f $coords, $latest, $m.why)
    } else {
      $missing++
      Write-Host ("  MISSING     {0}  (Central lists the artifact, not this version; newest: {1})" -f $coords, $latest)
    }
  } elseif ($code -eq 404) {
    $missing++
    Write-Host ("  MISSING     {0}  (Central has no such artifact: 404)" -f $coords)
  } else {
    $unreachable++
    $why = if ($code -eq 0) { 'no answer' } else { "HTTP $code" }
    Write-Host ("  UNREACHABLE {0}  (Central didn't answer twice: {1}; not a verdict on the version)" -f $coords, $why)
  }
}

Write-Host '=== Docker Hub (images in backend\compose.yaml)'
$images = Select-String -Path (Join-Path $backend 'compose.yaml') -Pattern '^\s*image:\s*(\S+)' | ForEach-Object { $_.Matches[0].Groups[1].Value }
foreach ($img in $images) {
  if ($img -like 'sehatii-*') { continue }
  $checked++
  $out = ''
  $ok = $false
  for ($try = 1; $try -le 2 -and -not $ok; $try++) {
    $out = (& docker manifest inspect $img 2>&1 | Out-String)
    if ($LASTEXITCODE -eq 0) { $ok = $true } elseif ($out -match 'no such manifest|manifest unknown|not found') { break } elseif ($try -eq 1) { Start-Sleep -Seconds 5 }
  }
  if ($ok) {
    Write-Host "  ok          $img"
  } elseif ($out -match 'no such manifest|manifest unknown|not found') {
    $missing++
    Write-Host "  MISSING     $img (Docker Hub has no such tag)"
  } else {
    $unreachable++
    $first = ($out -split "`n" | Where-Object { $_.Trim() } | Select-Object -First 1)
    Write-Host "  UNREACHABLE $img (Docker Hub didn't answer twice: $first)"
  }
}

Write-Host ''
if ($missing -eq 0 -and $unreachable -eq 0) { Write-Host "PINS: ALL $checked OK"; exit 0 }
if ($missing -gt 0) { Write-Host "PINS: $missing MISSING, $unreachable UNREACHABLE OF $checked"; exit 1 }
Write-Host "PINS: $unreachable UNREACHABLE OF $checked"
exit 2
