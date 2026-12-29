plugins {
    java
    id("com.gradleup.shadow") version "9.6.1"
}

group = "net.citizensnpcs"
version = "2.0.45-SNAPSHOT"

val citizensVersion = "2.0.45"
val buildNumber = providers.environmentVariable("BUILD_NUMBER").orElse("Unknown")

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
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
    manifest {
        attributes(
            "paperweight-mappings-namespace" to "mojang",
        )
    }
    relocate("net.byteflux.libby", "clib.net.byteflux.libby")
    dependencies {
        exclude(dependency("io.papermc.paper:paper-api:.*"))
    }
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

tasks.build {
    dependsOn(tasks.shadowJar)
}

tasks.named("shadowJar") {
    dependsOn(":main:jar", ":v26_3_R1:jar", ":v26_4_R1:jar")
}
