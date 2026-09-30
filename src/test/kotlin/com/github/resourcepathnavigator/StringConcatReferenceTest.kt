package com.github.resourcepathnavigator

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiPolyVariantReference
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
        myFixture.addFileToProject(
            "org/junit/jupiter/params/provider/CsvSource.java",
            """
            package org.junit.jupiter.params.provider;
            public @interface CsvSource {
                String[] value() default {};
                char delimiter() default ',';
                String textBlock() default "";
            }
            """.trimIndent()
        )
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

    fun `test navigates scenario concatenation to the files of all CSV rows`() {
        myFixture.addFileToProject("resources/scenarios/create/01-semanal/actual.json", "{}")
        myFixture.addFileToProject("resources/scenarios/create/02-esporadica/actual.json", "{}")
        myFixture.addFileToProject("resources/scenarios/create/02-esporadica/expected.json", "{}")
        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource(delimiter = '|', textBlock = ${"\"\"\""}
                        semanal    | 01-semanal    | ''
                        esporádica | 02-esporadica | 02.sql
                        ${"\"\"\""})
                void test(final String testCase, final String scenario, final String sqlFixture) {
                    String scenarioPath = "scenarios/create/" + scenario;
                    body(scenarioPath + "/actual.js<caret>on");
                }
                void body(String path) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected navigation through the local scenario path", ref)
        val paths = (ref as PsiPolyVariantReference).multiResolve(false).map {
            (it.element as PsiFile).virtualFile.path.removePrefix(resourceRoot.path + "/")
        }.toSet()
        assertEquals(setOf("scenarios/create/01-semanal/actual.json", "scenarios/create/02-esporadica/actual.json"), paths)
    }

    fun `test navigates SQL path assembled from a local variable without CsvSource`() {
        myFixture.addFileToProject("resources/fixtures/find-by-id/01-semanal.sql", "-- setup")
        myFixture.configureByText("TestClass.java", """
            class TestClass {
                void test() {
                    String fixturePath = "fixtures/find-by-id/";
                    executeSqlScript(fixturePath + "01-sema<caret>nal.sql");
                }
                void executeSqlScript(String path) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected navigation through the local fixture path", ref)
        assertEquals("01-semanal.sql", (ref!!.resolve() as PsiFile).name)
    }

    fun `test does not navigate using the initializer of a reassigned path variable`() {
        myFixture.addFileToProject("resources/fixtures/01-semanal.sql", "-- setup")
        myFixture.configureByText("TestClass.java", """
            class TestClass {
                void test(String base) {
                    String fixturePath = "fixtures/";
                    fixturePath = base;
                    executeSqlScript(fixturePath + "01-sema<caret>nal.sql");
                }
                void executeSqlScript(String path) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertTrue("A reassigned path must not navigate to its original initializer", ref == null || ref.resolve() == null)
    }

    fun `test keeps comma CSV columns correlated when assembling paths`() {
        myFixture.addFileToProject("resources/scenarios/01-semanal/actual.json", "{}")
        myFixture.addFileToProject("resources/scenarios/01-semanal/expected.json", "{}")
        myFixture.addFileToProject("resources/scenarios/02-esporadica/actual.json", "{}")
        myFixture.addFileToProject("resources/scenarios/02-esporadica/expected.json", "{}")
        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource({
                    "'semanal, local', 01-semanal, actual.json",
                    "'esporádica, local', 02-esporadica, expected.json"
                })
                void test(String testCase, String scenario, String fileName) {
                    String scenarioPath = "scenarios/" + scenario;
                    use(scenarioPath + "<caret>/" + fileName);
                }
                void use(String path) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected navigation through comma-separated CSV parameters", ref)
        val paths = (ref as PsiPolyVariantReference).multiResolve(false).map {
            (it.element as PsiFile).virtualFile.path.removePrefix(resourceRoot.path + "/")
        }.toSet()
        assertEquals(setOf("scenarios/01-semanal/actual.json", "scenarios/02-esporadica/expected.json"), paths)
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
