package app.venus.patches

import app.neptune.patches.DiscordBuild
import com.android.tools.smali.dexlib2.Opcode
import app.morphe.patcher.patch.Patch
import java.io.File

/** Definition checks only. Never runs Patcher or writes an APK. BOS privacy-only subset: no feature patches exist to check. */

fun main(args: Array<String>) {
    val groups = listOf(DiscordBuild.analytics, DiscordBuild.telemetry, DiscordBuild.crash)
    val natives = NativePrivacy.crash + NativePrivacy.telemetry + NativePrivacy.attribution + NativePrivacy.advertising
    check(natives.size == 104 && natives.distinct().size == natives.size)
    check(groups.flatten().size == 101 && groups.flatten().map { it.offset }.distinct().size == 101)
    check(HbcPrivacy.resolvedPromise.last() == 6.toByte())
    // Cross-check every opcode constant against scripts/hbc/ops.txt (Hermes 250829098 BytecodeList.def)
    // so an opcode number typo like LoadParam=52 (DivN) instead of 137 can never pass build validation.
    val opsTable = File("scripts/hbc/ops.txt").readLines().associate { line ->
        val parts = line.trim().split(Regex("\\s+"))
        parts[1] to Pair(parts[0].toInt(), parts.drop(2))
    }
    val expectedOps = mapOf(
        HbcPrivacy.OP_NEW_OBJECT to "NewObject",
        HbcPrivacy.OP_GET_GLOBAL to "GetGlobalObject",
        HbcPrivacy.OP_GET_BY_ID to "GetById",
        HbcPrivacy.OP_TRY_GET_BY_ID to "TryGetById",
        HbcPrivacy.OP_CALL1 to "Call1",
        HbcPrivacy.OP_CALL2 to "Call2",
        HbcPrivacy.OP_RET to "Ret",
        HbcPrivacy.OP_LOAD_PARAM to "LoadParam",
        HbcPrivacy.OP_LOAD_CONST_STRING to "LoadConstString",
        HbcPrivacy.OP_LOAD_UNDEFINED to "LoadConstUndefined",
        HbcPrivacy.OP_LOAD_FALSE to "LoadConstFalse",
    )
    for ((code, name) in expectedOps) {
        check(opsTable[name]?.first == code) { "HBC98 opcode mismatch for $name: got $code, expected ${opsTable[name]?.first}" }
    }
    // Every stub must decode into whole HBC98 instructions (1.3.6 used NewFastArray by mistake and misdecoded).
    fun hbcLength(op: Int) = when (op) {
        HbcPrivacy.OP_GET_GLOBAL, HbcPrivacy.OP_NEW_OBJECT, HbcPrivacy.OP_RET, HbcPrivacy.OP_LOAD_UNDEFINED, HbcPrivacy.OP_LOAD_FALSE -> 2
        HbcPrivacy.OP_LOAD_PARAM -> 3
        HbcPrivacy.OP_CALL1, HbcPrivacy.OP_LOAD_CONST_STRING -> 4; HbcPrivacy.OP_CALL2 -> 5; HbcPrivacy.OP_GET_BY_ID, HbcPrivacy.OP_TRY_GET_BY_ID -> 6
        else -> error("Unexpected opcode $op in privacy stub")
    }
    for (stub in listOf(HbcPrivacy.resolvedPromise, HbcPrivacy.resolvedEmptyObject, HbcPrivacy.returnUndefined,
        HbcPrivacy.returnFalse, HbcPrivacy.returnEmptyObject, HbcPrivacy.returnEmptyString, HbcPrivacy.callParam2)) {
        var pc = 0; var last = -1
        while (pc < stub.size) { last = stub[pc].toInt() and 255; pc += hbcLength(last) }
        check(pc == stub.size && last == HbcPrivacy.OP_RET) { "Privacy stub does not decode to whole instructions" }
    }
    check(HbcPrivacy.resolvedEmptyObject.size == 23 && HbcPrivacy.resolvedEmptyObject[14].toInt() == HbcPrivacy.OP_NEW_OBJECT)
    check(HbcPrivacy.returnUndefined.contentEquals(byteArrayOf(147.toByte(), 6, 118, 6)))
    val privacy = listOf(disableAnalytics, disableCrashReporting, disableTelemetry, disableAttribution, disableAdvertisingIdentifiers)
    fun graph(selected: List<Patch<*>>): List<Patch<*>> {
        val visited = linkedSetOf<Patch<*>>()
        val active = mutableSetOf<Patch<*>>()
        fun visit(patch: Patch<*>) {
            if (patch in visited) return
            check(active.add(patch)) { "Dependency cycle" }
            patch.dependencies.forEach { visit(it) }
            active.remove(patch)
            visited.add(patch)
        }
        selected.forEach { visit(it) }
        return visited.toList()
    }
    for (selection in 0..31) {
        val selected = privacy.filterIndexed { i, _ -> selection and (1 shl i) != 0 }
        val ordered = graph(selected)
        val needsLoader = selected.any { it in privacy.take(3) }
        check(ordered.count { it === packagedDiscordBundle } == if (needsLoader) 1 else 0)
        // Any selection gets the passkey hint, exactly once.
        check(ordered.count { it === passkeyErrorHint } == if (selected.isNotEmpty()) 1 else 0)
        check(ordered.count { it === discordBundleGuard } == if (selected.isNotEmpty()) 1 else 0)
        for ((i, patch) in ordered.withIndex()) check(patch.dependencies.all { ordered.indexOf(it) < i })
    }
    check(privacy.all { it.default && it.options.values.isEmpty() })
    check(customBranding.default == false)
    println("PASS: privacy target/stub definitions and dependency graph (BOS privacy-only subset)")
}
