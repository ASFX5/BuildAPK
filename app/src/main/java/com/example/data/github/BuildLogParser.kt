package com.example.data.github

import com.example.data.model.BuildLogEntry
import com.example.data.model.LogSeverity
import com.example.data.model.ParsedBuildError
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.ZipInputStream

/**
 * Parses REAL GitHub Actions raw log ZIP archives into structured entries and actionable error diagnoses.
 * Never fabricates mock logs or fake errors.
 */
object BuildLogParser {
    private val fileLineRegex = Regex("""([A-Za-z0-9_./\-]+\.(?:kt|java|xml|gradle|kts|dart|yaml)):(\d+)""")
    private val ansiRegex = Regex("""\u001B\[[;\d]*m""")

    fun parseLogZip(input: InputStream): Pair<List<BuildLogEntry>, ParsedBuildError?> {
        val entries = mutableListOf<BuildLogEntry>()
        var lineCounter = 0

        ZipInputStream(input).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory && entry.name.endsWith(".txt")) {
                    val stepName = entry.name.substringAfterLast('/')
                        .removeSuffix(".txt")
                        .replace(Regex("^\\d+_"), "")
                    val reader = BufferedReader(InputStreamReader(zis, Charsets.UTF_8))
                    var line: String?
                    while (true) {
                        line = reader.readLine() ?: break
                        if (lineCounter >= 2500) break
                        val clean = line.replace(ansiRegex, "").trimEnd()
                        if (clean.isBlank()) continue
                        lineCounter++
                        entries.add(
                            BuildLogEntry(
                                lineNumber = lineCounter,
                                stepName = stepName,
                                message = clean,
                                severity = classifySeverity(clean)
                            )
                        )
                    }
                }
                zis.closeEntry()
                if (lineCounter >= 2500) break
            }
        }

        val errorDiagnosis = diagnoseError(entries)
        return entries to errorDiagnosis
    }

    private fun classifySeverity(line: String): LogSeverity {
        val lower = line.lowercase()
        return when {
            lower.contains("error:") || lower.contains("e: ") ||
                lower.contains("exception") || lower.contains("failed") ||
                lower.contains("failure:") || lower.contains("##[error]") -> LogSeverity.ERROR
            lower.contains("warning") || lower.contains("w: ") ||
                lower.contains("deprecated") || lower.contains("##[warning]") -> LogSeverity.WARNING
            lower.contains("build successful") || lower.contains("built build/") ||
                lower.contains("artifact") && lower.contains("uploaded") -> LogSeverity.SUCCESS
            else -> LogSeverity.INFO
        }
    }

    private fun diagnoseError(entries: List<BuildLogEntry>): ParsedBuildError? {
        val errorLines = entries.filter { it.severity == LogSeverity.ERROR }
        if (errorLines.isEmpty()) return null

        val joined = errorLines.joinToString("\n") { it.message }
        val lower = joined.lowercase()

        val firstFileMatch = errorLines.firstNotNullOfOrNull { entry ->
            fileLineRegex.find(entry.message)?.let {
                it.groupValues[1] to it.groupValues[2].toIntOrNull()
            }
        }

        val stackTrace = entries
            .filter { line ->
                val m = line.message
                m.startsWith("Caused by:") || m.startsWith("at ") ||
                    m.startsWith("Execution failed") || m.startsWith("> ") ||
                    m.startsWith("e: ") || m.contains("##[error]")
            }
            .take(30)
            .map { it.message }

        val primarySummary = errorLines.firstOrNull {
            it.message.contains("Execution failed", ignoreCase = true) ||
                it.message.contains("e: ") ||
                it.message.contains("ERROR:", ignoreCase = true) ||
                it.message.contains("Caused by:", ignoreCase = true)
        }?.message ?: errorLines.first().message

        return when {
            lower.contains("keystore") || lower.contains("signing") || lower.contains("password was incorrect") -> {
                ParsedBuildError(
                    category = "SIGNING",
                    summary = primarySummary.take(400),
                    filePath = firstFileMatch?.first,
                    lineNumber = firstFileMatch?.second,
                    stackTrace = stackTrace,
                    suggestionsAr = listOf(
                        "تحقق من صحة ملف Keystore وكلمتي المرور وKey Alias في شاشة إدارة التوقيع.",
                        "تأكد من رفع الأسرار الأربعة إلى المستودع نفسه الذي يتم منه البناء.",
                        "يمكنك تجربة بناء Debug أولاً للتأكد من سلامة الكود قبل توقيع Release."
                    ),
                    suggestionsEn = listOf(
                        "Verify Keystore file integrity, passwords, and Key Alias in Release Signing.",
                        "Ensure signing secrets were uploaded to the same repository being built.",
                        "Try a Debug build first to confirm compilation succeeds before signing."
                    )
                )
            }
            lower.contains("unresolved reference") || lower.contains("compilation error") || lower.contains("type mismatch") -> {
                ParsedBuildError(
                    category = "KOTLIN_COMPILE",
                    summary = primarySummary.take(400),
                    filePath = firstFileMatch?.first,
                    lineNumber = firstFileMatch?.second,
                    stackTrace = stackTrace,
                    suggestionsAr = listOf(
                        "راجع الملف ورقم السطر الموضحين أعلاه لإصلاح الخطأ البرمجي أو الاستيراد الناقص.",
                        "تحقق من توافق إصدار Kotlin وإضافات Compose أو KSP مع المشروع."
                    ),
                    suggestionsEn = listOf(
                        "Inspect the detected file and line number for missing imports or type mismatches.",
                        "Check Kotlin, Compose compiler, and KSP plugin version alignment."
                    )
                )
            }
            lower.contains("could not resolve") || lower.contains("could not find") || lower.contains("failed to resolve") -> {
                ParsedBuildError(
                    category = "DEPENDENCY",
                    summary = primarySummary.take(400),
                    filePath = firstFileMatch?.first,
                    lineNumber = firstFileMatch?.second,
                    stackTrace = stackTrace,
                    suggestionsAr = listOf(
                        "تأكد من وجود مستودعات google() وmavenCentral() داخل settings.gradle(.kts).",
                        "تحقق من صحة رقم إصدار المكتبة غير المتوفرة في ملف libs.versions.toml أو build.gradle."
                    ),
                    suggestionsEn = listOf(
                        "Ensure google() and mavenCentral() repositories are declared in settings.gradle(.kts).",
                        "Verify the missing artifact coordinate and version exist on Maven Central or Google Maven."
                    )
                )
            }
            lower.contains("sdk location not found") || lower.contains("java version") || lower.contains("requires java") || lower.contains("unsupported class file major version") -> {
                ParsedBuildError(
                    category = "SDK_JAVA",
                    summary = primarySummary.take(400),
                    filePath = firstFileMatch?.first,
                    lineNumber = firstFileMatch?.second,
                    stackTrace = stackTrace,
                    suggestionsAr = listOf(
                        "تأكد من توافق إصدار Android Gradle Plugin (AGP) مع إصدار Gradle وJDK (17 أو 21).",
                        "لا تضمّن ملف local.properties داخل المستودع؛ يوفّر GitHub Actions مسار SDK تلقائياً."
                    ),
                    suggestionsEn = listOf(
                        "Check AGP, Gradle wrapper, and JDK (17 vs 21) compatibility.",
                        "Remove local.properties from the repository; Actions supplies ANDROID_HOME automatically."
                    )
                )
            }
            lower.contains("manifest merger failed") || lower.contains("androidmanifest.xml") -> {
                ParsedBuildError(
                    category = "MANIFEST",
                    summary = primarySummary.take(400),
                    filePath = firstFileMatch?.first,
                    lineNumber = firstFileMatch?.second,
                    stackTrace = stackTrace,
                    suggestionsAr = listOf(
                        "افحص تعارض السمات داخل AndroidManifest.xml وأضف tools:replace عند الحاجة.",
                        "تأكد من تعريف android:exported لكل Activity أو Service يحتوي intent-filter."
                    ),
                    suggestionsEn = listOf(
                        "Inspect conflicting attributes in AndroidManifest.xml and add tools:replace if needed.",
                        "Ensure android:exported is declared on components with intent-filters."
                    )
                )
            }
            lower.contains("pub get failed") || lower.contains("flutter") || lower.contains("version solving failed") -> {
                ParsedBuildError(
                    category = "FLUTTER",
                    summary = primarySummary.take(400),
                    filePath = firstFileMatch?.first,
                    lineNumber = firstFileMatch?.second,
                    stackTrace = stackTrace,
                    suggestionsAr = listOf(
                        "تحقق من توافق إصدارات الحزم داخل pubspec.yaml مع قناة Flutter المستقرة.",
                        "راجع مجلد android/app/build.gradle للتأكد من minSdkVersion وcompileSdkVersion."
                    ),
                    suggestionsEn = listOf(
                        "Verify package constraints in pubspec.yaml match the stable Flutter SDK.",
                        "Check minSdkVersion and compileSdkVersion in android/app/build.gradle."
                    )
                )
            }
            else -> {
                ParsedBuildError(
                    category = "GRADLE",
                    summary = primarySummary.take(400),
                    filePath = firstFileMatch?.first,
                    lineNumber = firstFileMatch?.second,
                    stackTrace = stackTrace,
                    suggestionsAr = listOf(
                        "راجع تفاصيل Stack Trace وسجل الخطوات لتحديد المهمة التي فشلت.",
                        "تأكد من رفع ملف gradle/wrapper/gradle-wrapper.jar وgradlew مع المشروع."
                    ),
                    suggestionsEn = listOf(
                        "Review the Stack Trace and failed step above to pinpoint the Gradle task error.",
                        "Ensure gradlew and gradle/wrapper/gradle-wrapper.jar are present in the repository."
                    )
                )
            }
        }
    }
}
