function Set-ModelProviderEnvironment($Filename) {
    if (-not (Test-Path -LiteralPath $Filename)) { return }
    if ((Get-Item -LiteralPath $Filename).Length -gt 16384) { throw 'Model provider config exceeds size limit.' }
    $config = Get-Content -LiteralPath $Filename -Raw -Encoding UTF8 | ConvertFrom-Json
    foreach ($role in $config.PSObject.Properties) {
        if ($role.Name -notin @('chat', 'research', 'embedding')) { throw 'Unknown model provider role.' }
        foreach ($field in $role.Value.PSObject.Properties) {
            $names = @{ provider = 'PROVIDER'; baseUrl = 'BASE_URL'; model = 'MODEL'; apiKeyFile = 'API_KEY_FILE'; revision = 'REVISION'; structuredMode = 'STRUCTURED_MODE' }
            if (-not $names.ContainsKey($field.Name) -or $field.Value -isnot [string] -or $field.Value.Length -gt 1000 -or $field.Value -match '[\x00-\x1f]') {
                throw 'Invalid model provider field; keys must be stored in a separate private file.'
            }
            if ($field.Name -eq 'provider' -and $field.Value -notin @('OLLAMA', 'OPENAI')) { throw 'Model provider must be OLLAMA or OPENAI.' }
            if ($field.Name -eq 'baseUrl' -and $field.Value) {
                $origin = $null
                if (-not [uri]::TryCreate($field.Value, [UriKind]::Absolute, [ref]$origin) -or $origin.UserInfo -or $origin.Query -or $origin.Fragment -or
                    -not ($origin.Scheme -eq 'https' -or ($origin.Scheme -eq 'http' -and $origin.Host -in @('127.0.0.1', 'localhost', '[::1]')))) {
                    throw 'Model endpoint requires HTTPS or local HTTP, without embedded credentials, query or fragment.'
                }
            }
            if ($field.Name -eq 'apiKeyFile' -and $field.Value -and ($field.Value -notmatch '^[a-zA-Z]:[\\/]' -or $field.Value.Substring(2).Contains(':'))) {
                throw 'Model API key file must be an absolute local Windows path.'
            }
            [Environment]::SetEnvironmentVariable('LOCAL_AI_' + $role.Name.ToUpperInvariant() + '_' + $names[$field.Name], $field.Value, 'Process')
        }
    }
}
