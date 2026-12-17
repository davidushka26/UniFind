param(
    [string]$BaseUrl = 'http://127.0.0.1:8081',
    [switch]$IdentityUnavailable
)

$ErrorActionPreference = 'Stop'
$api = $BaseUrl.TrimEnd('/') + '/api/v1'
$runId = [Guid]::NewGuid().ToString('N')
$password = [Guid]::NewGuid().ToString('N') + '!Aa1'

function Invoke-Api {
    param([string]$Method, [string]$Path, $Body = $null, [string]$Token = '',
        [int[]]$ExpectedStatus = @(200), [string[]]$ExpectedError = @())
    $request = [Net.Http.HttpRequestMessage]::new([Net.Http.HttpMethod]::new($Method), "$api$Path")
    try {
        if ($Token) {
            $request.Headers.Authorization = [Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer', $Token)
        }
        if ($null -ne $Body) {
            $json = $Body | ConvertTo-Json -Depth 5
            $request.Content = [Net.Http.StringContent]::new($json, [Text.Encoding]::UTF8, 'application/json')
        }
        $response = $http.SendAsync($request).GetAwaiter().GetResult()
        try {
            $status = [int]$response.StatusCode
            $content = if ($null -ne $response.Content) {
                $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
            }
        } finally {
            $response.Dispose()
        }
    } finally {
        $request.Dispose()
    }
    if ($ExpectedStatus -notcontains $status) {
        throw "$Method $Path expected $ExpectedStatus, got ${status}: $content"
    }
    if ($content) {
        $result = $content | ConvertFrom-Json
        if ($ExpectedError -and $ExpectedError -notcontains $result.code) {
            throw "$Method $Path expected $ExpectedError, got $($result.code)"
        }
        $result
    } elseif ($ExpectedError) {
        throw "$Method $Path expected an error body with $ExpectedError"
    }
}

Add-Type -AssemblyName System.Net.Http
$http = [Net.Http.HttpClient]::new()
$http.Timeout = [TimeSpan]::FromSeconds(40)
try {
    if ($IdentityUnavailable) {
        Invoke-Api GET '/posts' | Out-Null
        $failure = Invoke-Api GET '/me' -Token ('a' * 43) -ExpectedStatus @(503, 504) -ExpectedError @('IDENTITY_UNAVAILABLE', 'IDENTITY_TIMEOUT')
        Write-Host "Success: public search works and protected requests report $($failure.code) when identity is stopped."
        return
    }

    $finder = Invoke-Api POST '/auth/register' @{ name = 'Finder'; email = "finder-$runId@example.org"; password = $password } -ExpectedStatus 201
    $owner = Invoke-Api POST '/auth/register' @{ name = 'Owner'; email = "owner-$runId@example.org"; password = $password } -ExpectedStatus 201
    $other = Invoke-Api POST '/auth/register' @{ name = 'Other'; email = "other-$runId@example.org"; password = $password } -ExpectedStatus 201
    $post = Invoke-Api POST '/posts' @{
        type = 'FOUND'; title = 'Headphones found'; description = 'Found near room 101 in the main building.'
        category = 'ELECTRONICS'; campus = 'Main'; location = 'Room 101'
        eventDate = [DateTime]::UtcNow.ToString('yyyy-MM-dd')
    } $finder.token -ExpectedStatus 201
    $claim = Invoke-Api POST "/posts/$($post.id)/claims" @{
        evidence = 'There is a cat sticker inside the case.'; contact = '@demo_owner'
    } $owner.token -ExpectedStatus 201
    $competing = Invoke-Api POST "/posts/$($post.id)/claims" @{
        evidence = 'There are some small marks on the case.'; contact = '@demo_other'
    } $other.token -ExpectedStatus 201
    Invoke-Api GET "/claims/$($claim.id)" -Token $other.token -ExpectedStatus 403 -ExpectedError 'FORBIDDEN' | Out-Null
    Invoke-Api POST "/posts/$($post.id)/return" -Token $finder.token -ExpectedStatus 409 -ExpectedError 'NO_ACCEPTED_CLAIM' | Out-Null
    $unchanged = Invoke-Api GET "/posts/$($post.id)"
    if ($unchanged.status -ne 'ACTIVE') { throw 'A rejected return changed the post.' }
    $accepted = Invoke-Api POST "/claims/$($claim.id)/accept" -Token $finder.token
    if ($accepted.status -ne 'ACCEPTED') { throw 'Claim was not accepted.' }
    $returned = Invoke-Api POST "/posts/$($post.id)/return" -Token $finder.token
    $completed = Invoke-Api GET "/claims/$($claim.id)" -Token $owner.token
    $closed = Invoke-Api GET "/claims/$($competing.id)" -Token $other.token
    if ($returned.status -ne 'RETURNED' -or $completed.status -ne 'COMPLETED' -or $closed.status -ne 'CLOSED') {
        throw 'Final state is incorrect.'
    }
    Invoke-Api POST "/posts/$($post.id)/return" -Token $finder.token -ExpectedStatus 409 -ExpectedError 'POST_INACTIVE' | Out-Null
    Invoke-Api POST '/auth/logout' -Token $finder.token -ExpectedStatus 204 | Out-Null
    Invoke-Api GET '/me' -Token $finder.token -ExpectedStatus 401 -ExpectedError 'UNAUTHENTICATED' | Out-Null
    Invoke-Api POST '/auth/logout' -Token $owner.token -ExpectedStatus 204 | Out-Null
    Invoke-Api POST '/auth/logout' -Token $other.token -ExpectedStatus 204 | Out-Null
    Write-Host "Success: post $($post.id) is RETURNED, accepted claim is COMPLETED, competing claim is CLOSED."
    Write-Host 'Privacy, missing acceptance, duplicate return and session revocation checks passed.'
} finally {
    $http.Dispose()
}
