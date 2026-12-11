param([Parameter(Mandatory=$true)][string]$OutputDirectory)
$ErrorActionPreference='Stop'
$repo=Split-Path -Parent $PSScriptRoot
$output=[IO.Path]::GetFullPath($OutputDirectory)
function Assert-EmptyOutput {
    if (Test-Path -LiteralPath $output) {
        if (!(Test-Path -LiteralPath $output -PathType Container) -or (Get-ChildItem -LiteralPath $output -Force | Select-Object -First 1)) {
            throw '输出目录必须不存在或为空。'
        }
    }
}
Assert-EmptyOutput
Push-Location $repo
try {
    $head=(& git rev-parse HEAD).Trim()
    if ($LASTEXITCODE -ne 0) { throw '无法读取 Git 版本。' }
    $dirty=(@(& git status --porcelain --untracked-files=normal).Count -gt 0)
    if ($LASTEXITCODE -ne 0) { throw '无法读取 Git 工作区状态。' }
    & mvn -q -pl devflow-app -am '-DskipTests' package
    if ($LASTEXITCODE -ne 0) { throw '后端构建失败。' }
    $jar=Join-Path $repo 'devflow-app/target/devflow-app-1.0.0-SNAPSHOT.jar'
    if (!(Test-Path -LiteralPath $jar -PathType Leaf)) { throw '后端产物不存在。' }
    $names=@('VITE_LOCAL_AUTH','VITE_OIDC_AUTHORITY','VITE_OIDC_CLIENT_ID','VITE_OIDC_SCOPE','VITE_MSGFLOW_ORIGIN')
    $previous=@{}; foreach($name in $names) { $previous[$name]=[Environment]::GetEnvironmentVariable($name,'Process') }
    try {
        $env:VITE_LOCAL_AUTH='true'; $env:VITE_OIDC_AUTHORITY=''; $env:VITE_OIDC_CLIENT_ID=''; $env:VITE_OIDC_SCOPE=''; $env:VITE_MSGFLOW_ORIGIN=''
        Push-Location (Join-Path $repo 'devflow-web')
        try { & pnpm build; if ($LASTEXITCODE -ne 0) { throw '前端构建失败。' } } finally { Pop-Location }
    } finally { foreach($name in $names) { [Environment]::SetEnvironmentVariable($name,$previous[$name],'Process') } }
    $dist=Join-Path $repo 'devflow-web/dist'
    if (!(Test-Path -LiteralPath (Join-Path $dist 'index.html') -PathType Leaf)) { throw '前端产物不存在。' }
    Assert-EmptyOutput
    New-Item -ItemType Directory -Path $output,(Join-Path $output 'deploy'),(Join-Path $output 'docs') -Force | Out-Null
    Copy-Item -LiteralPath $jar -Destination (Join-Path $output 'devflow-app.jar')
    Copy-Item -LiteralPath $dist -Destination (Join-Path $output 'web') -Recurse
    Copy-Item -LiteralPath (Join-Path $repo 'devflow-web/deploy/nginx.conf') -Destination (Join-Path $output 'deploy/nginx.conf')
    Copy-Item -LiteralPath (Join-Path $repo 'devflow-app/deploy/Dockerfile') -Destination (Join-Path $output 'deploy/backend.Dockerfile')
    foreach($name in @('compose.validation.yml','mysql-recovery.md','backup-mysql.sh','restore-mysql.sh','attachment_archive.py','restore_point.py','isolated_restore_point.py')) {
        Copy-Item -LiteralPath (Join-Path $repo "deploy/$name") -Destination (Join-Path $output "deploy/$name")
    }
    Copy-Item -LiteralPath (Join-Path $repo 'docs/architecture/2026-12-04-tenant-module-migration.md') -Destination (Join-Path $output 'docs/database-migration.md')
    Copy-Item -LiteralPath (Join-Path $repo 'tools/verify-validation-bundle.py') -Destination (Join-Path $output 'verify-validation-bundle.py')
    $frontend=Get-Content -LiteralPath (Join-Path $repo 'devflow-web/deploy/Dockerfile') -Raw
    if (!$frontend.Contains('COPY dist/ /usr/share/nginx/html/')) { throw '前端镜像契约已变化。' }
    $frontend.Replace('COPY dist/ /usr/share/nginx/html/','COPY web/ /usr/share/nginx/html/') | Set-Content -LiteralPath (Join-Path $output 'deploy/frontend.Dockerfile') -Encoding utf8NoBOM
    $backend=Get-Content -LiteralPath (Join-Path $output 'deploy/backend.Dockerfile') -Raw
    $backend.Replace('ARG APP_JAR=target/devflow-app-1.0.0-SNAPSHOT.jar','ARG APP_JAR=devflow-app.jar') | Set-Content -LiteralPath (Join-Path $output 'deploy/backend.Dockerfile') -Encoding utf8NoBOM
    Copy-Item -LiteralPath (Join-Path $repo 'deploy/README.validation-bundle.md') -Destination (Join-Path $output 'README.md')
    $files=@(Get-ChildItem -LiteralPath $output -File -Recurse | ForEach-Object {
        [ordered]@{path=$_.FullName.Substring($output.TrimEnd('\','/').Length+1).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}
    } | Sort-Object path)
    [ordered]@{purpose='standalone-development-validation';gitHead=$head;dirty=$dirty;backendTests='not-run';files=$files} | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $output 'manifest.json') -Encoding utf8NoBOM
    Write-Output "开发验证包：$output"
} finally { Pop-Location }
