import java.util.zip.ZipFile

plugins {
    java
    id("com.gradleup.shadow") version "9.6.1"
}

group = "net.citizensnpcs"
version = "2.0.45-SNAPSHOT"

val citizensVersion = "2.0.45"
val buildNumber = providers.environmentVariable("BUILD_NUMBER").orElse("Unknown")

repositories {
    maven("https://repo.papermc.io/repository/maven-public/")
    mavenCentral()
    maven("https://maven.citizensnpcs.co/repo")
    maven("https://repo.alessiodp.com/releases/")
}

dependencies {
    implementation(project(":main"))
    implementation(project(":v26_3_R1"))
    implementation(project(":v26_4_R1"))
}

tasks.jar {
    enabled = false
}

tasks.shadowJar {
    archiveBaseName.set("Citizens")
    archiveVersion.set(citizensVersion)
    archiveClassifier.set("")
    archiveFileName.set(buildNumber.map { "Citizens-$citizensVersion-b$it.jar" })
    mergeServiceFiles()
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    filesMatching("META-INF/services/**") {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
    manifest {
        attributes(
            "paperweight-mappings-namespace" to "mojang",
        )
    }
    relocate("net.byteflux.libby", "clib.net.byteflux.libby")
    relocate("net.kyori", "clib.net.kyori")
    relocate("net.megavex.scoreboardlibrary", "clib.net.megavex.scoreboardlibrary")
    relocate("com.zaxxer.hikari", "clib.com.zaxxer.hikari")
    relocate("com.mysql", "clib.com.mysql")
    dependencies {
        exclude(dependency("io.papermc.paper:paper-api:.*"))
        exclude(dependency("org.spigotmc:spigot-api:.*"))
        exclude(dependency("org.bukkit:bukkit:.*"))
        exclude(dependency("com.google.code.gson:gson:.*"))
        exclude(dependency("com.google.guava:guava:.*"))
        exclude(dependency("com.github.retrooper:packetevents-spigot:.*"))
        exclude(dependency("com.viaversion:viaversion-api:.*"))
    }
}

val verifyShadedJar = tasks.register("verifyShadedJar") {
    group = "verification"
    description = "Fails if the shaded plugin jar is missing runtime classes the Maven build shaded or Libby loaded."
    dependsOn(tasks.shadowJar)
    val shadedJar = tasks.shadowJar.flatMap { it.archiveFile }
    inputs.file(shadedJar)
    doLast {
        val jarFile = shadedJar.get().asFile
        if (!jarFile.isFile) {
            throw GradleException("Shaded jar was not produced: $jarFile")
        }
        val names = mutableSetOf<String>()
        ZipFile(jarFile).use { zip ->
            zip.entries().asSequence().forEach { names.add(it.name) }
        }
        val required = listOf(
            "net/citizensnpcs/Citizens.class",
            "net/citizensnpcs/api/CitizensAPI.class",
            "net/citizensnpcs/api/util/Messaging.class",
            "net/citizensnpcs/nms/v26_3_R1/util/NMSImpl.class",
            "net/citizensnpcs/nms/v26_4_R1/util/NMSImpl.class",
            "clib/net/byteflux/libby/BukkitLibraryManager.class",
            "clib/net/byteflux/libby/Library.class",
            "clib/net/kyori/adventure/Adventure.class",
            "clib/net/kyori/adventure/text/minimessage/MiniMessage.class",
            "clib/net/kyori/adventure/platform/bukkit/MinecraftComponentSerializer.class",
            "clib/net/kyori/adventure/platform/bukkit/BukkitAudiences.class",
            "clib/net/kyori/adventure/platform/bukkit/BukkitComponentSerializer.class",
            "clib/net/kyori/adventure/platform/viaversion/ViaFacet.class",
            "clib/net/kyori/adventure/platform/facet/Facet.class",
            "clib/net/kyori/adventure/text/serializer/gson/legacyimpl/NBTLegacyHoverEventSerializer.class",
            "clib/net/kyori/adventure/text/serializer/json/legacyimpl/NBTLegacyHoverEventSerializer.class",
            "clib/net/kyori/examination/string/StringExaminer.class",
            "clib/net/kyori/adventure/key/Key.class",
            "clib/net/kyori/adventure/text/serializer/gson/GsonComponentSerializer.class",
            "clib/net/kyori/adventure/text/serializer/legacy/LegacyComponentSerializer.class",
            "clib/net/kyori/adventure/text/serializer/bungeecord/BungeeComponentSerializer.class",
            "clib/net/kyori/adventure/text/serializer/commons/ComponentTreeConstants.class",
            "clib/net/kyori/adventure/nbt/BinaryTag.class",
            "clib/net/kyori/examination/Examinable.class",
            "clib/net/kyori/option/Option.class",
            "clib/net/megavex/scoreboardlibrary/api/ScoreboardLibrary.class",
            "clib/net/megavex/scoreboardlibrary/api/exception/NoPacketAdapterAvailableException.class",
            "clib/net/megavex/scoreboardlibrary/implementation/ScoreboardLibraryImpl.class",
            "org/jspecify/annotations/Nullable.class",
            "net/citizensnpcs/storage/SqlStorage.class",
            "clib/com/zaxxer/hikari/HikariConfig.class",
            "clib/com/zaxxer/hikari/HikariDataSource.class",
            "clib/com/mysql/cj/jdbc/Driver.class",
            "clib/com/mysql/cj/jdbc/ConnectionImpl.class",
            "org/sqlite/JDBC.class",
            "org/sqlite/core/NativeDB.class",
            "org/sqlite/native/Linux/x86_64/libsqlitejdbc.so",
        )
        val missing = required.filterNot { names.contains(it) }
        val leaked = listOf(
            "net/byteflux/libby/BukkitLibraryManager.class",
            "net/kyori/adventure/platform/bukkit/MinecraftComponentSerializer.class",
            "net/megavex/scoreboardlibrary/api/ScoreboardLibrary.class",
            "net/megavex/scoreboardlibrary/implementation/ScoreboardLibraryImpl.class",
            "com/zaxxer/hikari/HikariDataSource.class",
            "com/mysql/cj/jdbc/Driver.class",
            "clib/org/sqlite/JDBC.class",
        ).filter { names.contains(it) }
        fun classBytes(entry: String): ByteArray? = ZipFile(jarFile).use { zip ->
            val zipEntry = zip.getEntry(entry) ?: return@use null
            zip.getInputStream(zipEntry).readBytes()
        }
        val messaging = classBytes("net/citizensnpcs/api/util/Messaging.class")
        val scoreboard = classBytes("net/citizensnpcs/trait/scoreboard/MegavexScoreboardManager.class")
        val sqlStorage = classBytes("net/citizensnpcs/storage/SqlStorage.class")
        val problems = mutableListOf<String>()
        if (missing.isNotEmpty()) {
            problems.add("Missing shaded runtime classes:\n" + missing.joinToString("\n") { "  $it" })
        }
        if (leaked.isNotEmpty()) {
            problems.add("Unrelocated library classes were packaged:\n" + leaked.joinToString("\n") { "  $it" })
        }
        if (messaging == null || !messaging.toString(Charsets.ISO_8859_1).contains("clib/net/kyori/adventure/platform/bukkit/MinecraftComponentSerializer")) {
            problems.add("Messaging was not relocated to clib.net.kyori")
        }
        if (scoreboard == null || !scoreboard.toString(Charsets.ISO_8859_1).contains("clib/net/megavex/scoreboardlibrary")) {
            problems.add("MegavexScoreboardManager was not relocated to clib.net.megavex.scoreboardlibrary")
        }
        if (sqlStorage == null || !sqlStorage.toString(Charsets.ISO_8859_1).contains("clib/com/zaxxer/hikari/HikariDataSource")) {
            problems.add("SqlStorage was not relocated to clib.com.zaxxer.hikari")
        }
        val jdbcDrivers = ZipFile(jarFile).use { zip ->
            val entry = zip.getEntry("META-INF/services/java.sql.Driver")
                ?: throw GradleException("META-INF/services/java.sql.Driver is missing from the shaded jar")
            zip.getInputStream(entry).bufferedReader().readText()
        }
        val driverLines = jdbcDrivers.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val requiredDrivers = listOf("org.sqlite.JDBC", "clib.com.mysql.cj.jdbc.Driver")
        val missingDrivers = requiredDrivers.filterNot { driverLines.contains(it) }
        if (missingDrivers.isNotEmpty()) {
            problems.add("JDBC service file is missing drivers:\n" + missingDrivers.joinToString("\n") { "  $it" })
        }
        if (driverLines.contains("com.mysql.cj.jdbc.Driver")) {
            problems.add("MySQL JDBC driver was not relocated in META-INF/services/java.sql.Driver")
        }
        val pluginYml = ZipFile(jarFile).use { zip ->
            val entry = zip.getEntry("plugin.yml") ?: throw GradleException("plugin.yml is missing from the shaded jar")
            zip.getInputStream(entry).bufferedReader().readText()
        }
        val requiredLibraries = listOf(
            "ch.ethz.globis.phtree:phtree:2.8.2",
            "org.joml:joml:1.10.9",
            "it.unimi.dsi:fastutil:8.5.16",
            "team.unnamed:mocha:3.0.0",
        )
        val missingLibraries = requiredLibraries.filterNot { pluginYml.contains(it) }
        if (missingLibraries.isNotEmpty()) {
            problems.add("plugin.yml is missing Paper libraries:\n" + missingLibraries.joinToString("\n") { "  $it" })
        }
        if (problems.isNotEmpty()) {
            throw GradleException(problems.joinToString("\n"))
        }
        logger.lifecycle("Verified shaded jar ${jarFile.name} (${jarFile.length()} bytes)")
    }
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

tasks.check {
    dependsOn(verifyShadedJar)
}

tasks.build {
    dependsOn(tasks.shadowJar)
    dependsOn(verifyShadedJar)
}

tasks.named("shadowJar") {
    dependsOn(":main:jar", ":v26_3_R1:jar", ":v26_4_R1:jar")
}
