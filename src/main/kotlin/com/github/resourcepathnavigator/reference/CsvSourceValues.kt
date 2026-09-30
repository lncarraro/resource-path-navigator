package com.github.resourcepathnavigator.reference

import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiAnnotation
import com.intellij.psi.PsiArrayInitializerMemberValue
import com.intellij.psi.PsiLanguageInjectionHost
import com.intellij.psi.PsiLiteralExpression

internal object CsvSourceValues {
    data class Cell(val value: String, val range: TextRange)

    fun rows(annotation: PsiAnnotation): List<List<Cell>> =
        listOf("value", "textBlock").flatMap { name ->
            val value = annotation.findDeclaredAttributeValue(name)
            val literals = when (value) {
                is PsiLiteralExpression -> listOf(value)
                is PsiArrayInitializerMemberValue -> value.initializers.filterIsInstance<PsiLiteralExpression>()
                else -> emptyList()
            }
            literals.flatMap { rows(it, annotation) }
        }

    fun rows(literal: PsiLiteralExpression, annotation: PsiAnnotation): List<List<Cell>> {
        val host = literal as? PsiLanguageInjectionHost ?: return emptyList()
        val escaper = host.createLiteralTextEscaper()
        val contentRange = escaper.relevantTextRange
        val decoded = StringBuilder()
        if (!escaper.decode(contentRange, decoded)) return emptyList()
        val delimiter = (annotation.findAttributeValue("delimiter") as? PsiLiteralExpression)?.value as? Char ?: ','
        val rows = mutableListOf<List<Cell>>()
        var rowOffset = 0

        decoded.toString().split('\n').forEach { row ->
            val cells = mutableListOf<Cell>()
            var columnStart = 0
            var inQuotes = false
            for (offset in 0..row.length) {
                if (offset < row.length && row[offset] == '\'') inQuotes = !inQuotes
                if (offset < row.length && (row[offset] != delimiter || inQuotes)) continue
                val rawCol = row.substring(columnStart, offset)
                val trimmed = rawCol.trim()
                val quoted = trimmed.length >= 2 && trimmed.first() == '\'' && trimmed.last() == '\''
                val content = if (quoted) trimmed.substring(1, trimmed.length - 1) else trimmed
                val startInValue = rowOffset + columnStart + rawCol.indexOf(trimmed) + if (quoted) 1 else 0
                val range = TextRange(
                    escaper.getOffsetInHost(startInValue, contentRange),
                    escaper.getOffsetInHost(startInValue + content.length, contentRange)
                )
                cells.add(Cell(content.replace("''", "'"), range))
                columnStart = offset + 1
            }
            if (row.isNotBlank()) rows.add(cells)
            rowOffset += row.length + 1
        }
        return rows
    }
}
