# 在仓库工作区应用统一补丁（默认只 --check，加 -Apply 才实际写入）。
# 用法：pwsh -File docs/reapply/apply-custom-modifications.ps1 [-RepoPath ...] [-PatchPath ...] [-Apply]
param(
    [string]$RepoPath = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path,
    [string]$PatchPath = (Join-Path $PSScriptRoot 'custom-modifications.patch'),
    [switch]$Apply
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath $RepoPath).Path
$patch = [IO.Path]::GetFullPath($PatchPath)
if (-not (Test-Path -LiteralPath $patch)) { throw "补丁不存在：$patch" }
Push-Location $repo
try {
    & git apply --check $patch
    if ($LASTEXITCODE -ne 0) { throw "git apply --check 失败：请确认当前在基线 6cc0f13 或补丁适用的提交上" }
    if ($Apply) {
        & git apply $patch 2>$null
        if ($LASTEXITCODE -ne 0) { throw "git apply 失败" }
        "patch applied: $patch"
        & git status --short
    } else {
        "patch check passed (dry-run): $patch ；加 -Apply 实际应用"
    }
} finally {
    Pop-Location
}
