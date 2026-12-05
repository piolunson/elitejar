plugins {
    java
    application
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(8)
}

dependencies {
    implementation(project(":core"))
    implementation(project(":desktop-gui"))
    implementation("info.picocli:picocli:4.7.6")
}

application {
    mainClass.set("dev.elitejar.cli.Main")
}

val fatJar = tasks.register<Jar>("fatJar") {
    group = "build"
    description = "Jeden jar: CLI + GUI + zależności"
    archiveFileName.set("elitejar.jar")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes["Main-Class"] = "dev.elitejar.cli.Main"
    }
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get()
            .filter { it.name.endsWith(".jar") }
            .map { zipTree(it) }
    })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
}

tasks.named("build") {
    dependsOn(fatJar)
}
