package com.example

import com.example.data.github.BuildLogParser
import com.example.data.github.GitHubClientProvider
import com.example.data.model.ProjectStack
import com.example.data.security.SafeZipInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkForgeLogicTest {

    @Test(expected = IllegalArgumentException::class)
    fun zipSlip_traversalPath_isRejected() {
        SafeZipInspector.normalizeAndValidatePath("../../etc/passwd")
    }

    @Test(expected = IllegalArgumentException::class)
    fun zipSlip_absolutePath_isRejected() {
        SafeZipInspector.normalizeAndValidatePath("/data/local/tmp/evil.sh")
    }

    @Test
    fun stackDetection_identifiesFlutterAndMultiModule() {
        val flutter = SafeZipInspector.analyzePaths(
            "my_flutter_app",
            50_000L,
            listOf("app-main/pubspec.yaml", "app-main/lib/main.dart", "app-main/android/app/src/main/AndroidManifest.xml")
        )
        assertEquals(ProjectStack.FLUTTER, flutter.detectedStack)
        assertEquals("app-main", flutter.rootSubdir)
        assertTrue(flutter.hasPubspec)

        val multi = SafeZipInspector.analyzePaths(
            "mega_android",
            120_000L,
            listOf("settings.gradle.kts", "build.gradle.kts", "app/build.gradle.kts", "core/build.gradle.kts", "app/src/main/Main.kt")
        )
        assertEquals(ProjectStack.MULTI_MODULE, multi.detectedStack)
    }

    @Test
    fun repoUrlParser_validatesHttpsAndRejectsHttp() {
        assertEquals("octocat" to "hello-world", GitHubClientProvider.parseRepoUrl("https://github.com/octocat/hello-world.git"))
        assertEquals("octocat" to "demo", GitHubClientProvider.parseRepoUrl("octocat/demo"))
        assertNull(GitHubClientProvider.parseRepoUrl("http://github.com/octocat/demo"))
        assertNull(GitHubClientProvider.parseRepoUrl("not a url"))
    }

    @Test
    fun buildLogParser_diagnosesKotlinCompileErrorWithFileAndLine() {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            zos.putNextEntry(ZipEntry("1_Build Android APK.txt"))
            val log = """
                > Task :app:compileDebugKotlin
                e: app/src/main/java/com/demo/Main.kt:42:15 Unresolved reference: MissingView
                FAILURE: Build failed with an exception.
                Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException
            """.trimIndent()
            zos.write(log.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        val (entries, error) = BuildLogParser.parseLogZip(ByteArrayInputStream(bos.toByteArray()))
        assertTrue(entries.isNotEmpty())
        assertNotNull(error)
        assertEquals("KOTLIN_COMPILE", error!!.category)
        assertEquals("app/src/main/java/com/demo/Main.kt", error.filePath)
        assertEquals(42, error.lineNumber)
    }
}
