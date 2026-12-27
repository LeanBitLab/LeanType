import com.android.build.api.variant.ApplicationVariant
import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.serialization") version "2.2.21"
    kotlin("plugin.compose") version "2.2.21"
    kotlin("plugin.parcelize")
}

// Load keystore properties
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(keystorePropertiesFile.inputStream())
}

// "-beta2" for CI builds of a beta-444-2 tag, used in About and APK names: versionName stays the stable one
val betaSuffix = Regex("beta-\\d+-(\\d+)").matchEntire(providers.environmentVariable("GITHUB_REF_NAME").orNull ?: "")
    ?.let { "-beta" + it.groupValues[1] } ?: ""

android {
    compileSdk = 36

    defaultConfig {
        applicationId = "com.leanbitlab.leantype"
        // the lite release APKs are the ones built with -PenglishOnly
        buildConfigField("boolean", "LITE", providers.gradleProperty("englishOnly").isPresent.toString())
        buildConfigField("String", "BETA_SUFFIX", "\"$betaSuffix\"")
        buildConfigField("boolean", "FLICK", "false")
        minSdk = 23
        targetSdk = 35
        // ponytail: release version 4.3.3
        versionCode = 4460
        versionName = "4.4.6"

        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        
        ndk {
            abiFilters.addAll(arrayOf("armeabi-v7a", "arm64-v8a"))
        }
    }

    // ONNX Runtime is used instead of llama.cpp native build

    flavorDimensions += "privacy"
    productFlavors {
        create("standard") {
            dimension = "privacy"
            minSdk = 23
        }
        create("offline") {
            dimension = "privacy"
            applicationIdSuffix = ".offline"
            minSdk = 23
        }
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
                storeFile = rootProject.file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true  // Enable resource shrinking to reduce APK size and memory usage
            isDebuggable = false
            isJniDebuggable = false
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        create("nouserlib") { // same as release, but does not allow the user to provide a library
            isMinifyEnabled = true
            isShrinkResources = true  // Enable resource shrinking to reduce APK size
            isDebuggable = false
            isJniDebuggable = false
        }
        debug {
            // "normal" debug has minify for smaller APK to fit the GitHub 25 MB limit when zipped
            // and for better performance in case users want to install a debug APK
            isMinifyEnabled = false
            isJniDebuggable = false
            applicationIdSuffix = ".debug"
            ndk {
                abiFilters.add("x86_64")
            }
        }
        create("flick") { // separate app for flick typing, without gesture typing
            initWith(getByName("release"))
            applicationIdSuffix = ".flick"
            buildConfigField("boolean", "FLICK", "true")
        }
        create("runTests") { // build variant for running tests on CI that skips tests known to fail
            isMinifyEnabled = false
            isJniDebuggable = false
        }
        create("debugNoMinify") { // for faster builds in IDE
            isDebuggable = true
            isMinifyEnabled = false
            isJniDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".debug"
        }
    }

    applicationVariants.all {
        val flavor = productFlavors.firstOrNull()?.name ?: ""
        val number = when(flavor) {
            "standard" -> "1"
            "offline" -> "2"
            else -> ""
        }
        if (number.isNotEmpty()) {
            outputs.all {
                val output = this as? com.android.build.gradle.api.ApkVariantOutput
                output?.outputFileName = "$number-LeanType_${defaultConfig.versionName}$betaSuffix-${flavor}-${buildType.name}.apk"
            }
        }
    }

    androidComponents.beforeVariants(androidComponents.selector().withBuildType("flick").withFlavor("privacy" to "offline")) {
        it.enable = false
    }

    // got a little too big for GitHub after some dependency upgrades, so we remove the largest dictionary
    androidComponents.onVariants { variant: ApplicationVariant ->
        val patterns = mutableListOf<String>()
        if (variant.buildType == "debug") {
            patterns.add("main_ro.dict")
            variant.proguardFiles = emptyList()
            //noinspection ProguardAndroidTxtUsage we intentionally use the "normal" file here
            variant.proguardFiles.add(project.layout.buildDirectory.file(getDefaultProguardFile("proguard-android.txt").absolutePath))
            variant.proguardFiles.add(project.layout.buildDirectory.file(project.buildFile.parent + "/proguard-rules.pro"))
        }
        // Exclude all dictionary assets across all flavors (all downloaded on-demand)
        val dictsDir = project.file("src/main/assets/dicts")
        if (dictsDir.exists() && dictsDir.isDirectory) {
            dictsDir.listFiles()?.filter { it.name.endsWith(".dict") }?.sortedBy { it.name }?.forEach { file ->
                patterns.add(file.name)
            }
        }
        if (patterns.isNotEmpty()) {
            variant.androidResources.ignoreAssetsPatterns = patterns
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
        compose = true
        aidl = true
    }

    externalNativeBuild {
        ndkBuild {
            path = File("src/main/jni/Android.mk")
        }
    }
    ndkVersion = "28.0.13004108"

    packaging {
        jniLibs {
            // false is required for Android 16+ 16-KB page alignment compatibility on prebuilts.
            useLegacyPackaging = false
        }
        resources {
            excludes += "assets/dexopt/baseline.prof"
            excludes += "assets/dexopt/baseline.profm"
            excludes += "META-INF/DEPENDENCIES"
            excludes += "META-INF/LICENSE"
            excludes += "META-INF/LICENSE.txt"
            excludes += "META-INF/license.txt"
            excludes += "META-INF/**/LICENSE*"
            excludes += "META-INF/**/license*"
            excludes += "META-INF/NOTICE"
            excludes += "META-INF/NOTICE.txt"
            excludes += "META-INF/notice.txt"
            excludes += "META-INF/**/NOTICE*"
            excludes += "META-INF/**/notice*"
            excludes += "META-INF/ASL2.0"
            excludes += "META-INF/**/AL2.0"
            excludes += "META-INF/**/LGPL2.1"
            excludes += "META-INF/*.kotlin_module"
            excludes += "META-INF/kotlin-project-structure-metadata.json"
            excludes += "**/*.proto"
        }
    }



    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = JavaVersion.VERSION_17.toString()
    }

    // see https://github.com/Helium314/HeliBoard/issues/477
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // -PenglishOnly: leave the translated UI strings out of the APK, they ship as language packs
    // (tools/build_language_pack.py). Locale folders keep their typing config (bools.xml etc.).
    if (providers.gradleProperty("englishOnly").isPresent) {
        val englishOnlyRes = layout.buildDirectory.dir("generated/englishOnlyRes")
        val syncEnglishOnlyRes = tasks.register<Sync>("syncEnglishOnlyRes") {
            from("src/main/res")
            into(englishOnlyRes)
            exclude("values-*/strings*.xml")
        }
        sourceSets["main"].res.setSrcDirs(listOf(englishOnlyRes))
        tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(syncEnglishOnlyRes) }
    }

    namespace = "helium314.keyboard.latin"
    lint {
        abortOnError = true
        disable += "MissingTranslation"
        // style-only checks, no effect on behavior
        disable += listOf("TypographyEllipsis", "TypographyDashes", "UseKtx")
        // the translation tooling only handles <string>, and plurals would need per-locale quantity forms
        disable += "PluralsCandidate"
    }
}

dependencies {
    // androidx
    implementation("androidx.core:core-ktx:1.16.0") // 1.17 requires SDK 36
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.autofill:autofill:1.3.0")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    implementation("androidx.emoji2:emoji2:1.4.0")
    // coil for still thumbnail loading (coil-gif omitted to protect IME memory)
    implementation("io.coil-kt:coil:2.6.0")

    // kotlin
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    // compose
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    // newer than 2025.11.01 contains androidx.compose.material:material-android:1.10.0, which requires minSdk 23
    // maybe it's possible to use tools:overrideLibrary="androidx.compose.material" as it's not used explicitly, but probably this is just going to crash
    implementation(platform("androidx.compose:compose-bom:2025.11.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.navigation:navigation-compose:2.9.6")
    implementation("sh.calvin.reorderable:reorderable:2.4.3") // for easier re-ordering, todo: check 3.0.0
    implementation("com.github.skydoves:colorpicker-compose:1.1.3") // for user-defined colors

    // gemini ai proofreading
    "standardImplementation"("com.google.ai.client.generativeai:generativeai:0.9.0")
    "standardImplementation"("androidx.security:security-crypto:1.1.0-alpha06") // for encrypted API key storage

    // local llm proofreading is now dynamically provided by LeanType-Offline-AI-Plugin

    // Force 16 KB page-aligned version of graphics-path
    implementation("androidx.graphics:graphics-path:1.1.0")

    // CameraX for in-keyboard OCR viewfinder
    val cameraxVersion = "1.4.1"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")

    // WorkManager - required by plugins loaded via DexClassLoader.
    // ML Kit internally calls WorkManager.getInstance(context) using the host app context,
    // so the host app must have WorkManagerInitializer registered in its manifest.
    implementation("androidx.work:work-runtime-ktx:2.10.1")

    // test
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.17.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:runner:1.6.2")
    testImplementation("androidx.test:core:1.6.1")
}
dependencies {
    testImplementation("androidx.test.ext:junit:1.1.5")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Disable baseline/ART profile tasks to guarantee deterministic reproducible builds
tasks.configureEach {
    if (name.contains("ArtProfile", ignoreCase = true)) {
        enabled = false
    }
}
