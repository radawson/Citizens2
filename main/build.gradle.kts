import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    java
}

group = "net.citizensnpcs"
version = "2.0.45-SNAPSHOT"

val paperApiVersion = "26.3.build.278-stable"
val buildNumber = providers.environmentVariable("BUILD_NUMBER").orElse("Unknown")

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

repositories {
    maven("https://repo.papermc.io/repository/maven-public/")
    mavenCentral()
    maven("https://maven.citizensnpcs.co/repo")
    maven("https://repo.codemc.io/repository/maven-releases/")
    maven("https://jitpack.io") {
        mavenContent { releasesOnly() }
    }
    maven("https://repo.extendedclip.com/content/repositories/placeholderapi/")
    maven("https://maven.enginehub.org/repo/")
    maven("https://repo.alessiodp.com/releases/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:$paperApiVersion")
    compileOnly("com.mojang:authlib:10.0.77")
    compileOnly("io.netty:netty-transport:4.2.16.Final")
    compileOnly("com.googlecode.json-simple:json-simple:1.1.1")
    compileOnly("commons-lang:commons-lang:2.6")
    compileOnly("org.apache.logging.log4j:log4j-core:2.26.0")
    compileOnly("com.google.code.findbugs:jsr305:3.0.2")

    implementation("net.citizensnpcs:citizensapi:2.0.45-SNAPSHOT")
    implementation("net.byteflux:libby-bukkit:1.1.5")
    implementation("com.zaxxer:HikariCP:7.1.0")
    implementation("org.xerial:sqlite-jdbc:3.55.0.0")
    implementation("com.mysql:mysql-connector-j:26.10.0")

    compileOnly("it.unimi.dsi:fastutil:8.5.18")
    compileOnly("com.github.retrooper:packetevents-spigot:2.12.1") {
        exclude(group = "org.bukkit")
        exclude(group = "org.spigotmc")
        exclude(group = "io.papermc.paper")
    }
    compileOnly("ch.ethz.globis.phtree:phtree:2.8.2")
    compileOnly("team.unnamed:mocha:3.0.0")
    compileOnly("com.denizenscript:denizen:1.3.2-SNAPSHOT") {
        exclude(group = "org.bukkit")
        exclude(group = "org.spigotmc")
        exclude(group = "io.papermc.paper")
    }
    compileOnly("org.joml:joml:1.10.9")
    compileOnly("me.clip:placeholderapi:2.11.5") {
        exclude(group = "org.bukkit")
        exclude(group = "org.spigotmc")
        exclude(group = "io.papermc.paper")
    }
    compileOnly("com.github.MilkBowl:VaultAPI:1.7") {
        exclude(group = "org.bukkit")
        exclude(group = "org.spigotmc")
        exclude(group = "io.papermc.paper")
    }
    compileOnly("com.sk89q.worldguard:worldguard-bukkit:7.0.16") {
        exclude(group = "org.bukkit")
        exclude(group = "org.spigotmc")
        exclude(group = "io.papermc.paper")
    }
    // Runtime libraries previously loaded by Libby. Shade them into the plugin
    // jar with the Maven relocations so enable does not download them.
    implementation("net.kyori:adventure-text-minimessage:4.26.1")
    implementation("net.kyori:adventure-api:4.26.1")
    implementation("net.kyori:adventure-key:4.26.1")
    implementation("net.kyori:examination-api:1.3.0")
    implementation("net.kyori:examination-string:1.3.0")
    implementation("net.kyori:adventure-platform-bukkit:4.4.1")
    implementation("net.kyori:adventure-platform-api:4.4.1")
    implementation("net.kyori:adventure-text-serializer-bungeecord:4.4.1")
    implementation("net.kyori:adventure-text-serializer-legacy:4.26.1")
    implementation("net.kyori:adventure-nbt:4.26.1")
    implementation("net.kyori:adventure-text-serializer-gson:4.26.1")
    implementation("net.kyori:adventure-text-serializer-json:4.26.1")
    implementation("net.kyori:option:1.1.0")
    implementation("org.jspecify:jspecify:1.0.0")
    implementation("net.kyori:adventure-text-serializer-commons:4.26.1")
    implementation("net.kyori:adventure-text-serializer-gson-legacy-impl:4.26.1")
    implementation("net.kyori:adventure-text-serializer-json-legacy-impl:4.26.1")
    implementation("net.kyori:adventure-platform-facet:4.4.1")
    implementation("net.kyori:adventure-platform-viaversion:4.4.1") {
        exclude(group = "com.viaversion", module = "viaversion-api")
    }
    implementation("net.megavex:scoreboard-library-api:2.8.2")
    implementation("net.megavex:scoreboard-library-implementation:2.8.2")

    constraints {
        compileOnly("com.google.guava:guava:33.6.0-jre")
        compileOnly("com.google.code.gson:gson:2.14.0")
    }

    testImplementation("io.papermc.paper:paper-api:$paperApiVersion")
    testImplementation("net.citizensnpcs:citizensapi:2.0.45-SNAPSHOT")
    testImplementation("org.reflections:reflections:0.10.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.18.0")
    testImplementation("com.zaxxer:HikariCP:7.1.0")
    testImplementation("org.xerial:sqlite-jdbc:3.55.0.0")
    testImplementation("org.slf4j:slf4j-simple:2.0.17")
}

configurations.configureEach {
    resolutionStrategy {
        force("com.google.guava:guava:33.6.0-jre")
        force("com.google.code.gson:gson:2.14.0")
        capabilitiesResolution.withCapability("org.bukkit:bukkit") {
            select(candidates.first {
                val id = it.id
                id is ModuleComponentIdentifier && id.group == "io.papermc.paper"
            })
        }
        capabilitiesResolution.withCapability("io.papermc.paper:paper-api") {
            select(candidates.first {
                val id = it.id
                id is ModuleComponentIdentifier && id.group == "io.papermc.paper"
            })
        }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.processResources {
    filteringCharset = "UTF-8"
    val pluginVersion = project.version.toString()
    val build = buildNumber.get()
    filesMatching(listOf("plugin.yml", "*.json", "LICENSE")) {
        filter { line ->
            line.replace("\${project.version}", pluginVersion)
                .replace("\${BUILD_NUMBER}", build)
        }
    }
}

tasks.test {
    useJUnit()
    testLogging {
        events("passed", "skipped", "failed")
    }
}

tasks.jar {
    archiveBaseName.set("citizens-main")
}
