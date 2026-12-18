package com.example.data.github

/**
 * Generates the real multi-stack GitHub Actions workflow (.github/workflows/apk-forge-build.yml)
 * supporting Android Native Kotlin, Java, Jetpack Compose, Gradle multi-module, and Flutter.
 * Auto-detects project layout, JDK version (17/21), and handles optional Release Signing Secrets securely.
 */
object GitHubWorkflowTemplate {
    fun buildYaml(): String = """
name: APK Forge Build

on:
  workflow_dispatch:
    inputs:
      build_variant:
        description: 'APK variant to build (debug, release, both)'
        required: true
        default: 'debug'
        type: choice
        options:
          - debug
          - release
          - both
      root_subdir:
        description: 'Relative path to project root inside repo (blank for repo root)'
        required: false
        default: ''
        type: string
      use_signing:
        description: 'Sign release APK using repository secrets if available'
        required: false
        default: 'false'
        type: string

permissions:
  contents: read

jobs:
  build_apk:
    name: Build Android APK
    runs-on: ubuntu-latest
    timeout-minutes: 45

    steps:
      - name: Checkout repository
        uses: actions/checkout@v4

      - name: Detect project type and root
        id: detect
        shell: bash
        env:
          INPUT_SUBDIR: ${'$'}{{ inputs.root_subdir }}
        run: |
          ROOT_DIR="${'$'}{INPUT_SUBDIR:-.}"
          if [ ! -d "${'$'}ROOT_DIR" ]; then
            echo "ERROR: Root directory '${'$'}ROOT_DIR' does not exist."
            exit 1
          fi
          echo "root_dir=${'$'}ROOT_DIR" >> "${'$'}GITHUB_OUTPUT"

          if [ -f "${'$'}ROOT_DIR/pubspec.yaml" ]; then
            echo "stack=flutter" >> "${'$'}GITHUB_OUTPUT"
            echo "Detected stack: Flutter"
          elif [ -f "${'$'}ROOT_DIR/settings.gradle.kts" ] || [ -f "${'$'}ROOT_DIR/settings.gradle" ] || [ -f "${'$'}ROOT_DIR/build.gradle.kts" ] || [ -f "${'$'}ROOT_DIR/build.gradle" ]; then
            echo "stack=gradle" >> "${'$'}GITHUB_OUTPUT"
            echo "Detected stack: Android Gradle (Kotlin/Java/Compose)"
          else
            FOUND_PUBSPEC=${'$'}(find . -maxdepth 3 -name pubspec.yaml | head -n 1 || true)
            FOUND_SETTINGS=${'$'}(find . -maxdepth 3 \( -name settings.gradle.kts -o -name settings.gradle \) | head -n 1 || true)
            if [ -n "${'$'}FOUND_PUBSPEC" ]; then
              echo "root_dir=${'$'}(dirname "${'$'}FOUND_PUBSPEC")" >> "${'$'}GITHUB_OUTPUT"
              echo "stack=flutter" >> "${'$'}GITHUB_OUTPUT"
            elif [ -n "${'$'}FOUND_SETTINGS" ]; then
              echo "root_dir=${'$'}(dirname "${'$'}FOUND_SETTINGS")" >> "${'$'}GITHUB_OUTPUT"
              echo "stack=gradle" >> "${'$'}GITHUB_OUTPUT"
            else
              echo "ERROR: No Gradle or Flutter build files found."
              exit 1
            fi
          fi

          JAVA_VER="17"
          if grep -rqE "VERSION_21|jvmTarget.*21|JavaVersion\.VERSION_21|com\.android\.application.*8\.[7-9]|com\.android\.application.*9\." "${'$'}ROOT_DIR" 2>/dev/null; then
            JAVA_VER="21"
          fi
          echo "java_version=${'$'}JAVA_VER" >> "${'$'}GITHUB_OUTPUT"
          echo "Selected JDK: ${'$'}JAVA_VER"

      - name: Set up JDK
        uses: actions/setup-java@v4
        with:
          distribution: 'temurin'
          java-version: ${'$'}{{ steps.detect.outputs.java_version }}

      - name: Setup Flutter SDK
        if: steps.detect.outputs.stack == 'flutter'
        uses: subosito/flutter-action@v2
        with:
          channel: 'stable'
          cache: true

      - name: Setup Android SDK
        uses: android-actions/setup-android@v3

      - name: Setup Gradle cache
        if: steps.detect.outputs.stack == 'gradle'
        uses: gradle/actions/setup-gradle@v4

      - name: Decode release signing keystore (if configured)
        id: signing
        shell: bash
        env:
          USE_SIGNING: ${'$'}{{ inputs.use_signing }}
          KS_BASE64: ${'$'}{{ secrets.ANDROID_KEYSTORE_BASE64 }}
          KS_PASS: ${'$'}{{ secrets.ANDROID_KEYSTORE_PASSWORD }}
          KEY_ALIAS: ${'$'}{{ secrets.ANDROID_KEY_ALIAS }}
          KEY_PASS: ${'$'}{{ secrets.ANDROID_KEY_PASSWORD }}
        run: |
          if [ "${'$'}USE_SIGNING" = "true" ] && [ -n "${'$'}KS_BASE64" ] && [ -n "${'$'}KS_PASS" ] && [ -n "${'$'}KEY_ALIAS" ]; then
            echo "${'$'}KS_BASE64" | base64 --decode > "${'$'}RUNNER_TEMP/release-signing.jks"
            echo "signed=true" >> "${'$'}GITHUB_OUTPUT"
            echo "keystore_path=${'$'}RUNNER_TEMP/release-signing.jks" >> "${'$'}GITHUB_OUTPUT"
            echo "Release signing configured securely in runner temp directory."
          else
            echo "signed=false" >> "${'$'}GITHUB_OUTPUT"
            echo "Building without external signing keystore (unsigned release or debug)."
          fi

      - name: Build Android Gradle APKs
        if: steps.detect.outputs.stack == 'gradle'
        shell: bash
        working-directory: ${'$'}{{ steps.detect.outputs.root_dir }}
        env:
          VARIANT: ${'$'}{{ inputs.build_variant }}
          SIGNED: ${'$'}{{ steps.signing.outputs.signed }}
          KS_PATH: ${'$'}{{ steps.signing.outputs.keystore_path }}
          KS_PASS: ${'$'}{{ secrets.ANDROID_KEYSTORE_PASSWORD }}
          KEY_ALIAS: ${'$'}{{ secrets.ANDROID_KEY_ALIAS }}
          KEY_PASS: ${'$'}{{ secrets.ANDROID_KEY_PASSWORD }}
        run: |
          if [ -f "./gradlew" ]; then
            chmod +x ./gradlew
            GRADLE_CMD="./gradlew"
          else
            GRADLE_CMD="gradle"
          fi

          SIGN_ARGS=()
          if [ "${'$'}SIGNED" = "true" ]; then
            SIGN_ARGS+=("-Pandroid.injected.signing.store.file=${'$'}KS_PATH")
            SIGN_ARGS+=("-Pandroid.injected.signing.store.password=${'$'}KS_PASS")
            SIGN_ARGS+=("-Pandroid.injected.signing.key.alias=${'$'}KEY_ALIAS")
            SIGN_ARGS+=("-Pandroid.injected.signing.key.password=${'$'}{KEY_PASS:-${'$'}KS_PASS}")
          fi

          if [ "${'$'}VARIANT" = "debug" ] || [ "${'$'}VARIANT" = "both" ]; then
            ${'$'}GRADLE_CMD assembleDebug --stacktrace --no-daemon
          fi
          if [ "${'$'}VARIANT" = "release" ] || [ "${'$'}VARIANT" = "both" ]; then
            ${'$'}GRADLE_CMD assembleRelease "${'$'}{SIGN_ARGS[@]}" --stacktrace --no-daemon
          fi

      - name: Build Flutter APKs
        if: steps.detect.outputs.stack == 'flutter'
        shell: bash
        working-directory: ${'$'}{{ steps.detect.outputs.root_dir }}
        env:
          VARIANT: ${'$'}{{ inputs.build_variant }}
          SIGNED: ${'$'}{{ steps.signing.outputs.signed }}
          KS_PATH: ${'$'}{{ steps.signing.outputs.keystore_path }}
          KS_PASS: ${'$'}{{ secrets.ANDROID_KEYSTORE_PASSWORD }}
          KEY_ALIAS: ${'$'}{{ secrets.ANDROID_KEY_ALIAS }}
          KEY_PASS: ${'$'}{{ secrets.ANDROID_KEY_PASSWORD }}
        run: |
          flutter pub get
          if [ "${'$'}SIGNED" = "true" ] && [ -d "android" ]; then
            cat > android/key.properties <<EOF
          storePassword=${'$'}KS_PASS
          keyPassword=${'$'}{KEY_PASS:-${'$'}KS_PASS}
          keyAlias=${'$'}KEY_ALIAS
          storeFile=${'$'}KS_PATH
          EOF
          fi
          if [ "${'$'}VARIANT" = "debug" ] || [ "${'$'}VARIANT" = "both" ]; then
            flutter build apk --debug
          fi
          if [ "${'$'}VARIANT" = "release" ] || [ "${'$'}VARIANT" = "both" ]; then
            flutter build apk --release
          fi

      - name: Collect built APKs
        id: collect
        shell: bash
        run: |
          mkdir -p "${'$'}RUNNER_TEMP/apkforge_out"
          find "${'$'}{{ steps.detect.outputs.root_dir }}" -type f -name "*.apk" \
            -path "*outputs*" -exec cp -f {} "${'$'}RUNNER_TEMP/apkforge_out/" \;
          COUNT=${'$'}(find "${'$'}RUNNER_TEMP/apkforge_out" -type f -name "*.apk" | wc -l | tr -d ' ')
          echo "apk_count=${'$'}COUNT" >> "${'$'}GITHUB_OUTPUT"
          ls -lh "${'$'}RUNNER_TEMP/apkforge_out"
          if [ "${'$'}COUNT" -eq 0 ]; then
            echo "ERROR: Build completed without producing any APK files."
            exit 1
          fi

      - name: Upload Debug APK artifact
        if: inputs.build_variant == 'debug' || inputs.build_variant == 'both'
        uses: actions/upload-artifact@v4
        with:
          name: apkforge-debug-${'$'}{{ github.run_number }}
          path: ${'$'}{{ runner.temp }}/apkforge_out/*debug*.apk
          if-no-files-found: warn
          retention-days: 30

      - name: Upload Release APK artifact
        if: inputs.build_variant == 'release' || inputs.build_variant == 'both'
        uses: actions/upload-artifact@v4
        with:
          name: apkforge-release-${'$'}{{ steps.signing.outputs.signed == 'true' && 'signed' || 'unsigned' }}-${'$'}{{ github.run_number }}
          path: ${'$'}{{ runner.temp }}/apkforge_out/*release*.apk
          if-no-files-found: warn
          retention-days: 30

      - name: Clean up temporary keystore
        if: always()
        shell: bash
        run: |
          rm -f "${'$'}RUNNER_TEMP/release-signing.jks"
          rm -f "${'$'}{{ steps.detect.outputs.root_dir }}/android/key.properties"
""".trimIndent() + "\n"
}
