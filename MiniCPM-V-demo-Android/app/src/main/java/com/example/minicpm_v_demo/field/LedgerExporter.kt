package com.example.minicpm_v_demo.field

import java.util.Locale

/**
 * Pure Kotlin exporter converting field patrol records into UTF-8 BOM CSV (Excel-ready)
 * and readable Markdown reports for offline archiving or competition demo presentation.
 */
object LedgerExporter {

    private const val UTF8_BOM = "\uFEFF"

    private val CSV_HEADERS = listOf(
        "记录ID",
        "采集时间",
        "知识包",
        "任务模式",
        "裁决状态",
        "目标名称",
        "学名/编码",
        "类别",
        "置信度",
        "点位名称",
        "纬度",
        "经度",
        "海拔(m)",
        "SOP级别",
        "处置建议",
        "判别依据",
        "OCR文本",
        "人工核验补充",
        "主照片路径",
        "复拍照片路径",
        "离线运行",
    )

    fun toCsv(records: List<PatrolLedgerRecord>): String = buildString {
        append(UTF8_BOM)
        append(CSV_HEADERS.joinToString(",") { escapeCsv(it) })
        append('\n')
        for (r in records) {
            val cols = listOf(
                r.id.toString(),
                r.createdAtIso,
                r.packTitle.ifBlank { r.packId },
                r.mode.name,
                verdictLabel(r.verdict),
                r.targetName,
                r.scientificName,
                r.category,
                String.format(Locale.US, "%.2f", r.confidence),
                r.locationLabel,
                r.latitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty(),
                r.longitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty(),
                r.altitude?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                r.sopLevel.name,
                r.sopAction,
                r.reasoning,
                r.ocrText,
                r.humanConfirmation,
                r.primaryPhotoPath,
                r.recheckPhotoPath,
                if (r.offlineMode) "纯离线" else "在线",
            )
            append(cols.joinToString(",") { escapeCsv(it) })
            append('\n')
        }
    }

    fun toMarkdown(records: List<PatrolLedgerRecord>, packTitle: String = "野外离线巡检"): String = buildString {
        val total = records.size
        val confirmed = records.count { it.verdict == DecisionVerdict.CONFIRMED }
        val anomalies = records.count { it.verdict == DecisionVerdict.ANOMALY_ALERT }
        val pendingExpert = records.count { it.verdict == DecisionVerdict.UNKNOWN_FOR_EXPERT }
        val recheck = records.count { it.verdict == DecisionVerdict.NEED_RECHECK }

        append("# $packTitle · 外业巡检台账报告\n\n")
        append("- 总记录数：**$total** 条\n")
        append("- 已确认常规：**$confirmed** 条 · 异常预警：**$anomalies** 条 · 待专家复核：**$pendingExpert** 条 · 待补拍：**$recheck** 条\n\n")

        if (records.isEmpty()) {
            append("_暂无巡检记录。_\n")
            return@buildString
        }

        append("| # | 时间 | 点位 | 目标 | 状态 | 处置建议 |\n")
        append("|---|---|---|---|---|---|\n")
        for (r in records) {
            val coord = if (r.latitude != null && r.longitude != null) {
                "${r.locationLabel.ifBlank { "未命名点" }} (${String.format(Locale.US, "%.5f", r.latitude)}, ${String.format(Locale.US, "%.5f", r.longitude)})"
            } else {
                r.locationLabel.ifBlank { "未填写点位" }
            }
            val safeName = r.targetName.ifBlank { "待专家复核目标" }.replace("|", "/")
            val safeSop = r.sopAction.replace("|", "/").replace("\n", " ")
            append("| ${r.id} | ${r.createdAtIso} | ${coord.replace("|", "/")} | $safeName | ${verdictLabel(r.verdict)} | $safeSop |\n")
        }
        append("\n## 详细取证记录\n\n")
        for (r in records) {
            append("### #${r.id} ${r.targetName.ifBlank { "未命中目标" }}（${verdictLabel(r.verdict)}）\n")
            append("- 时间：${r.createdAtIso} · 模式：${r.mode.name} · 离线：${if (r.offlineMode) "是" else "否"}\n")
            if (r.locationLabel.isNotBlank() || r.latitude != null) {
                append("- 点位：${r.locationLabel} (${r.latitude ?: "-"}, ${r.longitude ?: "-"})\n")
            }
            if (r.reasoning.isNotBlank()) append("- 判断依据：${r.reasoning}\n")
            if (r.ocrText.isNotBlank()) append("- OCR 提取：${r.ocrText.replace("\n", " / ")}\n")
            if (r.humanConfirmation.isNotBlank()) append("- 人工核验：${r.humanConfirmation}\n")
            append("- 处置建议：${r.sopAction}\n")
            append("- 照片存证：`${r.primaryPhotoPath}`${if (r.recheckPhotoPath.isNotBlank()) " / 复拍 `${r.recheckPhotoPath}`" else ""}\n\n")
        }
    }

    fun verdictLabel(verdict: DecisionVerdict): String = when (verdict) {
        DecisionVerdict.CONFIRMED -> "已确认"
        DecisionVerdict.NEED_RECHECK -> "待补拍复查"
        DecisionVerdict.ANOMALY_ALERT -> "异常预警"
        DecisionVerdict.UNKNOWN_FOR_EXPERT -> "待专家复核"
    }

    internal fun escapeCsv(value: String): String {
        val clean = value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        val needsQuotes = clean.contains(',') || clean.contains('"') || clean.contains('\n')
        return if (needsQuotes) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }
}
