package com.sheepskip.app.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sheepskip.app.customrule.CompareOp
import com.sheepskip.app.customrule.CustomRuleSpecs
import com.sheepskip.app.customrule.ElementRule
import com.sheepskip.app.customrule.MatchMode
import com.sheepskip.app.ui.theme.LsSpace
import com.sheepskip.app.ui.theme.ls

@Composable
internal fun creatorFieldColors(): TextFieldColors {
    val c = ls
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = c.accent,
        unfocusedBorderColor = c.accent.copy(alpha = 0.35f),
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        cursorColor = c.accent,
    )
}

/** 单条元素规则区块：名称可编辑、匹配方式下拉、按模式显示参数。 */
@Composable
internal fun ElementRuleCard(
    rule: ElementRule,
    index: Int,
    enabled: Boolean,
    onRename: (String) -> Unit,
    onModeChange: (MatchMode) -> Unit,
    onCompareChange: (CompareOp) -> Unit,
    onValueChange: (String) -> Unit,
    onKeywordChange: (String) -> Unit,
    selectorText: String,
    customSelector: Boolean,
    onSelectorChange: (String) -> Unit,
    onResetSelector: () -> Unit,
    onReselectRange: () -> Unit,
    onPickNewSnapshot: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = ls
    var editingName by remember(rule.id) { mutableStateOf(false) }
    var modeMenu by remember(rule.id) { mutableStateOf(false) }
    var compareMenu by remember(rule.id) { mutableStateOf(false) }
    val cardBg = c.choicePillBg.copy(alpha = 0.55f).compositeOver(c.card)
    Column(
        // 不用 Modifier.clip：圆角背景用 shape 直接绘制，避免为每张元素卡创建独立裁剪层。
        // 预先与卡面底色合成为不透明色，滚动时不再做半透明混合。
        Modifier.fillMaxWidth().background(cardBg, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (editingName) {
                OutlinedTextField(
                    value = rule.name,
                    onValueChange = { onRename(it.take(CustomRuleSpecs.MAX_ELEMENT_NAME)) },
                    label = { Text("元素规则名称") },
                    singleLine = true,
                    enabled = enabled,
                    colors = creatorFieldColors(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
            } else {
                Text(rule.name.ifBlank { "元素规则${index + 1}" }, color = c.textHeading, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            }
            IconButton(onClick = { if (enabled) editingName = !editingName }, enabled = enabled) {
                Icon(if (editingName) Icons.Filled.Check else Icons.Filled.Edit, if (editingName) "完成编辑" else "编辑名称",
                    tint = c.accentText, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { if (enabled) onPickNewSnapshot() }, enabled = enabled) {
                Icon(Icons.Outlined.Add, "用新快照更新规则", tint = c.accentText, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = { if (enabled) onDelete() }, enabled = enabled) {
                Icon(Icons.Outlined.Delete, "删除元素规则", tint = c.textTertiary, modifier = Modifier.size(20.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("元素：${rule.element.label()}", color = c.textSecondary, fontSize = 12.sp, maxLines = 1,
                modifier = Modifier.weight(1f))
        }
        Box {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = enabled) { modeMenu = true }.padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("匹配方式", color = c.textSecondary, fontSize = 12.sp)
                Spacer(Modifier.padding(start = 8.dp))
                Text(rule.mode.label, color = c.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.ArrowDropDown, "切换匹配方式", tint = c.textSecondary)
            }
            DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }) {
                MatchMode.entries.forEach { mode ->
                    DropdownMenuItem(text = { Text(mode.label) }, onClick = {
                        modeMenu = false
                        if (enabled && mode != rule.mode) onModeChange(mode)
                    })
                }
            }
        }
        when (rule.mode) {
            MatchMode.EXISTS -> Text("元素存在时满足", color = c.textSecondary, fontSize = 12.sp)
            MatchMode.NOT_EXISTS -> Text("元素不存在时满足", color = c.textSecondary, fontSize = 12.sp)
            MatchMode.RANGE -> {
                Text("规则：元素存在，且位于以下范围", color = c.textSecondary, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("范围：${rule.region?.text() ?: "未选择"}", color = c.textPrimary, fontSize = 13.sp,
                        modifier = Modifier.weight(1f))
                    BuilderPillButton("重新选择", { if (enabled) onReselectRange() })
                }
            }
            MatchMode.HEIGHT, MatchMode.WIDTH -> {
                val isHeight = rule.mode == MatchMode.HEIGHT
                Text(
                    if (isHeight) "保留固定宽度 ${rule.element.width}px，高度按下方动态参数判断"
                    else "高度不再作为自动条件，仅按下方宽度参数判断",
                    color = c.textSecondary, fontSize = 11.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("规则", color = c.textSecondary, fontSize = 12.sp)
                    Box {
                        Row(
                            Modifier.clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = enabled) { compareMenu = true }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text((rule.compare ?: CompareOp.GT).label, color = c.textPrimary, fontSize = 13.sp)
                            Icon(Icons.Filled.ArrowDropDown, "切换比较方式", tint = c.textSecondary, modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = compareMenu, onDismissRequest = { compareMenu = false }) {
                            CompareOp.entries.forEach { op ->
                                DropdownMenuItem(text = { Text(op.label) }, onClick = {
                                    compareMenu = false
                                    if (enabled && op != rule.compare) onCompareChange(op)
                                })
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = rule.value?.toString().orEmpty(),
                    onValueChange = { text -> onValueChange(text.filter(Char::isDigit).take(6)) },
                    label = { Text(if (isHeight) "高度（像素）" else "宽度（像素）") },
                    placeholder = { Text(if (isHeight) "默认 ${rule.element.height}" else "默认 ${rule.element.width}") },
                    singleLine = true,
                    enabled = enabled,
                    isError = rule.value == null || rule.value < 0 || rule.value > CustomRuleSpecs.MAX_PIXEL_VALUE,
                    colors = creatorFieldColors(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            MatchMode.FUZZY_TEXT -> {
                Text("元素文本包含该关键字时满足（自动生成 text*= 条件）", color = c.textSecondary, fontSize = 12.sp)
                OutlinedTextField(
                    value = rule.keyword.orEmpty(),
                    onValueChange = { text ->
                        if (enabled) onKeywordChange(text.take(CustomRuleSpecs.MAX_KEYWORD))
                    },
                    label = { Text("模糊匹配关键字") },
                    placeholder = { Text("例如：跳过") },
                    singleLine = true,
                    enabled = enabled,
                    isError = rule.keyword.isNullOrBlank(),
                    colors = creatorFieldColors(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        // 匹配条件文本框：显示当前生效的 GKD 选择器，可直接编辑（手动编辑覆盖自动生成结果）。
        OutlinedTextField(
            value = selectorText,
            onValueChange = { if (enabled) onSelectorChange(it) },
            label = { Text("匹配条件（GKD 选择器，可编辑）") },
            enabled = enabled,
            colors = creatorFieldColors(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 5,
        )
        if (customSelector) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("已手动编辑匹配条件；切换匹配方式/参数会恢复自动生成", color = c.textSecondary,
                    fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
                Text("恢复自动", color = c.accentText, fontSize = 12.sp,
                    modifier = Modifier.clickable(enabled = enabled) { if (enabled) onResetSelector() }.padding(4.dp))
            }
        }
    }
}
