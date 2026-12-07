$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '../model-providers-config.ps1')
$temporary = Join-Path ([IO.Path]::GetTempPath()) ('model-provider-test-' + [guid]::NewGuid().ToString('N') + '.json')
$names = @('LOCAL_AI_CHAT_PROVIDER', 'LOCAL_AI_CHAT_BASE_URL', 'LOCAL_AI_CHAT_MODEL', 'LOCAL_AI_CHAT_API_KEY_FILE', 'LOCAL_AI_RESEARCH_PROVIDER', 'LOCAL_AI_EMBEDDING_PROVIDER', 'LOCAL_AI_EMBEDDING_MODEL', 'LOCAL_AI_EMBEDDING_REVISION')
$saved = @{}
foreach ($name in $names) { $saved[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
try {
    Set-ModelProviderEnvironment $temporary
    [IO.File]::WriteAllText($temporary, '{"chat":{"provider":"OPENAI","baseUrl":"https://api.example/v1","model":"chat-model","apiKeyFile":"C:/private/model.key"},"research":{"provider":"OLLAMA"},"embedding":{"provider":"OPENAI","model":"embed-model","revision":"r1"}}')
    Set-ModelProviderEnvironment $temporary
    if ($env:LOCAL_AI_CHAT_PROVIDER -ne 'OPENAI' -or $env:LOCAL_AI_CHAT_API_KEY_FILE -ne 'C:/private/model.key' -or $env:LOCAL_AI_RESEARCH_PROVIDER -ne 'OLLAMA' -or $env:LOCAL_AI_EMBEDDING_REVISION -ne 'r1' -or $env:LOCAL_AI_EMBEDDING_MODEL -ne 'embed-model') { throw 'Role environment mapping failed.' }
    foreach ($json in @('{"chat":{"apiKey":"do-not-accept"}}', '{"unknown":{}}', '{"chat":{"provider":"invalid"}}', '{"chat":{"apiKeyFile":"relative.key"}}', '{"chat":{"model":123}}')) {
        [IO.File]::WriteAllText($temporary, $json)
        $rejected = $false
        try { Set-ModelProviderEnvironment $temporary } catch { $rejected = $true }
        if (-not $rejected) { throw 'Invalid model config was accepted.' }
    }
    Write-Output 'Model provider mapping and validation tests passed.'
} finally {
    Remove-Item -LiteralPath $temporary -ErrorAction SilentlyContinue
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $saved[$name], 'Process') }
}
