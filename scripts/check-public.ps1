param([Parameter(Mandatory)][uri]$BaseUrl)
$ErrorActionPreference = 'Stop'
if ($BaseUrl.Scheme -ne 'https' -or $BaseUrl.UserInfo) { throw 'Use an HTTPS site URL without credentials.' }
$base = $BaseUrl.GetLeftPart([System.UriPartial]::Authority)
foreach ($path in '/tasks', '/api/v1/csrf') {
    for ($attempt = 1; $attempt -le 2; $attempt++) {
        $watch = [System.Diagnostics.Stopwatch]::StartNew()
        try {
            $response = Invoke-WebRequest -UseBasicParsing -Uri ($base + $path) -TimeoutSec 100
            if ($response.StatusCode -ne 200) { throw 'Unexpected HTTP response' }
            if ($path -eq '/tasks' -and $response.Content -notmatch '/assets/index-') { throw 'Invalid app page' }
            if ($path -eq '/api/v1/csrf' -and !($response.Content | ConvertFrom-Json).data.token) { throw 'Session unavailable' }
            Write-Output ("OK {0}  {1:N2}s" -f $path, $watch.Elapsed.TotalSeconds)
            break
        } catch {
            if ($attempt -eq 2) { throw "Cannot connect to $path. Check the network or switch to the local demo." }
            Write-Output "Retrying $path ..."
            Start-Sleep -Seconds 2
        }
    }
}
