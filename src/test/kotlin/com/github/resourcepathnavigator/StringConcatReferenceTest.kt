package com.github.resourcepathnavigator

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile
import com.intellij.testFramework.LightProjectDescriptor
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

class StringConcatReferenceTest : BasePlatformTestCase() {

    private lateinit var resourceRoot: VirtualFile

    override fun getProjectDescriptor(): LightProjectDescriptor = LightJavaCodeInsightFixtureTestCase.JAVA_17

    override fun setUp() {
        super.setUp()
        resourceRoot = myFixture.tempDirFixture.findOrCreateDir("resources")
        PsiTestUtil.addSourceRoot(myFixture.module, resourceRoot)
    }

    override fun tearDown() {
        try {
            PsiTestUtil.removeSourceRoot(myFixture.module, resourceRoot)
        } finally {
            super.tearDown()
        }
    }

    fun `test resolves standalone path string to resource file`() {
        myFixture.addFileToProject("resources/fixtures/setup.sql", "-- setup")

        myFixture.configureByText("TestClass.java", """
            class TestClass {
                void run() {
                    String p = "/fixtures/setup.s<caret>ql";
                }
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference at caret", ref)
        assertEquals("setup.sql", (ref!!.resolve() as PsiFile).name)
    }

    fun `test resolves concat with static field to resource file`() {
        myFixture.addFileToProject("resources/scenarios/reteste/success/01-sucesso/actual.json", "{}")

        myFixture.configureByText("TestClass.java", """
            class TestClass {
                static final String BASE = "scenarios/reteste";
                void run() {
                    String p = BASE + "/success/01-sucesso/actual.js<caret>on";
                }
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference at caret", ref)
        assertEquals("actual.json", (ref!!.resolve() as PsiFile).name)
    }

    fun `test resolves three-part concat to resource file`() {
        myFixture.addFileToProject("resources/scenarios/reteste/failure/02-parcial/actual.json", "{}")

        myFixture.configureByText("TestClass.java", """
            class TestClass {
                static final String BASE = "scenarios/reteste";
                void run() {
                    String p = BASE + "/failure" + "/02-parcial/actual.js<caret>on";
                }
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference at caret", ref)
        assertEquals("actual.json", (ref!!.resolve() as PsiFile).name)
    }

    fun `test returns no reference when file does not exist`() {
        myFixture.configureByText("TestClass.java", """
            class TestClass {
                static final String BASE = "scenarios/reteste";
                void run() {
                    String p = BASE + "/nonexistent/actual.js<caret>on";
                }
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertTrue(
            "Should not resolve to a file that does not exist",
            ref == null || ref.resolve() == null
        )
    }

    fun `test does not interfere with non-path strings`() {
        myFixture.configureByText("TestClass.java", """
            class TestClass {
                void run() {
                    String msg = "hello wor<caret>ld";
                }
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertTrue("Plain string should not resolve", ref == null || ref.resolve() == null)
    }
}
