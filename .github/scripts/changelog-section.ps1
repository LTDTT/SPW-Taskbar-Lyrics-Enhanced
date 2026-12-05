param(
    [Parameter(Mandatory = $true)][string] $Version,
    [string] $Path = "docs/CHANGELOG.md"
)

# 从 CHANGELOG 里截取某个版本的段落，作为 GitHub Release 正文。
# 找不到就报错——发版时正文为空比失败更糟。
$ErrorActionPreference = "Stop"

if (-not (Test-Path -LiteralPath $Path)) {
    throw "找不到 $Path"
}

$lines = Get-Content -LiteralPath $Path -Encoding UTF8
$pattern = '^##\s+v?' + [regex]::Escape($Version) + '\b'

$start = -1
for ($i = 0; $i -lt $lines.Length; $i++) {
    if ($lines[$i] -match $pattern) { $start = $i; break }
}
if ($start -lt 0) {
    throw "CHANGELOG 里找不到 $Version 的段落（期望形如 '## v$Version（日期）'）"
}

$out = New-Object System.Collections.Generic.List[string]
for ($i = $start; $i -lt $lines.Length; $i++) {
    if ($i -gt $start -and $lines[$i] -match '^##\s') { break }
    $out.Add($lines[$i])
}

($out -join "`n").Trim()
