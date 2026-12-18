package com.example.data.security

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.ProjectStack
import com.example.data.model.ZipInspectionResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Safe ZIP archive inspector and APK artifact extractor.
 * Protects against ZIP Slip (path traversal), oversized archives, and entry bombs.
 */
object SafeZipInspector {
    private const val MAX_ENTRIES = 4000
    private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 180L * 1024L * 1024L // 180 MB
    private const val MAX_SINGLE_FILE_BYTES = 60L * 1024L * 1024L
    private const val MAX_UPLOAD_FILES = 250
    private const val MAX_UPLOAD_SINGLE_FILE_BYTES = 6L * 1024L * 1024L

    private val excludedPathTokens = listOf(
        ".git/", "build/", ".gradle/", ".idea/", ".dart_tool/",
        "node_modules/", "__MACOSX/", ".DS_Store", "local.properties"
    )

    private val dangerousExtensions = setOf("exe", "bat", "cmd", "sh", "ps1", "dll", "so", "dex")

    fun normalizeAndValidatePath(rawEntryName: String): String {
        val normalized = rawEntryName.replace('\\', '/').trimStart('/')
        require(!normalized.contains('\u0000')) { "Archive contains invalid null byte in path" }
        require(!rawEntryName.startsWith("/") && !rawEntryName.contains(":")) {
            "Archive rejected: absolute path entry detected ($rawEntryName)"
        }
        val segments = normalized.split('/')
        require(segments.none { it == ".." }) {
            "Archive rejected: path traversal (ZIP Slip) detected ($rawEntryName)"
        }
        return normalized
    }

    fun inspectProjectZip(context: Context, uri: Uri): ZipInspectionResult {
        val displayName = resolveDisplayName(context, uri)
            .removeSuffix(".zip")
            .removeSuffix(".ZIP")
            .ifBlank { "android-project" }

        val paths = mutableListOf<String>()
        var totalSize = 0L
        var entryCount = 0

        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open selected ZIP archive")

        stream.use { input ->
            ZipInputStream(input).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryCount++
                    require(entryCount <= MAX_ENTRIES) { "Archive has too many entries (limit $MAX_ENTRIES)" }
                    val safePath = normalizeAndValidatePath(entry.name)

                    if (!entry.isDirectory) {
                        val size = drainAndCount(zis, MAX_SINGLE_FILE_BYTES)
                        totalSize += size
                        require(totalSize <= MAX_TOTAL_UNCOMPRESSED_BYTES) {
                            "Archive exceeds maximum safe uncompressed size (180 MB)"
                        }
                        paths.add(safePath)
                    }
                    zis.closeEntry()
                }
            }
        }

        require(paths.isNotEmpty()) { "Selected ZIP archive is empty" }
        return analyzePaths(displayName, totalSize, paths)
    }

    fun analyzePaths(displayName: String, totalSizeBytes: Long, paths: List<String>): ZipInspectionResult {
        val hasPubspec = paths.any { it.endsWith("pubspec.yaml") }
        val hasGradleWrapper = paths.any { it.endsWith("gradlew") }
        val hasManifest = paths.any { it.endsWith("AndroidManifest.xml") }
        val hasSettingsGradle = paths.filter {
            it.endsWith("settings.gradle") || it.endsWith("settings.gradle.kts")
        }

        // Determine root subdirectory (handle single wrapping folder in GitHub/Android Studio zips)
        val rootSubdir = detectRootSubdir(paths, hasPubspec, hasSettingsGradle)

        // Check module count for multi-module detection
        val buildGradleFiles = paths.count {
            it.endsWith("build.gradle") || it.endsWith("build.gradle.kts")
        }
        val hasKotlin = paths.any { it.endsWith(".kt") || it.endsWith(".kts") }
        val hasJava = paths.any { it.endsWith(".java") }
        val hasCompose = paths.any { it.endsWith("MainActivity.kt") || it.endsWith("build.gradle.kts") || it.contains("ui/theme/") }

        val stack = when {
            hasPubspec -> ProjectStack.FLUTTER
            buildGradleFiles >= 3 && hasSettingsGradle.isNotEmpty() -> ProjectStack.MULTI_MODULE
            hasCompose && hasKotlin -> ProjectStack.COMPOSE
            hasKotlin -> ProjectStack.KOTLIN
            hasJava -> ProjectStack.JAVA
            else -> ProjectStack.UNKNOWN
        }

        return ZipInspectionResult(
            displayName = displayName,
            totalSizeBytes = totalSizeBytes,
            fileCount = paths.size,
            detectedStack = stack,
            rootSubdir = rootSubdir,
            hasGradleWrapper = hasGradleWrapper,
            hasManifest = hasManifest,
            hasPubspec = hasPubspec,
            securityVerified = true
        )
    }

    /**
     * Reads uploadable text/source entries from a validated ZIP archive into memory for GitHub Git Trees upload.
     * Strips redundant top-level wrapping directory when rootSubdir is supplied.
     */
    fun readUploadableFiles(context: Context, uri: Uri, stripPrefix: String): Map<String, ByteArray> {
        val result = linkedMapOf<String, ByteArray>()
        val prefix = stripPrefix.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        var totalRead = 0L

        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open selected ZIP archive")

        stream.use { input ->
            ZipInputStream(input).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val safePath = normalizeAndValidatePath(entry.name)
                    if (!entry.isDirectory) {
                        val relPath = if (prefix.isNotEmpty() && safePath.startsWith(prefix)) {
                            safePath.removePrefix(prefix)
                        } else safePath

                        val shouldSkip = excludedPathTokens.any { relPath.contains(it) } ||
                            relPath.endsWith(".jks") || relPath.endsWith(".keystore") ||
                            relPath.endsWith(".apk") || relPath.endsWith(".aab")

                        val ext = relPath.substringAfterLast('.', "").lowercase()
                        val allowExecWrapper = relPath.endsWith("gradlew") || relPath.endsWith("gradlew.bat")

                        if (!shouldSkip && (allowExecWrapper || ext !in dangerousExtensions)) {
                            require(result.size < MAX_UPLOAD_FILES) {
                                "ZIP contains more than $MAX_UPLOAD_FILES source files. Use GitHub Repository import for larger projects."
                            }
                            val bytes = readBoundedBytes(zis, MAX_UPLOAD_SINGLE_FILE_BYTES)
                            totalRead += bytes.size
                            require(totalRead <= MAX_TOTAL_UNCOMPRESSED_BYTES) {
                                "Total source size exceeds safe upload limit"
                            }
                            result[relPath] = bytes
                        }
                    }
                    zis.closeEntry()
                }
            }
        }
        return result
    }

    /**
     * Safely extracts `.apk` files from a GitHub Actions Artifact ZIP into a target directory.
     */
    fun extractApkFromArtifactZip(zipInput: InputStream, targetDir: File, baseName: String): File {
        if (!targetDir.exists()) targetDir.mkdirs()
        val canonicalTarget = targetDir.canonicalPath + File.separator

        ZipInputStream(zipInput).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val safeName = normalizeAndValidatePath(entry.name)
                if (!entry.isDirectory && safeName.endsWith(".apk", ignoreCase = true)) {
                    val safeFileName = safeName.substringAfterLast('/')
                        .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                        .ifBlank { "${baseName}.apk" }
                    val outFile = File(targetDir, safeFileName)
                    require(outFile.canonicalPath.startsWith(canonicalTarget)) {
                        "ZIP Slip blocked during artifact extraction"
                    }
                    outFile.outputStream().use { fos ->
                        val buffer = ByteArray(8192)
                        var copied = 0L
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            copied += read
                            require(copied <= MAX_TOTAL_UNCOMPRESSED_BYTES) {
                                "APK artifact exceeds safe extraction limit"
                            }
                            fos.write(buffer, 0, read)
                        }
                    }
                    zis.closeEntry()
                    return outFile
                }
                zis.closeEntry()
            }
        }
        throw IllegalStateException("No .apk file found inside GitHub Actions artifact archive")
    }

    private fun detectRootSubdir(
        paths: List<String>,
        hasPubspec: Boolean,
        settingsFiles: List<String>
    ): String {
        val anchor = when {
            hasPubspec -> paths.firstOrNull { it.endsWith("pubspec.yaml") }
            settingsFiles.isNotEmpty() -> settingsFiles.minByOrNull { it.length }
            else -> paths.firstOrNull { it.endsWith("build.gradle.kts") || it.endsWith("build.gradle") }
        } ?: return ""
        return if (anchor.contains('/')) anchor.substringBeforeLast('/') else ""
    }

    private fun drainAndCount(input: InputStream, limit: Long): Long {
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            require(total <= limit) { "Single file inside archive exceeds safe size limit" }
        }
        return total
    }

    private fun readBoundedBytes(input: InputStream, limit: Long): ByteArray {
        val bos = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            require(total <= limit) { "Single source file exceeds 6 MB limit" }
            bos.write(buffer, 0, read)
        }
        return bos.toByteArray()
    }

    fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx) ?: "project"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "project"
    }
}
