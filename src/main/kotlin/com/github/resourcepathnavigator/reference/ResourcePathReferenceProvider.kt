package com.github.resourcepathnavigator.reference

import com.github.resourcepathnavigator.util.ResourceFileResolver
import com.intellij.openapi.util.TextRange
import com.intellij.psi.*
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.util.PsiUtil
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
        val fullPath = evaluatePath(rootExpr, emptyMap(), emptySet())
        val paths = if (fullPath != null) {
            listOf(fullPath)
        } else {
            val method = PsiTreeUtil.getParentOfType(literal, PsiMethod::class.java)
                ?: return PsiReference.EMPTY_ARRAY
            val annotation = method.modifierList.annotations.firstOrNull {
                it.qualifiedName?.endsWith(".CsvSource") == true
            } ?: return PsiReference.EMPTY_ARRAY
            CsvSourceValues.rows(annotation).mapNotNull { row ->
                val parameters = method.parameterList.parameters.zip(row.map { it.value }).toMap()
                evaluatePath(rootExpr, parameters, emptySet())
            }.distinct()
        }
        val files = paths.mapNotNull { ResourceFileResolver.resolveToFile(literal.project, it) }.distinct()
        if (files.isEmpty()) return PsiReference.EMPTY_ARRAY

        val range = TextRange(1, literal.textLength - 1)
        return arrayOf(ResourcePathReference(literal, range) { files })
    }

    private fun evaluatePath(
        expression: PsiExpression,
        parameters: Map<PsiParameter, String>,
        visited: Set<PsiVariable>
    ): String? {
        val helper = JavaPsiFacade.getInstance(expression.project).constantEvaluationHelper
        val constant = helper.computeConstantExpression(expression) as? String
        if (constant != null) return constant
        return when (expression) {
            is PsiReferenceExpression -> {
                val variable = expression.resolve() as? PsiVariable ?: return null
                if (variable in visited) return null
                if (variable !is PsiLocalVariable && variable !is PsiParameter) return null
                val scope = PsiUtil.getVariableCodeBlock(variable, null) ?: return null
                if (PsiTreeUtil.findChildrenOfType(scope, PsiReferenceExpression::class.java).any {
                    it.resolve() == variable && PsiUtil.isAccessedForWriting(it)
                }) return null
                if (variable is PsiParameter) parameters[variable]
                else variable.initializer?.let { evaluatePath(it, parameters, visited + variable) }
            }
            is PsiPolyadicExpression -> {
                if (expression.operationTokenType != JavaTokenType.PLUS) return null
                expression.operands.map { evaluatePath(it, parameters, visited) ?: return null }.joinToString("")
            }
            else -> null
        }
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
        val annotation = PsiTreeUtil.getParentOfType(literal, PsiAnnotation::class.java)!!
        val method = PsiTreeUtil.getParentOfType(annotation, PsiMethod::class.java)
        val parameters = method?.parameterList?.parameters.orEmpty()
        val expressions = method?.body?.let {
            PsiTreeUtil.findChildrenOfType(it, PsiPolyadicExpression::class.java)
                .filter { expression -> expression.operationTokenType == JavaTokenType.PLUS }
        }.orEmpty()
        return CsvSourceValues.rows(literal, annotation).flatMap { row ->
            val bindings = parameters.zip(row.map { it.value }).toMap()
            row.mapIndexedNotNull { index, cell ->
                if (cell.value.isEmpty() || !isPathLike(cell.value)) return@mapIndexedNotNull null
                val parameter = parameters.getOrNull(index)
                val paths = if (parameter == null) emptyList() else expressions.mapNotNull { expression ->
                    // A coluna só aponta para caminhos que dependem de seu próprio parâmetro.
                    if (evaluatePath(expression, bindings - parameter, emptySet()) == null)
                        evaluatePath(expression, bindings, emptySet())
                    else null
                }.distinct()
                ResourcePathReference(literal, cell.range) {
                    if (paths.isEmpty()) ResourceFileResolver.resolveAll(literal.project, cell.value)
                    else paths.flatMap { ResourceFileResolver.resolveAll(literal.project, it) }.distinct()
                }
            }
        }.toTypedArray()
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
