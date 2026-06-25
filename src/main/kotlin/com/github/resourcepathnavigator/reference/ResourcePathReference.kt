package com.github.resourcepathnavigator.reference

import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReferenceBase

class ResourcePathReference(
    element: PsiElement,
    rangeInElement: TextRange,
    private val resolver: () -> PsiElement?
) : PsiReferenceBase<PsiElement>(element, rangeInElement, true) {
    override fun resolve(): PsiElement? = resolver()
    override fun getVariants(): Array<Any> = emptyArray()
}
