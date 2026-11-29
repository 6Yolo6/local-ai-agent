param(
    [ValidateSet('all', 'ollama', 'backend', 'frontend', 'router')][string]$Service = 'all',
    [ValidateSet('ollama', 'backend', 'frontend', 'router')][string[]]$Services,
    [switch]$Build,
    [switch]$PullModel,
    [switch]$ServiceHost
)
. "$PSScriptRoot/local-common.ps1"
Initialize-LocalDirectories
$needed = if ($Services) { @('ollama', 'backend', 'router', 'frontend') | Where-Object { $_ -in $Services } } elseif ($Service -eq 'all') { @('ollama', 'backend', 'router', 'frontend') } else { @($Service) }
. "$PSScriptRoot/service-host.ps1"
if (-not $ServiceHost) {
    $waitSeconds = if ($Build) { 1200 } else { 300 }
    Invoke-IndependentLocalStartup -Services $needed -Build:$Build -PullModel:$PullModel -WaitSeconds $waitSeconds
    return
}
if ([LocalAiIndependentProcess]::InJob()) {
    throw 'Persistent services must be launched outside the calling Windows Job. No service was started.'
}
foreach ($item in $needed) {
    switch ($item) {
        'ollama' {
            if (-not (Test-LocalHttp "$OllamaUrl/api/version")) {
                Assert-FreePort $OllamaPort
                Start-LocalProcess 'ollama' $NodeExe @(('"' + (Join-Path $PSScriptRoot 'service-launcher.cjs') + '"'), 'ollama') $ProjectRoot
                Wait-LocalHttp 'ollama' "$OllamaUrl/api/version"
                Wait-LifecycleReady 'ollama'
            }
            $tags = Invoke-RestMethod -Uri "$OllamaUrl/api/tags" -TimeoutSec 5
            if ($LocalConfig.model -notin @($tags.models.name)) {
                if (-not $PullModel) { throw "Model $($LocalConfig.model) is missing. Run start-local.ps1 -Service ollama -PullModel." }
                & $OllamaExe pull $LocalConfig.model
                if ($LASTEXITCODE -ne 0) { throw 'Model download failed.' }
            }
        }
        'backend' {
            if (Get-ServiceRecord 'backend') {
                if ($Build) { throw 'Stop the managed backend before rebuilding it.' }
                Write-Host 'backend already running.'
                continue
            }
            Assert-FreePort 5000
            $jar = Join-Path $ProjectRoot 'backend/target/local-ai-agent-1.0.0.jar'
            if ($Build -or -not (Test-Path -LiteralPath $jar)) {
                & $MavenExe "-Dmaven.repo.local=$MavenRepository" '-f' (Join-Path $ProjectRoot 'backend/pom.xml') 'verify'
                if ($LASTEXITCODE -ne 0) { throw 'Backend build or tests failed.' }
            }
            # Run an immutable copy: a direct Maven build must never replace a live JVM archive.
            $artifactHash = (Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash.ToLowerInvariant()
            $runtimeDirectory = Join-Path $LocalDir "runtime/backend/$artifactHash"
            $runtimeJar = Join-Path $runtimeDirectory 'local-ai-agent.jar'
            New-Item -ItemType Directory -Force -Path $runtimeDirectory | Out-Null
            if (-not (Test-Path -LiteralPath $runtimeJar)) {
                Copy-Item -LiteralPath $jar -Destination $runtimeJar
            }
            if ((Get-FileHash -LiteralPath $runtimeJar -Algorithm SHA256).Hash.ToLowerInvariant() -ne $artifactHash) {
                throw 'Backend runtime archive verification failed.'
            }
            $javaArguments = @('-Xms128m', '-Xmx384m', '-Dfile.encoding=UTF-8', '-jar', ('"' + $runtimeJar + '"'))
            if ($LocalConfig.PSObject.Properties['gyingBaseUrl']) {
                $origin = $LocalConfig.gyingBaseUrl
                if ($origin -isnot [string] -or $origin -cnotmatch '\Ahttp://127\.0\.0\.1:[1-9][0-9]{0,4}\z' -or
                    [int]($origin.Split(':')[-1]) -gt 65535) { throw 'gyingBaseUrl must be an HTTP IPv4 loopback origin with an explicit port.' }
                $javaArguments += '--local-ai.gying.base-url=' + $origin
            }
            Start-LocalProcess 'backend' $JavaExe $javaArguments $ProjectRoot
            Wait-LocalHttp 'backend' 'http://127.0.0.1:5000/api/health'
            Wait-LifecycleReady 'backend'
        }
        'router' {
            if (Get-ServiceRecord 'router') { Write-Host 'router already running.'; continue }
            Assert-FreePort 5002
            $dir = Join-Path $ProjectRoot 'router-layer'
            if (-not (Test-Path -LiteralPath (Join-Path $dir 'node_modules'))) {
                & $NpmExe --prefix $dir ci
                if ($LASTEXITCODE -ne 0) { throw 'Router dependencies failed.' }
            }
            Start-LocalProcess 'router' $NodeExe @(('"' + (Join-Path $PSScriptRoot 'service-launcher.cjs') + '"'), 'router') $dir
            Wait-LocalHttp 'router' 'http://127.0.0.1:5002/health'
            Wait-LifecycleReady 'router'
        }
        'frontend' {
            if (Get-ServiceRecord 'frontend') { Write-Host 'frontend already running.'; continue }
            Assert-FreePort 3000
            $dir = Join-Path $ProjectRoot 'frontend'
            if (-not (Test-Path -LiteralPath (Join-Path $dir 'node_modules'))) {
                & $LocalConfig.pnpmExe --dir $dir install --frozen-lockfile --store-dir (Join-Path $LocalConfig.cacheDir 'pnpm')
                if ($LASTEXITCODE -ne 0) { throw 'Frontend dependencies failed.' }
            }
            Start-LocalProcess 'frontend' $NodeExe @(('"' + (Join-Path $PSScriptRoot 'service-launcher.cjs') + '"'), 'frontend') $dir
            Wait-LocalHttp 'frontend' 'http://127.0.0.1:3000'
            Wait-LifecycleReady 'frontend'
        }
    }
}
Write-Host 'Frontend http://127.0.0.1:3000 | Backend http://127.0.0.1:5000 | Router http://127.0.0.1:5002'
