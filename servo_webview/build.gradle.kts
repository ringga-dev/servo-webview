import org.gradle.api.publish.maven.tasks.AbstractPublishToMaven
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.bundling.Zip
import org.gradle.plugins.signing.Sign
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    `maven-publish`
    signing
}

group = findProperty("POM_GROUP")?.toString() ?: "io.github.ringga-dev"
version = findProperty("POM_VERSION")?.toString() ?: "0.1.2"

kotlin {
    iosArm64()
    iosSimulatorArm64()
    jvm()
    js {
        browser()
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
    }
    android {
        namespace = "ngga.ring.servo_webview.library"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true
        }
        optimization {
            consumerKeepRules.apply {
                publish = true
                file("consumer-rules.pro")
            }
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        androidMain.dependencies {
            implementation(libs.compose.ui)
            implementation(libs.androidx.webkit)
            implementation(libs.androidx.activity.compose)
        }
        jvmMain.dependencies {
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.kotlinx.coroutinesSwing)
        }
        jsMain.dependencies {
            implementation(libs.wrappers.browser)
        }
    }
}

tasks.named<Test>("jvmTest") {
    testLogging {
        showStandardStreams = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.named<Jar>("jvmJar") {
    from(rootProject.file("LICENSE")) {
        into("META-INF")
        rename { "LICENSE" }
    }
    from(rootProject.file("NOTICE")) {
        into("META-INF")
        rename { "NOTICE" }
    }
    from(rootProject.file("THIRD_PARTY_NOTICES.md")) {
        into("META-INF")
        rename { "THIRD_PARTY_NOTICES.md" }
    }
}

val githubRepo = System.getenv("GITHUB_REPOSITORY")
    ?: findProperty("POM_GITHUB_REPO")?.toString()
    ?: "ringga-dev/servo-webview"
val pomUrl = findProperty("POM_URL")?.toString() ?: "https://github.com/$githubRepo"

publishing {
    repositories {
        maven {
            name = "MavenCentralStaging"
            url = uri(layout.buildDirectory.dir("central-staging"))
        }
        val gprUser = findProperty("gpr.user")?.toString() ?: System.getenv("GITHUB_ACTOR")
        val gprKey = findProperty("gpr.key")?.toString() ?: System.getenv("GITHUB_TOKEN")
        if (!gprUser.isNullOrBlank() && !gprKey.isNullOrBlank()) {
            maven {
                name = "GitHubPackages"
                url = uri("https://maven.pkg.github.com/$githubRepo")
                credentials {
                    username = gprUser
                    password = gprKey
                }
            }
        }
    }

    publications.withType<MavenPublication>().configureEach {
        val pubName = name
        val javadocJar = tasks.register<Jar>("${pubName}JavadocJar") {
            archiveClassifier.set("javadoc")
            archiveAppendix.set(pubName)
            destinationDirectory.set(layout.buildDirectory.dir("javadoc-jars/$pubName"))
        }
        artifact(javadocJar)

        pom {
            name.set("servo_webview")
            description.set(
                "Kotlin Multiplatform & Compose Multiplatform WebView using OS WebViews on Android/iOS and the Servo browser engine on JVM.",
            )
            url.set(pomUrl)
            licenses {
                license {
                    name.set("Mozilla Public License Version 2.0")
                    url.set("https://www.mozilla.org/en-US/MPL/2.0/")
                }
            }
            developers {
                developer {
                    id.set(findProperty("POM_DEVELOPER_ID")?.toString() ?: "ringga")
                    name.set(findProperty("POM_DEVELOPER_NAME")?.toString() ?: "Ringga")
                }
            }
            scm {
                url.set(pomUrl)
                connection.set("scm:git:https://github.com/$githubRepo.git")
                developerConnection.set("scm:git:ssh://git@github.com/$githubRepo.git")
            }
        }
    }
}

val signingKey = findProperty("signingInMemoryKey")?.toString() ?: System.getenv("SIGNING_KEY")
val signingPassword = findProperty("signingInMemoryKeyPassword")?.toString() ?: System.getenv("SIGNING_PASSWORD") ?: ""
val signingKeyId = findProperty("signingInMemoryKeyId")?.toString() ?: System.getenv("SIGNING_KEY_ID")

signing {
    isRequired = false
    if (!signingKey.isNullOrBlank()) {
        if (!signingKeyId.isNullOrBlank()) {
            useInMemoryPgpKeys(signingKeyId, signingKey, signingPassword)
        } else {
            useInMemoryPgpKeys(signingKey, signingPassword)
        }
        sign(publishing.publications)
    }
}

// Maven Central (the staging repo used for the Central Portal bundle) rejects
// unsigned artifacts, so fail fast with an actionable message instead of
// producing a bundle that can never be uploaded. Local publication
// (publishToMavenLocal) is unaffected and stays unsigned by design.
val centralPublishRequested = gradle.startParameter.taskNames.any { task ->
    task.contains("MavenCentralStaging") || task.contains("packageCentralBundle")
}
if (centralPublishRequested && signingKey.isNullOrBlank()) {
    throw GradleException(
        "A signing key is required to publish to Maven Central: set " +
            "'signingInMemoryKey' (and 'signingInMemoryKeyPassword'/'signingInMemoryKeyId') " +
            "in gradle.properties or the SIGNING_KEY/SIGNING_PASSWORD/SIGNING_KEY_ID " +
            "environment variables. Use publishToMavenLocal for local verification.",
    )
}

// Avoid implicit Gradle task ordering issues between KMP Sign tasks and AbstractPublishToMaven tasks.
tasks.withType<AbstractPublishToMaven>().configureEach {
    val signingTasks = tasks.withType<Sign>()
    mustRunAfter(signingTasks)
}

tasks.register<Zip>("packageCentralBundle") {
    group = "publishing"
    description = "Packages Maven publications into a Central Portal upload ZIP bundle."
    dependsOn("publishAllPublicationsToMavenCentralStagingRepository")
    from(layout.buildDirectory.dir("central-staging")) {
        exclude("**/maven-metadata.xml*")
    }
    archiveFileName.set("central-bundle.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
}

val isWindowsHost = System.getProperty("os.name").lowercase().contains("win")
val nativeDir = layout.projectDirectory.dir("native")

tasks.register<Exec>("buildServoNative") {
    group = "servo"
    description = "Builds the Rust JNI Servo engine library and copies it into jvmMain resources."
    workingDir = nativeDir.asFile
    if (isWindowsHost) {
        commandLine("powershell", "-ExecutionPolicy", "Bypass", "-File", nativeDir.file("build-native.ps1").asFile.absolutePath)
    } else {
        commandLine("bash", nativeDir.file("build-native.sh").asFile.absolutePath)
    }
}
