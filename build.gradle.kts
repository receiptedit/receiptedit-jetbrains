import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.2.21"
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "com.receiptedit"
version = providers.gradleProperty("pluginVersion").get()

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        create(IntelliJPlatformType.IntellijIdeaCommunity, providers.gradleProperty("platformVersion"))
        testFramework(TestFrameworkType.Platform)
    }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.opentest4j:opentest4j:1.3.0")
}

// Builds with JDK 21. 2024.1 runs on Java 17, so the bytecode targets 17.
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

kotlin {
    compilerOptions {
        // 2024.1 bundles the Kotlin 1.9 standard library, so compile against API 1.9 (Kotlin 2.2 is the last compiler that allows it).
        apiVersion.set(KotlinVersion.KOTLIN_1_9)
        languageVersion.set(KotlinVersion.KOTLIN_1_9)
    }
}

intellijPlatform {
    instrumentCode = false

    pluginConfiguration {
        id = "com.receiptedit.jetbrains"
        name = "ReceiptEdit: Invoices, Receipts and Sales Tax"
        version = providers.gradleProperty("pluginVersion")

        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            untilBuild = provider { null }
        }

        vendor {
            name = "ReceiptEdit"
            email = "hello@receiptedit.com"
            url = "https://receiptedit.com"
        }

        changeNotes = """
            <h3>1.0.0</h3>
            <ul>
              <li>First release.</li>
              <li>Look up US sales tax by ZIP code or by state. Free, no API key.</li>
              <li>Calculate invoice and receipt totals from a JSON file in the editor. Free, no API key.</li>
              <li>Create an invoice or receipt PDF (or PNG) from a JSON file with your free ReceiptEdit API key.</li>
              <li>Insert a sample invoice or receipt JSON to start from.</li>
              <li>Open the free online receipt maker and invoice generator.</li>
              <li>API key kept in the IDE password safe (Settings, Tools, ReceiptEdit).</li>
            </ul>
        """.trimIndent()
    }

    pluginVerification {
        ides {
            // Oldest supported release, the first unified IntelliJ IDEA, and the latest one.
            create(IntelliJPlatformType.IntellijIdeaCommunity, "2024.1.7")
            create(IntelliJPlatformType.IntellijIdea, "2025.3")
            create(IntelliJPlatformType.IntellijIdea, "2026.3.2")
        }
    }

    publishing {
        // Marketplace token from the environment, or -PintellijPlatformPublishingToken=...
        token = providers.environmentVariable("JETBRAINS_MARKETPLACE_TOKEN")
            .orElse(providers.gradleProperty("intellijPlatformPublishingToken"))
    }
}

tasks {
    test {
        systemProperty("receiptedit.pluginVersion", project.version.toString())
        providers.gradleProperty("receiptedit.live").orNull?.let { systemProperty("receiptedit.live", it) }
    }
}
