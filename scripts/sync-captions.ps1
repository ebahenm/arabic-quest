# Sync playlist subtitles with the Arabic Quest admin portal using PowerShell 7.
# Install yt-dlp on PATH, then run pwsh -File .\scripts\sync-captions.ps1
# Enter the site origin, admin credentials, YouTube playlist URL and listed course ID.
# Choose ar (default) or en. Only matched files that pass preview are saved.
# Enter 1-25 to queue missing translations afterward, or leave blank to skip.
#Requires -Version 7.0
$ErrorActionPreference = 'Stop'
$null = Get-Command yt-dlp -CommandType Application
[uri]$site = Read-Host 'Site origin including https:// (HTTP allowed on localhost)'
if (!$site.IsAbsoluteUri -or $site.UserInfo -or $site.PathAndQuery -ne '/' -or $site.Fragment -or
    ($site.Scheme -ne 'https' -and !($site.IsLoopback -and $site.Scheme -eq 'http'))) {
    throw 'Use the site origin only, without credentials or a path.'
}
$base = $site.GetLeftPart([System.UriPartial]::Authority)
$session = [Microsoft.PowerShell.Commands.WebRequestSession]::new()
$request = @{
    WebSession = $session
    Headers = @{ 'X-Requested-With' = 'XMLHttpRequest' }
    MaximumRedirection = 0
    ErrorAction = 'Stop'
}

function Connect-CaptionAdmin {
    $user = Read-Host 'Admin username' -AsSecureString
    $password = Read-Host 'Admin password' -AsSecureString
    try {
        $body = @{
            username = [Net.NetworkCredential]::new('', $user).Password
            password = [Net.NetworkCredential]::new('', $password).Password
        } | ConvertTo-Json -Compress
        $login = Invoke-RestMethod @request -Method Post -Uri "$base/api/auth/login" -Body $body -ContentType 'application/json; charset=utf-8'
        if ($login.role -ne 'ADMIN' -or !$session.Cookies.GetCookies($site)['turath_session']) {
            throw 'An admin account with an active session cookie is required.'
        }
    } finally {
        $user.Dispose()
        $password.Dispose()
        $body = $null
        $login = $null
    }
}

function Send-SubtitleBatch([System.IO.FileInfo[]]$Files, [bool]$Save) {
    $form = @{
        playlistId = [string]$courseId
        confirmSave = $Save.ToString().ToLowerInvariant()
        files = $Files
    }
    Invoke-RestMethod @request -Uri "$base/api/admin/$endpoint/upload-multipart" -Method Post -Form $form
}

function Sync-SubtitleBatch([System.IO.FileInfo[]]$Files) {
    $preview = Send-SubtitleBatch -Files $Files -Save $false
    $accepted = @()
    foreach ($row in $preview.files) {
        if ($row.matchStatus -eq 'MATCHED') { $totals.matched++ }
        if ($row.matchStatus -eq 'MATCHED' -and ($language -eq 'en' -or $row.qualityStatus -eq 'PASS')) {
            $accepted += $row.fileName
        } else {
            $reason = @($row.reason) + @($row.qualityReasons)
            Write-Warning "$($row.fileName) $($row.matchStatus) $($reason -join ' ')"
        }
    }
    $ready = @($Files | Where-Object { $accepted -ccontains $_.Name })
    $totals.passed += $ready.Count
    if ($ready.Count -gt 0) {
        $confirmed = Send-SubtitleBatch -Files $ready -Save $true
        $totals.saved += $confirmed.savedCount
        if ($confirmed.savedCount -ne $ready.Count) { Write-Warning 'Some files were rejected at confirmation.' }
    }
}

Connect-CaptionAdmin
$courses = Invoke-RestMethod @request -Uri "$base/api/admin/courses"
$courses | Format-Table id, title, activeEpisodeCount -AutoSize | Out-Host
[long]$courseId = Read-Host 'Course ID'
if ($courseId -le 0 -or $courseId -notin $courses.id) { throw 'Select a listed course ID.' }
[uri]$playlist = Read-Host 'YouTube playlist URL'
if (!$playlist.IsAbsoluteUri -or $playlist.Scheme -ne 'https' -or $playlist.Host -notmatch '(^|\.)youtube\.com$' -or
    $playlist.Query -notmatch '[?&]list=[\w-]+') { throw 'Use an HTTPS YouTube playlist URL with a list parameter.' }
$language = (Read-Host 'Subtitle language [ar] or en').Trim().ToLowerInvariant()
if (!$language) { $language = 'ar' }
if ($language -notin 'ar','en') { throw 'Choose ar or en.' }
$endpoint = if ($language -eq 'ar') { 'transcripts' } else { 'captions' }
[int]$translate = Read-Host 'Translate next N episodes after upload (1-25, blank to skip)'
if ($translate -lt 0 -or $translate -gt 25) { throw 'Choose 1-25 or leave blank.' }

$folder = Join-Path $PSScriptRoot ('caption-sync-' + [guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $folder
try {
    $template = Join-Path $folder '%(id)s.%(ext)s'
    & yt-dlp --ignore-config --yes-playlist --skip-download --write-subs --write-auto-subs --sub-lang $language --sub-format vtt -o $template -- $playlist.AbsoluteUri
    if ($LASTEXITCODE -ne 0) { Write-Warning 'yt-dlp reported errors. Only downloaded VTT files will be processed.' }
    $downloads = @(Get-ChildItem -LiteralPath $folder -File -Filter '*.vtt')
    if (!$downloads.Count) { throw 'No VTT files downloaded. Check playlist access and language.' }
    $totals = @{ matched = 0; passed = 0; saved = 0 }
    $batch = @()
    $bytes = 0
    foreach ($file in $downloads) {
        if ($file.Length -gt 2MB) { Write-Warning "Skipping oversized file $($file.Name)"; continue }
        if ($batch.Count -ge 100 -or $bytes + $file.Length -gt 8MB) {
            Sync-SubtitleBatch -Files $batch
            $bytes = 0
            $batch = @()
        }
        $batch += $file
        $bytes += $file.Length
    }
    if ($batch.Count) { Sync-SubtitleBatch -Files $batch }
    Write-Host "Matched $($totals.matched) | Passed $($totals.passed) | Saved $($totals.saved) | Skipped $($downloads.Count - $totals.saved)"
    if ($translate -gt 0) {
        $json = @{ limit = $translate } | ConvertTo-Json
        $url = "$base/api/admin/captions/courses/$courseId/translate-next"
        $result = Invoke-RestMethod @request -Method Post -Uri $url -ContentType 'application/json' -Body $json
        Write-Host $result.message
    }
} finally {
    $resolved = (Resolve-Path -LiteralPath $folder).Path
    if ((Split-Path -Parent $resolved) -eq $PSScriptRoot -and (Split-Path -Leaf $resolved) -match '^caption-sync-[a-f0-9]{32}$') {
        Remove-Item -LiteralPath $resolved -Recurse -Force
    }
}
