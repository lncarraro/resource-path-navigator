package com.github.resourcepathnavigator.util

import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager

object ResourceFileResolver {

    fun resolveToFile(project: Project, path: String): PsiFile? {
        val cleanPath = path.trimStart('/')
        return sourceRoots(project)
            .mapNotNull { root -> root.findFileByRelativePath(cleanPath) }
            .firstOrNull()
            ?.toPsiFile(project)
    }

    fun resolveByPathSuffix(project: Project, suffix: String): PsiFile? {
        val cleanSuffix = suffix.trimStart('/')
        return sourceRoots(project)
            .mapNotNull { root -> findBySuffix(root, cleanSuffix) }
            .firstOrNull()
            ?.toPsiFile(project)
    }

    private fun sourceRoots(project: Project): List<VirtualFile> =
        ProjectRootManager.getInstance(project).contentSourceRoots.toList()

    private fun findBySuffix(root: VirtualFile, suffix: String): VirtualFile? {
        val queue = ArrayDeque<VirtualFile>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val dir = queue.removeFirst()
            for (child in dir.children) {
                if (child.isDirectory) {
                    queue.add(child)
                } else {
                    val rel = VfsUtilCore.getRelativePath(child, root) ?: continue
                    if (rel == suffix || rel.endsWith("/$suffix")) return child
                }
            }
        }
        return null
    }

    private fun VirtualFile.toPsiFile(project: Project): PsiFile? =
        PsiManager.getInstance(project).findFile(this)
}
