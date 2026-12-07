param(
    [Parameter(Mandatory=$true)][string]$MsgFlowRepository,
    [Parameter(Mandatory=$true)][string]$BindAddress,
    [Parameter(Mandatory=$true)][string]$OutputDirectory
)
$ErrorActionPreference='Stop'
$repo=Split-Path -Parent $PSScriptRoot
$msg=(Resolve-Path -LiteralPath $MsgFlowRepository).Path
$output=[IO.Path]::GetFullPath($OutputDirectory)
function Assert-EmptyOutput {
    if(Test-Path -LiteralPath $output){
        if(!(Test-Path -LiteralPath $output -PathType Container) -or (Get-ChildItem -LiteralPath $output -Force | Select-Object -First 1)){throw '输出目录必须不存在或为空。'}
    }
}
Assert-EmptyOutput
$runner=Join-Path $msg 'tools/test-packaged-cross-product.ps1'
if(!(Test-Path -LiteralPath $runner -PathType Leaf)){throw '未找到 msgFlow 联调脚本。'}
Push-Location $repo
try {
    & mvn -q -pl devflow-app -am '-DskipTests' package
    if($LASTEXITCODE -ne 0){throw 'DevFlow 可执行包构建失败。'}
    $jar=Join-Path $repo 'devflow-app/target/devflow-app-1.0.0-SNAPSHOT.jar'
    if(!(Test-Path -LiteralPath $jar -PathType Leaf)){throw '未找到 DevFlow 可执行包。'}
    $jarHash=(Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash
    $names=@('MSGFLOW_TEST_RUNTIME_ORIGIN','MSGFLOW_TEST_STALL_MESSAGE','MSGFLOW_TEST_STALL_PUBLISH','MSGFLOW_TEST_STALL_REVALIDATE','VITE_OIDC_AUTHORITY','VITE_OIDC_CLIENT_ID','VITE_OIDC_SCOPE')
    $previous=@{};foreach($name in $names){$previous[$name]=[Environment]::GetEnvironmentVariable($name,'Process')}
    try {
        $env:MSGFLOW_TEST_RUNTIME_ORIGIN='true';$env:MSGFLOW_TEST_STALL_MESSAGE='false';$env:MSGFLOW_TEST_STALL_PUBLISH='false';$env:MSGFLOW_TEST_STALL_REVALIDATE='false';$env:VITE_OIDC_AUTHORITY='';$env:VITE_OIDC_CLIENT_ID='';$env:VITE_OIDC_SCOPE=''
        $lines=@(& pwsh -NoProfile -File $runner -DevFlowRepository $repo -DevFlowJar $jar -BindAddress $BindAddress -PackagedMsgFlow -BuiltDevFlowWeb -OnboardUsers)
        if($LASTEXITCODE -ne 0){throw '两产品浏览器验证失败，未生成交付包。'}
    } finally {foreach($name in $names){[Environment]::SetEnvironmentVariable($name,$previous[$name],'Process')}}
    $pass=@($lines | Where-Object {$_ -is [string] -and $_ -match '^PASS packaged cross-product browser: '})
    if($pass.Count -ne 1){throw '未找到完整的浏览器验证结果。'}
    $report=$pass[0].Substring('PASS packaged cross-product browser: '.Length)
    $dist=Join-Path $report 'devflow-web-dist'
    if(!(Test-Path -LiteralPath (Join-Path $dist 'index.html') -PathType Leaf)){throw '未找到已验证的前端构建产物。'}
    if((Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash -ne $jarHash){throw '验证期间应用包发生变化。'}
    $testOrigin=(Get-Content -LiteralPath (Join-Path $report 'ready.json') -Raw | ConvertFrom-Json).origin
    if(!$testOrigin){throw '测试地址不可用。'}
    if(Get-ChildItem -LiteralPath $dist -Recurse -File | Where-Object {$_.Extension -in @('.js','.html','.css')} | Select-String -SimpleMatch -Pattern $testOrigin | Select-Object -First 1){throw '前端包含测试环境地址。'}
    $locations=@(
        @{module='tenant';library='devflow-tenant-service-';path='db/migration/tenant/'},
        @{module='project';library='devflow-project-service-';path='db/migration/project/'},
        @{module='work-item';library='devflow-work-item-service-';path='db/migration/workitem/'},
        @{module='local-auth';library='devflow-security-local-';path='db/migration/local_auth/'}
    )
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $application=[IO.Compression.ZipFile]::OpenRead($jar)
    try {
        $modules=@(foreach($location in $locations){
            $libraries=@($application.Entries | Where-Object {$_.FullName.StartsWith('BOOT-INF/lib/'+$location.library) -and $_.FullName.EndsWith('.jar')})
            if($libraries.Count -ne 1){throw '应用包的模块制品不完整。'}
            $memory=[IO.MemoryStream]::new();$stream=$libraries[0].Open()
            try{$stream.CopyTo($memory)}finally{$stream.Dispose()};$memory.Position=0
            $nested=[IO.Compression.ZipArchive]::new($memory,[IO.Compression.ZipArchiveMode]::Read)
            try {
                $scripts=@($nested.Entries | Where-Object {$_.FullName.StartsWith($location.path) -and $_.Name -match '^V[0-9]+__.+\.sql$'} | Sort-Object {[int]([regex]::Match($_.Name,'^V([0-9]+)__').Groups[1].Value)})
                if(!$scripts.Count){throw '表结构预览不完整。'}
                $seen=@{};$files=@(foreach($script in $scripts){
                    $version=[int]([regex]::Match($script.Name,'^V([0-9]+)__').Groups[1].Value)
                    if($seen.ContainsKey($version)){throw '表结构版本重复。'};$seen[$version]=$true
                    $bytes=[IO.MemoryStream]::new();$input=$script.Open();try{$input.CopyTo($bytes)}finally{$input.Dispose()}
                    try{$content=$bytes.ToArray()}finally{$bytes.Dispose()}
                    [ordered]@{version=$version;path=$script.FullName;sha256=[Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($content)).ToLowerInvariant();sql=[Text.Encoding]::UTF8.GetString($content)}
                })
                [ordered]@{module=$location.module;files=$files}
            } finally {$nested.Dispose();$memory.Dispose()}
        })
    } finally {$application.Dispose()}
    $preview=[ordered]@{executed=$false;mode='shared-test-only';modules=$modules}
    $dockerfile=Get-Content -LiteralPath (Join-Path $repo 'devflow-web/deploy/Dockerfile') -Raw
    if(!$dockerfile.Contains('COPY dist/ /usr/share/nginx/html/')){throw '前端镜像契约已变化。'}
    $dockerfile=$dockerfile.Replace('COPY dist/ /usr/share/nginx/html/','COPY web/ /usr/share/nginx/html/')
    Assert-EmptyOutput
    New-Item -ItemType Directory -Path $output,(Join-Path $output 'deploy'),(Join-Path $output 'docs/integrations') -Force | Out-Null
    Copy-Item -LiteralPath $jar -Destination (Join-Path $output 'devflow-app.jar')
    if((Get-FileHash -LiteralPath (Join-Path $output 'devflow-app.jar') -Algorithm SHA256).Hash -ne $jarHash){throw '复制后的应用包不一致。'}
    Copy-Item -LiteralPath $dist -Destination (Join-Path $output 'web') -Recurse
    Copy-Item -LiteralPath (Join-Path $repo 'devflow-web/deploy/nginx.conf') -Destination (Join-Path $output 'deploy/nginx.conf')
    Copy-Item -LiteralPath (Join-Path $repo 'docs/integrations/devflow-open-api.md') -Destination (Join-Path $output 'docs/integrations/devflow-open-api.md')
    $preview | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $output 'schema-preview.json') -Encoding utf8NoBOM
    Set-Content -LiteralPath (Join-Path $output 'deploy/Dockerfile') -Value $dockerfile -Encoding utf8NoBOM
    $readme=@'
# DevFlow 交接开发验证包

本包与 msgFlow 分别部署，不包含 msgFlow、数据库、账号或密钥。两产品自行维护用户、角色和权限。

- `schema-preview.json` 是共享测试库所需 SQL 的只读预览，不会执行数据库操作。由部署者先确认目标和内容，再按 `docs/integrations/devflow-open-api.md` 执行迁移、初始化本地账号。
- `devflow-app.jar` 是 DevFlow 可执行包；在部署环境配置 msgFlow Open API 和浏览器可访问的 `devflow.msgflow.public-origin`。
- `web/` 是已构建的桌面静态页面，启用本地登录，未写入 msgFlow 地址。可在本包根目录运行 `docker build -f deploy/Dockerfile -t devflow-web:trial .`；按 `deploy/nginx.conf` 配置 `devflow-api:8080`，并由可信 HTTPS 网关对外提供访问。
- `manifest.json` 列出文件的 SHA-256。数据库、密钥、证书和网络应由部署者单独配置。

本包仅完成隔离开发环境验证，DevFlow 使用共享库测试模式；分库试点和真实环境尚未验收。
'@
    Set-Content -LiteralPath (Join-Path $output 'README.md') -Value $readme -Encoding utf8NoBOM
    $files=@(Get-ChildItem -LiteralPath $output -File -Recurse | ForEach-Object {
        $relative=$_.FullName.Substring($output.TrimEnd('\','/').Length+1).Replace('\','/')
        [ordered]@{path=$relative;sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}
    } | Sort-Object path)
    $manifest=[ordered]@{crossProductBrowserTest='passed';devflowDatabaseMode='shared-test-only';generatedAtUtc=[DateTime]::UtcNow.ToString('o');files=$files}
    $manifest | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $output 'manifest.json') -Encoding utf8NoBOM
    Write-Output "验证包：$output"
} finally {Pop-Location}
