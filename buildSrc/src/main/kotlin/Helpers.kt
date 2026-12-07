import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.impl.VariantOutputImpl
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByName
import java.util.Properties

private val Project.android get() = extensions.getByName<ApplicationExtension>("android")

private val Project.androidComponents
    get() = extensions.getByName<ApplicationAndroidComponentsExtension>("androidComponents")

private lateinit var metadata: Properties

fun Project.requireMetadata(): Properties {
    if (!::metadata.isInitialized) {
        metadata = Properties().apply {
            load(rootProject.file("xenobox.properties").inputStream())
        }
    }
    return metadata
}

fun Project.setupCommon() {
    android.apply {
        buildToolsVersion = "36.0.0"
        compileSdk = 37
        compileSdkMinor = 1
        defaultConfig {
            minSdk = 23
            targetSdk = 35
        }
        buildTypes {
            getByName("release") {
                isMinifyEnabled = true
            }
        }
        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_1_8
            targetCompatibility = JavaVersion.VERSION_1_8
        }
        lint {
            showAll = true
            checkAllWarnings = true
            checkReleaseBuilds = true
            warningsAsErrors = true
            textOutput = project.file("build/lint.txt")
            htmlOutput = project.file("build/lint.html")
        }
        packaging {
            resources.excludes.addAll(
                listOf(
                    "**/*.kotlin_*",
                    "/META-INF/*.version",
                    "/META-INF/native/**",
                    "/META-INF/native-image/**",
                    "/META-INF/INDEX.LIST",
                    "DebugProbesKt.bin",
                    "com/**",
                    "org/**",
                    "**/*.java",
                    "**/*.proto",
                    "okhttp3/**"
                )
            )
        }
        buildTypes {
            getByName("release") {
                isShrinkResources = true
                if (System.getenv("nkmr_minify") == "0") {
                    isShrinkResources = false
                    isMinifyEnabled = false
                }
            }
            getByName("debug") {
                isDebuggable = true
                isJniDebuggable = true
            }
        }
    }
    androidComponents.onVariants { variant ->
        variant.outputs.forEach { output ->
            val impl = output as VariantOutputImpl
            val versionName = output.versionName.orNull ?: ""
            impl.outputFileName.set(
                impl.outputFileName.get().replace(
                    "app", "${project.name}-$versionName"
                ).replace("-release", "").replace("-oss", "")
            )
        }
    }
}

fun Project.setupApp() {
    val pkgName = requireMetadata().getProperty("PACKAGE_NAME")
    val verName = requireMetadata().getProperty("VERSION_NAME")
    val verCode = requireMetadata().getProperty("VERSION_CODE").toInt()
    android.apply {
        defaultConfig {
            applicationId = pkgName
            versionCode = verCode
            versionName = verName
            buildConfigField("String", "PRE_VERSION_NAME", "\"\"")
        }
    }
    setupCommon()

    // Optional unified signing: when CI provides the release keystore via
    // environment variables, sign every build type with it so CI builds and
    // official builds can update-install over each other. Without the env
    // vars, local/default signing is left untouched.
    val xenoKeystore = System.getenv("XENO_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
        ?.let { java.io.File(it) }?.takeIf { it.isFile }
    if (xenoKeystore != null) {
        android.apply {
            signingConfigs {
                create("xeno") {
                    storeFile = xenoKeystore
                    storePassword = System.getenv("XENO_KEYSTORE_PASSWORD") ?: ""
                    keyAlias = System.getenv("XENO_KEY_ALIAS") ?: ""
                    keyPassword = System.getenv("XENO_KEY_PASSWORD") ?: ""
                }
            }
            buildTypes {
                getByName("debug") {
                    signingConfig = signingConfigs.getByName("xeno")
                }
                getByName("release") {
                    signingConfig = signingConfigs.getByName("xeno")
                }
            }
        }
    }

    android.apply {
        buildTypes {
            getByName("release") {
                proguardFiles(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    file("proguard-rules.pro")
                )
            }
        }

        splits.abi {
            reset()
            isEnable = true
            isUniversalApk = true
            val builtAbis = providers.gradleProperty("xeno.abis").orNull
                ?.split(",") ?: listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            include(*builtAbis.toTypedArray())
        }

        flavorDimensions += "vendor"
        productFlavors {
            create("oss")
            create("fdroid")
            create("play")
            create("preview") {
                buildConfigField(
                    "String",
                    "PRE_VERSION_NAME",
                    "\"${requireMetadata().getProperty("PRE_VERSION_NAME")}\""
                )
            }
        }

        for (abi in listOf("Arm64", "Arm", "X64", "X86")) {
            tasks.create("assemble" + abi + "FdroidRelease") {
                dependsOn("assembleFdroidRelease")
            }
        }

        sourceSets.getByName("main").apply {
            jniLibs.srcDir("executableSo")
        }
    }
    androidComponents.onVariants { variant ->
        variant.outputs.forEach { output ->
            val impl = output as VariantOutputImpl
            val current = impl.outputFileName.get()
            val isPreview = current.contains("-preview")
            val versionName = output.versionName.orNull ?: ""
            // Build the final name deterministically: setupCommon's rename has
            // already run on this output, so chaining replaces would duplicate
            // the version segment. Extract only the ABI suffix from the
            // current name and compose "XenoBox-<version>[-<abi>].apk".
            val abiSuffix = listOf("-arm64-v8a", "-armeabi-v7a", "-x86_64", "-x86")
                .firstOrNull { current.contains(it) } ?: "-universal"
            impl.outputFileName.set(
                if (isPreview) {
                    "XenoBox-" + requireMetadata().getProperty("PRE_VERSION_NAME") + abiSuffix + ".apk"
                } else {
                    "XenoBox-$versionName$abiSuffix.apk"
                }
            )
        }
    }
}