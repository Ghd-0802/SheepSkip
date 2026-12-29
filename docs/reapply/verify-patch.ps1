# 在基线提交的临时 worktree 上验证统一补丁：git apply --check / git apply，并逐文件比对 SHA256。
# 用法：pwsh -File docs/reapply/verify-patch.ps1 [-Baseline 6cc0f13] [-PatchPath ...]
param(
    [string]$RepoPath = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path,
    [string]$Baseline = '6cc0f13',
    [string]$PatchPath = (Join-Path $PSScriptRoot 'custom-modifications.patch')
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath $RepoPath).Path
$patch = [IO.Path]::GetFullPath($PatchPath)
if (-not (Test-Path -LiteralPath $patch)) { throw "补丁不存在：$patch" }
$verify = Join-Path ([IO.Path]::GetTempPath()) ('sheepskip-verify-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
$mismatch = 0; $compared = 0
Push-Location $repo
try {
    & git worktree add --detach $verify $Baseline 2>&1 | Select-Object -Last 1
    if ($LASTEXITCODE -ne 0) { throw "创建临时 worktree 失败" }
    Push-Location $verify
    try {
        & git apply --check $patch
        if ($LASTEXITCODE -ne 0) { throw "git apply --check 失败" }
        & git apply $patch 2>$null
        if ($LASTEXITCODE -ne 0) { throw "git apply 失败" }
        $files = @()
        $files += & git diff --name-only
        $files += & git ls-files --others --exclude-standard
        foreach ($f in ($files | Sort-Object -Unique)) {
            if ($f -eq 'docs/reapply/custom-modifications.patch') { continue }
            $a = Join-Path $verify $f
            $b = Join-Path $repo $f
            if (-not (Test-Path -LiteralPath $a) -or -not (Test-Path -LiteralPath $b)) {
                "MISMATCH(missing) $f"; $mismatch++; continue
            }
            $ha = (Get-FileHash -LiteralPath $a -Algorithm SHA256).Hash
            $hb = (Get-FileHash -LiteralPath $b -Algorithm SHA256).Hash
            if ($ha -ne $hb) { "MISMATCH $f"; $mismatch++ }
            $compared++
        }
        "patch verified: compared=$compared mismatches=$mismatch patch_bytes=$((Get-Item -LiteralPath $patch).Length)"
        if ($mismatch -ne 0) { throw "补丁验证存在 $mismatch 个差异" }
    } finally {
        Pop-Location
    }
} finally {
    if (Test-Path -LiteralPath $verify) {
        Push-Location $repo
        & git worktree remove --force $verify 2>$null
        if (Test-Path -LiteralPath $verify) { Remove-Item -Recurse -Force -LiteralPath $verify -ErrorAction SilentlyContinue }
        Pop-Location
    }
    Pop-Location
}
