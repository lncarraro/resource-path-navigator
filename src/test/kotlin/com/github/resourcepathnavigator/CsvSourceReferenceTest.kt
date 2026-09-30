package com.github.resourcepathnavigator

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiPolyVariantReference
import com.intellij.testFramework.LightProjectDescriptor
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

class CsvSourceReferenceTest : BasePlatformTestCase() {

    private lateinit var resourceRoot: VirtualFile

    override fun getProjectDescriptor(): LightProjectDescriptor = LightJavaCodeInsightFixtureTestCase.JAVA_17

    override fun setUp() {
        super.setUp()
        resourceRoot = myFixture.tempDirFixture.findOrCreateDir("resources")
        PsiTestUtil.addSourceRoot(myFixture.module, resourceRoot)

        // Stub so @CsvSource resolves in the test project
        myFixture.addFileToProject(
            "org/junit/jupiter/params/provider/CsvSource.java",
            """
            package org.junit.jupiter.params.provider;
            import java.lang.annotation.*;
            @Target(ElementType.METHOD)
            @Retention(RetentionPolicy.RUNTIME)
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

    fun `test resolves path column in CsvSource row to resource file`() {
        myFixture.addFileToProject(
            "resources/scenarios/reteste/failure/01-corpo-obrigatorio/actual.json", "{}"
        )

        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource({ "retestes ausente, failure/01-corpo-obrigatorio/actual.js<caret>on" })
                void test(String desc, String path) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference at caret", ref)
        assertEquals("actual.json", (ref!!.resolve() as PsiFile).name)
    }

    fun `test resolves SQL column with pipe delimiter`() {
        myFixture.addFileToProject("resources/fixtures/create/02-semanal.sql", "-- setup")
        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource(value = { "parametrização semanal | 02-semanal | 02-sema<caret>nal.sql" }, delimiter = '|')
                void test(String testCase, String scenario, String sqlFixture) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference for a pipe-separated SQL column", ref)
        assertEquals("02-semanal.sql", (ref!!.resolve() as PsiFile).name)
    }

    fun `test navigates second row scenario in indented pipe text block`() {
        myFixture.addFileToProject("resources/scenarios/create/02-semanal/actual.json", "{}")
        myFixture.addFileToProject("resources/scenarios/create/02-semanal/expected.json", "{}")
        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource(delimiter = '|', textBlock = ${"\"\"\""}
                        primeiro cenário | 01-semanal | ''
                        segundo cenário  | 02-sema<caret>nal | 02-semanal.sql
                        ${"\"\"\""})
                void test(String testCase, String scenario, String sqlFixture) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference on the second text block row", ref)
        assertEquals("02-semanal", ref!!.rangeInElement.substring(ref.element.text))
        val files = (ref as PsiPolyVariantReference).multiResolve(false).map { (it.element as PsiFile).name }.toSet()
        assertEquals(setOf("actual.json", "expected.json"), files)
    }

    fun `test navigates quoted SQL column in comma text block`() {
        myFixture.addFileToProject("resources/fixtures/create/02-semanal.sql", "-- setup")
        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource(textBlock = ${"\"\"\""}
                        'primeiro, cenário', '01-semanal.sql'
                        'segundo, cenário', '02-sema<caret>nal.sql'
                        ${"\"\"\""})
                void test(String testCase, String sqlFixture) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference on a quoted comma-separated column", ref)
        assertEquals("02-semanal.sql", ref!!.rangeInElement.substring(ref.element.text))
        assertEquals("02-semanal.sql", (ref.resolve() as PsiFile).name)
    }

    fun `test uses method paths to disambiguate a scenario column`() {
        myFixture.addFileToProject("resources/scenarios/other/01-campos-obrigatorios/actual.json", "{}")
        myFixture.addFileToProject("resources/scenarios/parametrizacoes/create/failure/01-campos-obrigatorios/actual.json", "{}")
        myFixture.addFileToProject("resources/scenarios/parametrizacoes/create/failure/01-campos-obrigatorios/expected.json", "{}")
        myFixture.addFileToProject("resources/fixtures/create/01-setup.sql", "-- setup")
        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource(delimiter = '|', textBlock = ${"\"\"\""}
                        campos obrigatórios | 01-campos-obrig<caret>atorios | 01-setup.sql
                        ${"\"\"\""})
                void test(String testCase, String scenario, String sqlFixture) {
                    String scenarioPath = "scenarios/parametrizacoes/create/failure/" + scenario;
                    String fixturePath = "fixtures/create/";
                    use(scenarioPath + "/actual.json");
                    use(scenarioPath + "/expected.json");
                    use(fixturePath + sqlFixture);
                }
                void use(String path) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference on the scenario column", ref)
        val paths = (ref as PsiPolyVariantReference).multiResolve(false).map {
            (it.element as PsiFile).virtualFile.path.removePrefix(resourceRoot.path + "/")
        }.toSet()
        assertEquals(setOf(
            "scenarios/parametrizacoes/create/failure/01-campos-obrigatorios/actual.json",
            "scenarios/parametrizacoes/create/failure/01-campos-obrigatorios/expected.json"
        ), paths)
    }

    fun `test navigates SQL column through its local fixture path and skips empty fixtures`() {
        myFixture.addFileToProject("resources/other/02-semanal.sql", "-- unrelated")
        myFixture.addFileToProject("resources/fixtures/parametrizacoes/create/02-semanal.sql", "-- setup")
        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource(delimiter = '|', textBlock = ${"\"\"\""}
                        sem fixture | 01-semanal | ''
                        com fixture | 02-semanal | 02-sema<caret>nal.sql
                        ${"\"\"\""})
                void test(String testCase, String scenario, String sqlFixture) {
                    String fixturePath = "fixtures/parametrizacoes/create/";
                    if (!sqlFixture.isBlank()) executeSqlScript(fixturePath + sqlFixture);
                }
                void executeSqlScript(String path) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected SQL navigation using the method's fixture path", ref)
        assertEquals("fixtures/parametrizacoes/create/02-semanal.sql",
            (ref!!.resolve() as PsiFile).virtualFile.path.removePrefix(resourceRoot.path + "/"))
        assertTrue("An empty fixture must not have a resource reference", ref.element.references.none {
            it.rangeInElement.substring(it.element.text) == "''"
        })
    }

    fun `test resolves multiple rows each with a path column`() {
        myFixture.addFileToProject("resources/scenarios/reteste/failure/04-lista-vazia/actual.json", "{}")

        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource({
                    "lista vazia, failure/04-lista-vazia/actual.js<caret>on"
                })
                void test(String desc, String path) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference at caret", ref)
        assertEquals("actual.json", (ref!!.resolve() as PsiFile).name)
    }

    fun `test non-path column does not produce a resolving reference`() {
        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource({ "retestes ausa<caret>nte, failure/01/actual.json" })
                void test(String desc, String path) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertTrue(
            "Descriptive text column should not resolve",
            ref == null || ref.resolve() == null
        )
    }

    fun `test resolves directory path with single file to that file directly`() {
        myFixture.addFileToProject(
            "resources/scenarios/exame/failure/02-parcial-exame-inexistente/actual.json", "{}"
        )

        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource({
                    "há sucesso e falha funcional, failure/02-parcial-exame-inexis<caret>tente"
                })
                void test(String desc, String fixture) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference at caret for directory path", ref)
        val resolved = ref!!.resolve()
        assertNotNull("Single-file directory should resolve directly to the file", resolved)
        assertEquals("actual.json", (resolved as PsiFile).name)
    }

    fun `test resolves directory path with multiple files to all files`() {
        myFixture.addFileToProject(
            "resources/scenarios/exame/failure/02-parcial-exame-inexistente/actual.json", "{}"
        )
        myFixture.addFileToProject(
            "resources/scenarios/exame/failure/02-parcial-exame-inexistente/expected.json", "{}"
        )

        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource({
                    "há sucesso e falha funcional, failure/02-parcial-exame-inexis<caret>tente"
                })
                void test(String desc, String fixture) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference at caret", ref)

        val polyRef = ref as PsiPolyVariantReference
        val results = polyRef.multiResolve(false)
        assertEquals("Should offer both files in the directory", 2, results.size)

        val names = results.map { (it.element as PsiFile).name }.toSet()
        assertEquals(setOf("actual.json", "expected.json"), names)
    }

    fun `test resolves bare scenario directory name to its files`() {
        myFixture.addFileToProject(
            "resources/scenarios/agendamento/create/failure/01-campos-obrigatorios/actual.json", "{}"
        )
        myFixture.addFileToProject(
            "resources/scenarios/agendamento/create/failure/01-campos-obrigatorios/expected.json", "{}"
        )

        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource({
                    "campos obrigatórios ausentes, 01-campos-obrig<caret>atorios"
                })
                void test(String testCase, String scenario) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference at caret for bare scenario directory name", ref)

        val polyRef = ref as PsiPolyVariantReference
        val results = polyRef.multiResolve(false)
        assertEquals("Should offer both files in the scenario directory", 2, results.size)

        val names = results.map { (it.element as PsiFile).name }.toSet()
        assertEquals(setOf("actual.json", "expected.json"), names)
    }

    fun `test resolves multiple directory paths across CsvSource rows`() {
        myFixture.addFileToProject("resources/scenarios/exame/failure/02-parcial-exame-inexistente/actual.json", "{}")
        myFixture.addFileToProject("resources/scenarios/exame/failure/03-falha-total/actual.json", "{}")

        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource({
                    "há sucesso e falha funcional, failure/02-parcial-exame-inexistente",
                    "todos falham por regra funcional, failure/03-falha-to<caret>tal"
                })
                void test(String desc, String fixture) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertNotNull("Expected a reference at caret for second row directory path", ref)
        assertEquals("actual.json", (ref!!.resolve() as PsiFile).name)
    }

    fun `test CsvSource path with no matching file does not resolve`() {
        myFixture.configureByText("TestClass.java", """
            import org.junit.jupiter.params.provider.CsvSource;
            class TestClass {
                @CsvSource({ "desc, failure/nonexistent/actual.js<caret>on" })
                void test(String desc, String path) {}
            }
        """.trimIndent())

        val ref = myFixture.getReferenceAtCaretPosition()
        assertTrue(
            "Path to nonexistent file should not resolve",
            ref == null || ref.resolve() == null
        )
    }
}
