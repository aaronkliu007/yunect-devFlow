param([Parameter(Mandatory=$true)][string]$OutputDirectory)
$ErrorActionPreference='Stop'
$previousEncoding=[Environment]::GetEnvironmentVariable('PYTHONIOENCODING','Process')
[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false)
$env:PYTHONIOENCODING='utf-8'
$script=Join-Path $PSScriptRoot 'build_standalone_validation_bundle.py'
$python=Get-Command python -ErrorAction SilentlyContinue
try {
    if ($python) {
        & $python.Source $script $OutputDirectory
    } else {
        $launcher=Get-Command py -ErrorAction SilentlyContinue
        if (!$launcher) { throw '需要 Python 3.9 或更新版本。' }
        & $launcher.Source -3 $script $OutputDirectory
    }
    $result=$LASTEXITCODE
} finally { [Environment]::SetEnvironmentVariable('PYTHONIOENCODING',$previousEncoding,'Process') }
exit $result
