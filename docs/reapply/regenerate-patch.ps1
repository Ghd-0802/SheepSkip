# 重新生成相对基线的统一补丁（自动排除补丁文件自身，避免 apply 时冲突）。
# 用法：pwsh -File docs/reapply/regenerate-patch.ps1 [-Baseline 6cc0f13] [-OutFile ...] [-Verify]
param(
    [string]$RepoPath = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path,
    [string]$Baseline = '6cc0f13',
    [string]$OutFile = (Join-Path $PSScriptRoot 'custom-modifications.patch'),
    [switch]$Verify
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath $RepoPath).Path
$out = [IO.Path]::GetFullPath($OutFile)
$relOut = [IO.Path]::GetRelativePath($repo, $out).Replace('\', '/')
Push-Location $repo
try {
    & git rev-parse --verify "$Baseline^{commit}" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "基线提交不存在：$Baseline" }
    # 未跟踪的新文件需要 intent-to-add 才会出现在 git diff 中；生成后恢复索引。
    $untracked = @(& git ls-files --others --exclude-standard | Where-Object { $_ -and $_ -ne $relOut })
    if ($untracked.Count -gt 0) {
        & git add -N -- @untracked
        if ($LASTEXITCODE -ne 0) { throw "git add -N 失败" }
    }
    & git diff $Baseline --binary "--output=$out" -- . ":(exclude)$relOut"
    if ($LASTEXITCODE -ne 0) { throw "git diff 生成补丁失败" }
    if ($untracked.Count -gt 0) { & git reset -q -- @untracked }
    $bytes = (Get-Item -LiteralPath $out).Length
    $lineCount = ([IO.File]::ReadAllLines($out, [Text.Encoding]::UTF8)).Count
    "patch generated: $out bytes=$bytes lines=$lineCount baseline=$Baseline excluded=$relOut"
} finally {
    Pop-Location
}
if ($Verify) {
    & (Join-Path $PSScriptRoot 'verify-patch.ps1') -RepoPath $repo -Baseline $Baseline -PatchPath $out
}
