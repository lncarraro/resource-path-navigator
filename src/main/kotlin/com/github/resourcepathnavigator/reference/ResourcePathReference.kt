package com.github.resourcepathnavigator.reference

import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementResolveResult
import com.intellij.psi.ResolveResult
import com.intellij.psi.PsiPolyVariantReferenceBase

class ResourcePathReference(
    element: PsiElement,
    rangeInElement: TextRange,
    private val resolver: () -> List<PsiElement>
) : PsiPolyVariantReferenceBase<PsiElement>(element, rangeInElement, true) {
    override fun multiResolve(incompleteCode: Boolean): Array<ResolveResult> =
        resolver().map { PsiElementResolveResult(it) }.toTypedArray()
    override fun getVariants(): Array<Any> = emptyArray()
}
