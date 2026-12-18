package com.example.data.github

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object GitHubClientProvider {
    const val WORKFLOW_FILE_NAME = "apk-forge-build.yml"
    const val WORKFLOW_REPO_PATH = ".github/workflows/apk-forge-build.yml"

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    // Logs basic method/status ONLY; Authorization headers and token payloads are strictly redacted.
    private val safeLogger = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
        redactHeader("Authorization")
        redactHeader("Cookie")
    }

    val authApi: GitHubAuthApi by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(safeLogger)
            .build()
        Retrofit.Builder()
            .baseUrl("https://github.com/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GitHubAuthApi::class.java)
    }

    fun createApi(token: String): GitHubApiService {
        val client = OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor { chain ->
                val original = chain.request()
                val reqBuilder = original.newBuilder()
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .header("User-Agent", "APKForge-Android/1.0")
                // Never forward GitHub Authorization header to third-party signed Azure/S3 artifact redirect hosts
                val host = original.url.host
                if (host.equals("api.github.com", ignoreCase = true) || host.endsWith(".github.com", ignoreCase = true)) {
                    reqBuilder.header("Authorization", "Bearer $token")
                }
                chain.proceed(reqBuilder.build())
            }
            .addInterceptor(safeLogger)
            .build()

        return Retrofit.Builder()
            .baseUrl("https://api.github.com/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GitHubApiService::class.java)
    }

    fun parseRepoUrl(rawInput: String): Pair<String, String>? {
        val trimmed = rawInput.trim().removeSuffix("/").removeSuffix(".git")
        val regex = Regex("""^(?:https://github\.com/)?([A-Za-z0-9_.\-]+)/([A-Za-z0-9_.\-]+)$""")
        val match = regex.matchEntire(trimmed) ?: return null
        return match.groupValues[1] to match.groupValues[2]
    }
}
