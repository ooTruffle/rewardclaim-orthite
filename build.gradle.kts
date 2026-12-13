import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // Ornithe's Loom fork + Ploceus, same setup as HyInfo / HyBedWars on 1.8.9.
    id("net.fabricmc.fabric-loom-remap") version "1.19-SNAPSHOT"
    id("ploceus") version "1.19-SNAPSHOT"
    // Kotlin + the Compose compiler, for the PolyCompose reward picker.
    id("org.jetbrains.kotlin.jvm") version "2.4.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
    id("dev.deftu.gradle.bloom") version "0.2.0"
}

ploceus {
    setIntermediaryGeneration(2)
}

val modId = "rewardclaim"
val modName = "RewardClaim"
val modVersion = "1.0.0"
val mcVersion = "1.8.9"
val loaderVersion = "0.20.1"
val oslVersion = "0.22.2"
// Matches the OneConfig in the OneClient 1.8.9 instance. 1.9+ ships the Compose UI kit
// (OneConfigComposeScreen, ModalDialog, TextButton...) on PolyCompose 3.x.
val oneconfigVersion = "1.11.2"
val javaVersion = 25

version = "$modVersion+$mcVersion"
group = "com.ootruffle"
base.archivesName.set(modId)

repositories {
    mavenCentral()
    google()

    // Compose Multiplatform + androidx artifacts that OneConfig/PolyCompose pull in.
    maven("https://maven.cloverclient.com/releases")
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://redirector.kotlinlang.org/maven/compose-dev")

    maven("https://maven.fabricmc.net/")
    maven("https://repo.polyfrost.org/releases")
    maven("https://repo.polyfrost.org/snapshots")
}

dependencies {
    minecraft("com.mojang:minecraft:$mcVersion")
    // MCP-stable mappings (via ploceus), so names match classic 1.8.9 modding.
    mappings(ploceus.mcpMappings("stable", "1.8.9", "22"))

    modImplementation("net.fabricmc:fabric-loader:$loaderVersion")
    // OSL provides the pre-1.14 ModInitializer entrypoint.
    ploceus.dependOsl(oslVersion)

    implementation(kotlin("stdlib"))

    // Brings PolyCompose, Compose and fabric-language-kotlin with it.
    modImplementation("org.polyfrost.oneconfig:$mcVersion-ornithe:$oneconfigVersion")
}

loom {
    fabricModJsonPath = rootProject.file("src/main/resources/fabric.mod.json")

    runConfigs.all {
        runDirectory = rootProject.file("run")
    }
    runConfigs.remove(runConfigs["server"])
}

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.toVersion(javaVersion)
    targetCompatibility = JavaVersion.toVersion(javaVersion)

    toolchain {
        vendor = JvmVendorSpec.ADOPTIUM
        languageVersion.set(JavaLanguageVersion.of(javaVersion))
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(javaVersion.toString())
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(javaVersion)
}

bloom {
    replacement("@MOD_ID@", modId)
    replacement("@MOD_NAME@", modName)
    replacement("@MOD_VERSION@", modVersion)
}

tasks.processResources {
    val props = mapOf(
        "mod_id" to modId,
        "mod_name" to modName,
        "mod_version" to modVersion,
        "loader_version" to loaderVersion,
        "osl_version" to oslVersion,
        "oneconfig_version" to oneconfigVersion,
        "java_version" to javaVersion.toString()
    )
    inputs.properties(props)
    filesMatching(listOf("fabric.mod.json", "mixins.$modId.json")) {
        expand(props)
    }
}
