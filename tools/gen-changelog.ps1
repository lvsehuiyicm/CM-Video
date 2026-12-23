# 在仓库根目录运行：powershell -File tools\gen-changelog.ps1
# 重新生成 app-mobile 的更新日志数据（git log -> ChangelogData.kt）
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root

# git 输出是 UTF-8，按 UTF-8 解码，否则中文提交信息会变乱码、换行也会被吃掉
$prevEncoding = [Console]::OutputEncoding
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)
try {
    $lines = git log --date=format:'%Y-%m-%d' --pretty=format:'%h|%ad|%s' | Where-Object { $_.Trim() }
} finally {
    [Console]::OutputEncoding = $prevEncoding
}

$sb = New-Object System.Text.StringBuilder
[void]$sb.AppendLine('package com.github.tvbox.osc.mobile.ui.settings')
[void]$sb.AppendLine('')
[void]$sb.AppendLine('// git 提交记录，由 tools/gen-changelog.ps1 生成，作为更新日志数据')
[void]$sb.AppendLine('object ChangelogData {')
[void]$sb.AppendLine('    data class Entry(val hash: String, val date: String, val message: String)')
[void]$sb.AppendLine('')
[void]$sb.AppendLine('    val entries: List<Entry> = listOf(')
foreach ($l in $lines) {
    $p = $l -split '\|', 3
    $msg = $p[2] -replace '\\', '\\\\' -replace '"', '\"'
    [void]$sb.AppendLine('        Entry("' + $p[0] + '", "' + $p[1] + '", "' + $msg + '"),')
}
[void]$sb.AppendLine('    )')
[void]$sb.AppendLine('}')

$out = Join-Path $root 'app-mobile/src/main/java/com/github/tvbox/osc/mobile/ui/settings/ChangelogData.kt'
[System.IO.File]::WriteAllText($out, $sb.ToString(), (New-Object System.Text.UTF8Encoding($false)))
"已生成 $out（$($lines.Count) 条提交）"
