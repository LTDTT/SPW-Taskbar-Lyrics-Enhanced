param(
    [Parameter(Mandatory = $true)][string] $SpmodPath,
    [string] $ExpectedVersion,
    [string] $ExpectedPermissions = "library-read"
)

# 校验打包产物：版本号与权限。
# 权限是"最小权限"承诺的一部分（README 里写的是只有曲库读取），
# 一旦有人新增权限却没同步文档，这里直接失败。
$ErrorActionPreference = "Stop"

if (-not (Test-Path -LiteralPath $SpmodPath)) {
    throw "找不到产物：$SpmodPath"
}

Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $SpmodPath).Path)
try {
    $entry = $zip.Entries | Where-Object { $_.FullName -like '*MANIFEST.MF' } | Select-Object -First 1
    if (-not $entry) { throw "包里没有 MANIFEST.MF" }
    $reader = New-Object System.IO.StreamReader($entry.Open())
    try { $manifest = $reader.ReadToEnd() } finally { $reader.Close() }
} finally {
    $zip.Dispose()
}

$fields = @{}
foreach ($line in ($manifest -split "`r?`n")) {
    $i = $line.IndexOf(':')
    if ($i -gt 0) {
        $fields[$line.Substring(0, $i).Trim()] = $line.Substring($i + 1).Trim()
    }
}

$version = $fields['Plugin-Version']
$permissions = $fields['Plugin-Permissions']
Write-Host "Plugin-Version      = $version"
Write-Host "Plugin-Permissions  = $permissions"

if ($ExpectedVersion -and $version -ne $ExpectedVersion) {
    throw "版本不一致：包内是 $version，期望 $ExpectedVersion"
}
if ($ExpectedPermissions -and $permissions -ne $ExpectedPermissions) {
    throw "权限超出预期：$permissions（期望 $ExpectedPermissions）。新增权限必须同步 README 与 THIRD-PARTY 说明。"
}

Write-Host "manifest OK"
