package app.venus.patches

import app.neptune.patches.DiscordBuild
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.string
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.rawResourcePatch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.PatchBuilder
import com.android.tools.smali.dexlib2.AccessFlags

// BOS privacy-only fork of Neptune Patches v1.22.3 (GPL-3.0): only the five privacy
// patches and Custom branding remain. Every feature patch, the bootstrap.js runtime,
// the extensions and the settings UI were removed from the source, not disabled.
// This file keeps only what the privacy patches depend on: the Discord compatibility
// pin, the original-bundle guard and the packaged-bundle pin.

internal val discord = Compatibility(
    packageName = "com.discord",
    name = "Discord",
    apkFileType = ApkFileType.APKM,
    appIconColor = 0x5865F2,
    targets = listOf(AppTarget(
        version = DiscordBuild.VERSION,
        versionCode = DiscordBuild.VERSION_CODE,
        minSdk = 26
    ))
)

/** Section headings in Morphe's patch list. */
internal const val PRIVACY = "Privacy"

/** Groups a patch under a heading in Morphe. A patcher without categories just shows a flat list. */
internal fun PatchBuilder<*>.section(name: String) {
    try { category(name) } catch (_: LinkageError) { }
}

internal val discordBundleGuard = rawResourcePatch {
    execute {
        HbcPrivacy.verifyOriginal(get("assets/index.android.bundle"))
        checkNativeLibraries(this)
    }
}

/** Every Discord build ships this in lib/<abi>/; an ABI without it can't start React Native. */
private const val NATIVE_PROBE = "/libreactnative.so"

/**
 * Stops patching a Discord that can't start on this phone, instead of installing one that crashes instantly.
 *
 * APKPure's XAPK and Uptodown's bundle carry the same base.apk as APKMirror's APKM, but only the splits for the phone
 * they were fetched for, often just `config.armeabi_v7a`. Discord's native code (libreactnative, libkv_storage,
 * liblibdiscore-rn-jsi-module…) lives only in those ABI splits, never in base.apk. So the merged APK Morphe patches
 * either has no `lib/` at all (Morphe Manager's "Optimize for device architecture" drops the 32-bit split on a 64-bit
 * phone) or none for the phone's own ABI. Android then installs it with no native libraries (`primaryCpuAbi=null`), and
 * Discord dies before drawing anything with `UnsatisfiedLinkError: dlopen failed: library "libkv_storage.so" not found`.
 * That's what the S23 Ultra in #158 and the Tab A7 in #147 logged. APKMirror's APKM has all four ABIs, so it never
 * hit this.
 *
 * Reads only the archive's entry names (no extraction). Where the phone's ABIs can't be read ([deviceAbis]; always on
 * a computer), only an APK with no Discord native code at all is refused. A patcher too old to list entries skips the
 * check.
 */
private fun checkNativeLibraries(context: app.morphe.patcher.patch.ResourcePatchContext) {
    val entries = try {
        context.listApkEntries("lib/")
    } catch (_: LinkageError) {
        return
    }
    val shipped = nativeAbis(entries)
    val problem = nativeLibraryProblem(shipped, deviceAbis()) ?: return
    throw PatchException("BOS Discord privacy patches: $problem")
}

/** The ABIs whose `lib/<abi>/` folder has Discord's React Native library, in archive order. */
internal fun nativeAbis(entries: Collection<String>): List<String> {
    val abis = LinkedHashSet<String>()
    for (name in entries) {
        if (!name.startsWith("lib/") || !name.endsWith(NATIVE_PROBE)) continue
        val abi = name.substring(4, name.length - NATIVE_PROBE.length)
        if (abi.isNotEmpty() && '/' !in abi) abis += abi
    }
    return abis.toList()
}

/**
 * Why a Discord APK with native code for [shipped] ABIs can't run on a phone that supports [device] ABIs (null when
 * unknown, as on a computer), or null when it can.
 */
internal fun nativeLibraryProblem(shipped: List<String>, device: List<String>?): String? {
    val apkm = "Use the full Discord ${DiscordBuild.VERSION} APKM from APKMirror, which has all 4 architectures. APKPure and " +
        "Uptodown files only carry the parts for one kind of phone."
    if (shipped.isEmpty()) return "This Discord file has none of Discord's native libraries, so it would crash as " +
        "soon as it opens. $apkm If you must use one, turn off \"Optimize for device architecture\" in Morphe's " +
        "settings and patch again."
    if (device == null || device.isEmpty() || shipped.any { it in device }) return null
    return "This Discord file only has native libraries for ${shipped.joinToString()}, but this phone only runs " +
        "${device.joinToString()}, so Discord can't run from it. $apkm"
}

private val log = java.util.logging.Logger.getLogger("BOSDiscord")

/**
 * The ABIs this phone runs, most preferred first (what `Build.SUPPORTED_ABIS` holds), or null off a phone, as with
 * Morphe CLI on a computer.
 *
 * Morphe Manager patches in a HotSpot JVM it embeds, not in Android's runtime, so `android.os.Build` doesn't exist
 * there: reading only that saw every phone as a computer, and a 32-bit-only file passed on a 64-bit-only phone. The
 * list Build reads, `ro.product.cpu.abilist`, comes from the partitions' build.prop files, which any app can read, so
 * those are read next, then `getprop`. Anything unreadable gives null, which only refuses a file with no native code.
 */
internal fun deviceAbis(): List<String>? {
    buildSupportedAbis()?.let { log.info("BOS Discord: phone ABIs from Build: ${it.joinToString()}"); return it }
    if (System.getenv("ANDROID_ROOT") == null && !java.io.File("/system/build.prop").isFile) return null
    abisFromBuildProps(BUILD_PROPS.mapNotNull(::readOrNull))?.let {
        log.info("BOS Discord: phone ABIs from build.prop: ${it.joinToString()}"); return it
    }
    getpropAbis()?.let { log.info("BOS Discord: phone ABIs from getprop: ${it.joinToString()}"); return it }
    linkerAbis()?.let { log.info("BOS Discord: phone ABIs from its linkers: ${it.joinToString()}"); return it }
    log.warning("BOS Discord: couldn't read this phone's ABIs; only checking that Discord's native libraries are there")
    return null
}

/** Read reflectively: patches build without Android, and Morphe Manager's JVM doesn't have it. */
private fun buildSupportedAbis(): List<String>? = try {
    (Class.forName("android.os.Build").getField("SUPPORTED_ABIS").get(null) as? Array<*>)
        ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }?.takeIf { it.isNotEmpty() }
} catch (_: Throwable) {
    null
}

/** In the order init loads them, so a later file wins like it does on the phone. */
private val BUILD_PROPS = listOf(
    "/system/build.prop", "/system/system/build.prop", "/system_ext/etc/build.prop", "/vendor/build.prop",
    "/vendor/default.prop", "/odm/etc/build.prop", "/vendor/odm/etc/build.prop", "/product/etc/build.prop"
)

private fun readOrNull(path: String): String? = try {
    java.io.File(path).takeIf { it.isFile && it.length() < 4L * 1024 * 1024 }?.readText()
} catch (_: Throwable) {
    null
}

/**
 * `ro.product.cpu.abilist` as init builds it from [texts] (build.prop contents): the property itself when a file sets
 * it, otherwise the first partition in Android's default `ro.product.property_source_order` that sets
 * `ro.<partition>.product.cpu.abilist64`/`abilist32` (64-bit first) or `ro.<partition>.product.cpu.abilist`.
 */
internal fun abisFromBuildProps(texts: List<String>): List<String>? {
    val props = HashMap<String, String>()
    for (text in texts) for (raw in text.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#")) continue
        val eq = line.indexOf('=')
        if (eq > 0) props[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
    }
    fun list(key: String) = props[key]?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)
    list("ro.product.cpu.abilist")?.takeIf { it.isNotEmpty() }?.let { return it }
    for (source in listOf("product", "odm", "vendor", "system_ext", "system")) {
        val bits64 = list("ro.$source.product.cpu.abilist64")
        val bits32 = list("ro.$source.product.cpu.abilist32")
        if (bits64 != null || bits32 != null) (bits64.orEmpty() + bits32.orEmpty()).takeIf { it.isNotEmpty() }?.let { return it }
        list("ro.$source.product.cpu.abilist")?.takeIf { it.isNotEmpty() }?.let { return it }
    }
    return null
}

/**
 * Last resort on ARM: a phone runs 32-bit code only if it has the 32-bit linker, which 64-bit-only phones (Galaxy S25,
 * Pixel 7 and later) don't ship. Null when the JVM isn't 64-bit ARM, where this can't tell.
 */
private fun linkerAbis(): List<String>? {
    if (System.getProperty("os.arch") != "aarch64" || !java.io.File("/system/bin/linker64").exists()) return null
    return if (java.io.File("/system/bin/linker").exists()) listOf("arm64-v8a", "armeabi-v7a", "armeabi") else listOf("arm64-v8a")
}

/** Next to last: the property itself. The embedded JVM may be unable to start processes, so any failure is null. */
private fun getpropAbis(): List<String>? = try {
    val process = ProcessBuilder("/system/bin/getprop", "ro.product.cpu.abilist").redirectErrorStream(true).start()
    try {
        if (!process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) null
        else process.inputStream.bufferedReader().readText().split(',').map(String::trim).filter(String::isNotEmpty)
            .takeIf { it.isNotEmpty() }
    } finally {
        process.destroy()
    }
} catch (_: Throwable) {
    null
}

internal val packagedDiscordBundle = bytecodePatch {
    dependsOn(discordBundleGuard)
    execute {
        pinPackagedDiscordBundle(named(
            definingClass = BUNDLE_UPDATER,
            name = "getBundle",
            returnType = "Lcom/discord/bundle_updater/BundleUpdater\$OtaBundle;",
            parameters = listOf()
        ).method)
        skipLaunchOtaChecks(LaunchOtaCheck.method)
    }
}

internal const val BUNDLE_UPDATER = "Lcom/discord/bundle_updater/BundleUpdater;"
/** Instructions [skipLaunchOtaChecks] adds before Discord's own code, counting the nop its label lands on. */
internal const val OTA_GUARD_SIZE = 4

/**
 * BundleUpdater's update check, found by shape: R8 folds the instance method into its static default-arguments
 * wrapper and narrows the callback to one of its lambda classes, so neither its name nor its exact signature
 * lasts. It is the static method of BundleUpdater that takes (BundleUpdater, flags, callback, default mask)
 * and returns the check's Future.
 */
internal fun isLaunchOtaCheck(method: com.android.tools.smali.dexlib2.iface.Method): Boolean {
    val parameters = method.parameterTypes.map { it.toString() }
    return AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == "Ljava/util/concurrent/Future;" &&
        method.definingClass == Names.cls(BUNDLE_UPDATER) && parameters.size == 4 && parameters[0] == method.definingClass &&
        parameters[1] == "I" && parameters[2].startsWith("L") && parameters[3] == "I"
}

// No accessFlags filter: Morphe compares flags exactly, and [isLaunchOtaCheck] checks STATIC whatever else is set.
private object LaunchOtaCheck : Fingerprint(
    returnType = "Ljava/util/concurrent/Future;",
    custom = { method, _ -> isLaunchOtaCheck(method) }
)

/**
 * Discord checks for an over-the-air JS bundle every time an activity opens, and after a crash it blocks
 * the first screen until that check (and any download) finishes. The privacy stubs patch the packaged bundle
 * (see [pinPackagedDiscordBundle]), so those bundles were downloaded, unpacked and stored for nothing,
 * using network, disk and CPU while Discord starts. Launch checks pass no callback: they now return no
 * Future, which every caller already handles (Discord does the same while a check is running). A check
 * with a callback, such as the developer "check for update and reload" action, runs unchanged.
 * Static (updater, flags, callback, mask) with at least one local: p2 is the callback, v0 is free.
 */
internal fun skipLaunchOtaChecks(method: app.morphe.patcher.util.proxy.mutableTypes.MutableMethod) {
    val implementation = method.implementation ?: throw PatchException("OTA check has no code")
    if (!AccessFlags.STATIC.isSet(method.accessFlags) || method.definingClass != Names.cls(BUNDLE_UPDATER) ||
        method.parameterTypes.size != 4 || method.returnType != "Ljava/util/concurrent/Future;" ||
        implementation.registerCount - 4 < 1)
        throw PatchException("BundleUpdater's update check ABI changed")
    requireUnpatched(method, "venus-")
    method.addInstructions(0, """
        if-nez p2, :venus_ota_check
        const/4 v0, 0x0
        return-object v0
        :venus_ota_check
        nop
    """)
}

/**
 * Pins JS to the packaged bundle the privacy stubs were pinned against: BundleUpdater.getBundle answers that no
 * over-the-air bundle is installed, and every caller then loads assets://index.android.bundle (the loader,
 * the crash reporter's release name and the installed-commit lookup all handle that case).
 */
internal fun pinPackagedDiscordBundle(method: app.morphe.patcher.util.proxy.mutableTypes.MutableMethod) {
    if (method.parameterTypes.isNotEmpty() || method.returnType != Names.cls("Lcom/discord/bundle_updater/BundleUpdater\$OtaBundle;") ||
        (method.implementation?.registerCount ?: 0) < 1)
        throw PatchException("BundleUpdater.getBundle ABI changed")
    requireUnpatched(method, "venus-")
    method.addInstructions(0, """
        const/4 v0, 0x0
        return-object v0
    """)
}

/** Fails the patch, instead of freezing Discord, if another privacy-patch prefix already sits in this method. */
internal fun requireUnpatched(method: app.morphe.patcher.util.proxy.mutableTypes.MutableMethod, marker: String) {
    val strings = method.implementation?.instructions?.mapNotNull {
        ((it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference
            as? com.android.tools.smali.dexlib2.iface.reference.StringReference)?.string
    } ?: emptyList()
    val calls = method.implementation?.instructions?.mapNotNull {
        ((it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference
            as? com.android.tools.smali.dexlib2.iface.reference.MethodReference)?.definingClass
    } ?: emptyList()
    if (strings.any { it.startsWith(marker) } || calls.any { it.startsWith("Lapp/venus/") })
        throw PatchException("${method.definingClass}->${method.name} already has a BOS Discord privacy guard; each method may only get one")
}
