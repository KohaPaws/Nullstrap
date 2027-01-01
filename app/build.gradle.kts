import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.serialization)
}

// Preserve Discord's SDK classes while replacing its eager native-library
// initializer with the app's equivalent, which loads the verified download.
val prepareDiscordSdk = tasks.register("prepareDiscordSdk") {
    val source = layout.projectDirectory.file("libs/discord_partner_sdk.aar")
    val output = layout.buildDirectory.file("generated/discord-sdk/discord_partner_sdk.aar")
    inputs.file(source)
    outputs.file(output)
    doLast {
        val target = output.get().asFile
        target.parentFile.mkdirs()
        ZipFile(source.asFile).use { aar ->
            ZipOutputStream(target.outputStream()).use { dest ->
                aar.entries().asSequence().forEach { entry ->
                    dest.putNextEntry(ZipEntry(entry.name))
                    if (!entry.isDirectory) {
                        if (entry.name == "libs/discord_partner_sdk.jar") {
                            val jarBytes = ByteArrayOutputStream()
                            ZipInputStream(aar.getInputStream(entry)).use { input ->
                                ZipOutputStream(jarBytes).use { jar ->
                                    while (true) {
                                        val item = input.nextEntry ?: break
                                        if (item.name != "com/discord/socialsdk/DiscordSocialSdkInit.class") {
                                            jar.putNextEntry(ZipEntry(item.name))
                                            input.copyTo(jar)
                                            jar.closeEntry()
                                        }
                                        input.closeEntry()
                                    }
                                }
                            }
                            dest.write(jarBytes.toByteArray())
                        } else {
                            aar.getInputStream(entry).use { it.copyTo(dest) }
                        }
                    }
                    dest.closeEntry()
                }
            }
        }
    }
}

android {
    namespace = "com.chevstrap.rbx"
    ndkVersion = "27.0.12077973"

    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.chevstrap.rbx"

        minSdk = 26
        targetSdk = 37

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        versionCode = 11
        versionName = "2.0.9"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        buildConfig = true
        prefab = true
    }

    packaging {
        jniLibs.excludes += "**/libdiscord_partner_sdk.so"
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    val sourceRevision = try {
        val result = providers.exec {
            commandLine("git", "rev-parse", "HEAD")
            workingDir(rootProject.projectDir)
        }.standardOutput.asText.get().trim()
        if (result.matches(Regex("[0-9a-fA-F]{40}"))) result else ""
    } catch (_: Exception) { "" }
    defaultConfig {
        buildConfigField("String", "SOURCE_REVISION", "\"$sourceRevision\"")
    }
}

dependencies {
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation(files(layout.buildDirectory.file("generated/discord-sdk/discord_partner_sdk.aar")).builtBy(prepareDiscordSdk))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    implementation(projects.common)

    testImplementation(libs.junit)
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
