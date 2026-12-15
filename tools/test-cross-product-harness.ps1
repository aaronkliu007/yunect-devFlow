$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
Push-Location $repo
try {
    $report = 'devflow-app/target/surefire-reports/TEST-com.yunect.devflow.app.CrossProductHttpHarness.xml'
    if (Test-Path -LiteralPath $report) { Remove-Item -LiteralPath $report }
    & mvn -pl devflow-app -am test '-Dtest=CrossProductHttpHarness' '-Dsurefire.failIfNoSpecifiedTests=false' '-Ddevflow.cross-product-harness=true' -q
    if ($LASTEXITCODE -ne 0) { throw 'DevFlow local cross-product harness failed.' }
    if (-not (Test-Path -LiteralPath $report)) { throw 'Missing DevFlow harness report.' }
    [xml]$result = Get-Content -LiteralPath $report -Raw
    if ([int]$result.testsuite.tests -ne 1 -or [int]$result.testsuite.failures -ne 0 -or [int]$result.testsuite.errors -ne 0 -or [int]$result.testsuite.skipped -ne 0) { throw 'DevFlow harness test did not execute successfully.' }
} finally { Pop-Location }
