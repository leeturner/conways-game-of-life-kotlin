plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.kapt)
  alias(libs.plugins.kotlin.allopen)
  alias(libs.plugins.micronaut.application)
  alias(libs.plugins.shadow)
  alias(libs.plugins.detekt)
  alias(libs.plugins.kotlinter)
}

version = "0.1"
group = "com.leeturner.cgol"

repositories {
    mavenCentral()
}

dependencies {
  kapt(libs.picocli.codegen)

  implementation(libs.picocli)
  implementation(libs.micronaut.kotlin.runtime)
  implementation(libs.micronaut.picocli)
  implementation(libs.arrow.core)
  implementation(libs.korge)
  implementation(platform(libs.jackson.bom))

  runtimeOnly(libs.logback.classic)

  testImplementation(libs.strikt.core)
  testImplementation(libs.strikt.arrow)

  detektPlugins(libs.arrow.detekt.rules)

  // detekt and ktlint bundle the Kotlin analysis API, which pulls in old Guava and OpenTelemetry; keep them past the open advisories.
  // Constraints, not platforms: any dependency on "detekt" replaces the detekt-cli it adds by default
  constraints {
    for (tool in listOf("detekt", "ktlint")) {
      add(tool, libs.guava)
      add(tool, libs.opentelemetry.api)
    }
  }
}

// The analysis API also pulls in org.lz4:lz4-java, which is abandoned with open advisories; its fixes ship in the at.yawk.lz4 fork
configurations.configureEach {
  resolutionStrategy.dependencySubstitution {
    substitute(module("org.lz4:lz4-java")).using(module(libs.lz4.java.get().toString()))
  }
}

// KorGE's AWT/OpenGL window reflects into JDK internals and loads native code.
// Same package list as KorGE's jvmAddOpensList(); the platform packages only exist on their own OS.
val korgeCommonPackages = listOf("sun.java2d.opengl", "java.awt", "sun.awt")
val korgeMacPackages = listOf("sun.lwawt", "sun.lwawt.macosx", "com.apple.eawt", "com.apple.eawt.event")
val korgeLinuxPackages = listOf("sun.awt.X11")

application {
    mainClass = "com.leeturner.cgol.GameOfLifeCommand"
    // Command-line flags warn about packages missing on this OS, so only pass this OS's ones
    val os = System.getProperty("os.name").lowercase()
    val platformPackages =
        when {
            "mac" in os -> korgeMacPackages
            "linux" in os -> korgeLinuxPackages
            else -> emptyList()
        }
    applicationDefaultJvmArgs =
        (korgeCommonPackages + platformPackages)
            .map { "--add-opens=java.desktop/$it=ALL-UNNAMED" } + "--enable-native-access=ALL-UNNAMED"
}

// So `java -jar golk-all.jar -r korge` works without flags; the manifest quietly skips packages this OS lacks
tasks.shadowJar {
    manifest {
        attributes(
            "Add-Opens" to
                (korgeCommonPackages + korgeMacPackages + korgeLinuxPackages).joinToString(" ") { "java.desktop/$it" },
            "Enable-Native-Access" to "ALL-UNNAMED",
        )
    }
}

java {
    sourceCompatibility = JavaVersion.toVersion("25")
}

kotlin {
    jvmToolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

detekt {
  toolVersion = libs.versions.detekt.get()
  config.setFrom(file("config/detekt/detekt.yml"))
  buildUponDefaultConfig = true
}

// The Arrow rules need type resolution, which plain `detekt` doesn't have
tasks.check { dependsOn(tasks.detektMain, tasks.detektTest) }

micronaut {
    version(libs.versions.micronaut.version.get())
    testRuntime("junit5")
    processing {
        incremental(true)
        annotations("com.leeturner.cgol.*")
    }
}

tasks.named<io.micronaut.gradle.docker.MicronautDockerfile>("dockerfile") {
  baseImage = "eclipse-temurin:25-jre"
}

tasks.named<io.micronaut.gradle.docker.NativeImageDockerfile>("dockerfileNative") {
    jdkVersion = "25"
}


