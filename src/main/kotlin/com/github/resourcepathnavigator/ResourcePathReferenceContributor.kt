package com.github.resourcepathnavigator

import com.github.resourcepathnavigator.reference.ResourcePathReferenceProvider
import com.intellij.patterns.PlatformPatterns
import com.intellij.psi.PsiLiteralExpression
import com.intellij.psi.PsiReferenceContributor
import com.intellij.psi.PsiReferenceRegistrar

class ResourcePathReferenceContributor : PsiReferenceContributor() {
    override fun registerReferenceProviders(registrar: PsiReferenceRegistrar) {
        registrar.registerReferenceProvider(
            PlatformPatterns.psiElement(PsiLiteralExpression::class.java),
            ResourcePathReferenceProvider(),
            PsiReferenceRegistrar.LOWER_PRIORITY
        )
    }
}
