package com.sheepskip.app.customrule

import com.sheepskip.app.engine.GkdRuleDocument
import com.sheepskip.app.engine.Rule

/**
 * 自定义规则配置文件（GKD 兼容订阅 JSON）的导出构造。
 * 导出应用/分组/规则结构，规则保持原生 GKD 选择器、动作与 `_sheepskip` 元数据；
 * 同一份文件可通过「导入」再次合并回本机自定义规则。
 */
internal object CustomRuleTransfer {
    const val EXPORT_SUBSCRIPTION_ID = 2_026_122_901L
    const val EXPORT_NAME = "羊跳跳自定义规则"

    fun buildExport(models: List<Rule>): String {
        require(models.isNotEmpty()) { "没有可导出的自定义规则" }
        val unique = models.distinctBy { it.pkg to it.id }
        return GkdRuleDocument.fromModels(unique, id = EXPORT_SUBSCRIPTION_ID, name = EXPORT_NAME).toString()
    }
}
