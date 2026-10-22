param([string]$BaseUrl = 'http://localhost:8080')
$ErrorActionPreference = 'Stop'
$api = $BaseUrl.TrimEnd('/') + '/api/v1'
$runId = [Guid]::NewGuid().ToString('N')
$password = [Guid]::NewGuid().ToString('N') + '!Aa1'

function Invoke-Api {
    param([string]$Method, [string]$Path, $Body = $null, [string]$Token = '')
    $params = @{ Method = $Method; Uri = "$api$Path" }
    if ($Token) { $params.Headers = @{ Authorization = "Bearer $Token" } }
    if ($null -ne $Body) {
        $params.ContentType = 'application/json; charset=utf-8'
        $params.Body = [System.Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Depth 5))
    }
    Invoke-RestMethod @params
}

$finder = Invoke-Api POST '/auth/register' @{ name = 'Finder'; email = "finder-$runId@example.org"; password = $password }
$owner = Invoke-Api POST '/auth/register' @{ name = 'Owner'; email = "owner-$runId@example.org"; password = $password }
$post = Invoke-Api POST '/posts' @{
    type = 'FOUND'; title = 'Headphones found'; description = 'Found near room 101 in the main building.'
    category = 'ELECTRONICS'; campus = 'Main'; location = 'Room 101'
    eventDate = [DateTime]::UtcNow.ToString('yyyy-MM-dd')
} $finder.token
$claim = Invoke-Api POST "/posts/$($post.id)/claims" @{
    evidence = 'There is a cat sticker inside the case.'; contact = '@demo_owner'
} $owner.token
$accepted = Invoke-Api POST "/claims/$($claim.id)/accept" $null $finder.token
if ($accepted.status -ne 'ACCEPTED') { throw 'Claim was not accepted' }
$returned = Invoke-Api POST "/posts/$($post.id)/return" $null $finder.token
$completed = Invoke-Api GET "/claims/$($claim.id)" $null $owner.token
if ($returned.status -ne 'RETURNED' -or $completed.status -ne 'COMPLETED') { throw 'Final state is incorrect' }
Invoke-Api POST '/auth/logout' $null $finder.token | Out-Null
Invoke-Api POST '/auth/logout' $null $owner.token | Out-Null
Write-Host "Success: post $($post.id) is RETURNED; claim $($claim.id) is COMPLETED."
