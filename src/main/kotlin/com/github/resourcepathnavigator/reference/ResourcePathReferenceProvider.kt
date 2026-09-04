package com.github.resourcepathnavigator.reference

import com.github.resourcepathnavigator.util.ResourceFileResolver
import com.intellij.openapi.util.TextRange
import com.intellij.psi.*
import com.intellij.util.ProcessingContext

class ResourcePathReferenceProvider : PsiReferenceProvider() {

    override fun getReferencesByElement(element: PsiElement, context: ProcessingContext): Array<PsiReference> {
        val literal = element as? PsiLiteralExpression ?: return PsiReference.EMPTY_ARRAY
        if (literal.value !is String) return PsiReference.EMPTY_ARRAY
        if (literal.textLength < 2) return PsiReference.EMPTY_ARRAY

        return if (isInCsvSource(literal)) {
            buildCsvSourceReferences(literal)
        } else {
            buildConcatReference(literal)
        }
    }

    private fun isInCsvSource(literal: PsiLiteralExpression): Boolean {
        var element: PsiElement? = literal.parent
        while (element != null) {
            when (element) {
                is PsiAnnotation ->
                    return element.qualifiedName?.endsWith(".CsvSource") == true
                is PsiArrayInitializerMemberValue,
                is PsiNameValuePair,
                is PsiAnnotationParameterList -> element = element.parent
                else -> return false
            }
        }
        return false
    }

    private fun buildConcatReference(literal: PsiLiteralExpression): Array<PsiReference> {
        val rootExpr = findRootConcatExpression(literal)
        val helper = JavaPsiFacade.getInstance(literal.project).constantEvaluationHelper
        val fullPath = helper.computeConstantExpression(rootExpr) as? String
            ?: return PsiReference.EMPTY_ARRAY

        val file = ResourceFileResolver.resolveToFile(literal.project, fullPath)
            ?: return PsiReference.EMPTY_ARRAY

        val range = TextRange(1, literal.textLength - 1)
        return arrayOf(ResourcePathReference(literal, range) { listOf(file) })
    }

    private fun findRootConcatExpression(expr: PsiExpression): PsiExpression {
        var current: PsiExpression = expr
        while (true) {
            val parent = current.parent
            if (parent is PsiPolyadicExpression &&
                parent.operationTokenType == JavaTokenType.PLUS
            ) {
                current = parent
            } else break
        }
        return current
    }

    private fun buildCsvSourceReferences(literal: PsiLiteralExpression): Array<PsiReference> {
        val value = literal.value as? String ?: return PsiReference.EMPTY_ARRAY
        val refs = mutableListOf<PsiReference>()
        var posInValue = 0

        value.split(",").forEach { rawCol ->
            val trimmed = rawCol.trim()
            if (isPathLike(trimmed)) {
                val trimOffset = rawCol.indexOf(trimmed)
                val startInValue = posInValue + trimOffset
                // +1 to account for the opening quote of the string literal element
                val rangeInElement = TextRange(startInValue + 1, startInValue + trimmed.length + 1)
                refs.add(ResourcePathReference(literal, rangeInElement) {
                    ResourceFileResolver.resolveAll(literal.project, trimmed)
                })
            }
            posInValue += rawCol.length + 1 // +1 for the comma separator
        }

        return refs.toTypedArray()
    }

    private fun isPathLike(s: String): Boolean {
        val lastSegment = s.substringAfterLast('/')
        return RESOURCE_EXTENSIONS.any { s.endsWith(it) } ||
            !lastSegment.contains('.') && (s.contains('/') || s.none(Char::isWhitespace))
    }

    companion object {
        private val RESOURCE_EXTENSIONS = setOf(
            ".json", ".sql", ".xml", ".yaml", ".yml", ".properties"
        )
    }
}
