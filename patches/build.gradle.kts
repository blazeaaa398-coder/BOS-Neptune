import neptune.BundleMetadata
import neptune.D8
import neptune.MppBundle

plugins {
    id("neptune.kotlin")
}

val bundleVersion = providers.gradleProperty("version")
val tag = providers.gradleProperty("releaseTag")
val asset = providers.gradleProperty("releaseAsset")
val root = rootProject.layout.projectDirectory
val resourceDir = layout.projectDirectory.dir("src/main/resources")

// tests/native: definition checks for the five privacy patches (no feature runtime exists in this fork).
val nativeTest = sourceSets.create("nativeTest") {
    kotlin.srcDir(root.dir("tests/native"))
}
kotlin.target.compilations.named("nativeTest") { associateWith(kotlin.target.compilations.getByName("main")) }

val r8 = configurations.create("r8") { isCanBeConsumed = false; isTransitive = false }

dependencies {
    implementation(libs.morphe.api)
    implementation(libs.gson)
    r8(libs.r8)
}

val privacyTest = tasks.register<JavaExec>("privacyTest") {
    description = "Checks every privacy stub target definition and the patch dependency graph."
    group = "verification"
    classpath = nativeTest.runtimeClasspath
    mainClass = "app.venus.patches.PrivacyTestKt"
    // It reads scripts/hbc/ops.txt.
    workingDir = root.asFile
    maxHeapSize = "1g"
}

tasks.named("check") { dependsOn(privacyTest) }

val patchesDex = tasks.register<D8>("dex") {
    description = "Dexes the patches for Morphe Manager, which runs them on the phone."
    this.r8.from(configurations.named("r8"))
    program.from(tasks.named("jar"))
    classpathJars.from(configurations.named("runtimeClasspath"))
    outputDir = layout.buildDirectory.dir("dex")
}

val mpp = tasks.register<MppBundle>("mpp") {
    description = "Builds the .mpp Morphe Manager installs."
    group = "build"
    manifest = bundleVersion.map {
        listOf("Manifest-Version: 1.0", "Name: BOS Discord Privacy Patches",
            "Description: Privacy-only Discord patches for Morphe: analytics, crash reporting, telemetry, " +
                "advertising identifiers and install attribution off, plus optional side-by-side branding. " +
                "No feature patches.",
            "Version: $it", "Patcher-Version: 1.15.0",
            "Source: https://github.com/blazeaaa398-coder/BOS-Neptune",
            "Author: BOS fork of Neptune Patches by skmedix, VenusIsJaded", "License: GPL-3.0")
    }
    classes.from(sourceSets.main.map { it.output.classesDirs })
    resources = resourceDir
    dex = patchesDex.flatMap { it.outputDir }
    bundle = layout.buildDirectory.zip(asset) { dir, name -> dir.file("libs/$name") }
    checksums = layout.buildDirectory.file("libs/SHA256SUMS")
}

val patchesList = tasks.register<JavaExec>("patchesList") {
    description = "Writes patches-list.json from the patches in the built .mpp."
    group = "build"
    val bundle = mpp.flatMap { it.bundle }
    inputs.file(bundle)
    outputs.file(root.file("patches-list.json"))
    classpath(bundle, configurations.named("runtimeClasspath"))
    mainClass = "util.PatchListGeneratorKt"
    workingDir = projectDir
    argumentProviders.add(CommandLineArgumentProvider { listOf(bundle.get().asFile.path) })
}

tasks.named("assemble") { dependsOn(mpp, patchesList) }

tasks.register<BundleMetadata>("bundleMetadata") {
    description = "Writes patches-bundle.json for a release."
    group = "build"
    version = bundleVersion
    releaseTag = tag
    releaseAsset = asset
    releaseNotes = root.file("scripts/release_notes.py")
    output = root.file("patches-bundle.json")
}
