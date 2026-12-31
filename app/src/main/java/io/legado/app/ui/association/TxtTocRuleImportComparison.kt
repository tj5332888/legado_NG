package io.legado.app.ui.association

import io.legado.app.data.entities.TxtTocRule

/**
 * TxtTocRule 重写的 equals 只比较 id（用于列表选中状态）；导入比较内容时必须比对完整持久化字段，
 * 否则同 id 但内容更新过的目录规则会被误判为「已存在相同规则」而不标记更新、默认不勾选。
 */
internal fun TxtTocRule.hasSameImportContent(other: TxtTocRule?): Boolean =
    other != null &&
        id == other.id &&
        name == other.name &&
        rule == other.rule &&
        replacement == other.replacement &&
        example == other.example &&
        serialNumber == other.serialNumber &&
        enable == other.enable
