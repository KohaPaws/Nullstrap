package com.chevstrap.rbx.utility

import com.chevstrap.rbx.App
import org.json.JSONObject
import java.util.UUID

object FlagTweaks {

    private const val FLAGS_PATH = "/data/local/tmp/ClientAppSettings.json"
    private const val BACKUP_PATH = "/data/local/tmp/flagtweaks_refresh_backup"
    private const val UNDO_FLAGS_PATH = "/data/local/tmp/nullstrap_fflags_undo.json"
    private const val UNDO_META_PATH = "/data/local/tmp/nullstrap_fflags_undo.meta"
    private const val UNDO_REFRESH_PATH = "/data/local/tmp/nullstrap_fflags_undo.refresh"
    private const val UNDO_TOKEN_PATH = "/data/local/tmp/nullstrap_fflags_undo.token"
    private const val FPS_PROP = "debug.graphics.game_default_frame_rate.disabled"
    private val robloxPackage: String get() = com.chevstrap.rbx.appDirectories.RobloxClientData().executablePackage
    private const val TIMEOUT_MS = 20_000L

    data class Tweaks(
        val fps: Boolean,
        val fpsCounter: Boolean,
        val sky: Boolean,
        val grass: Boolean,
        val shadows: Boolean,
        val textures: Boolean
    ) {
        val selectedCount: Int
            get() = listOf(fps, fpsCounter, sky, grass, shadows, textures).count { it }
    }

    data class ShellResult(
        val success: Boolean,
        val output: String
    )

    enum class Mode {
        NATIVE_ROOT,
        SHIZUKU,
        NONE
    }

    @Volatile
    private var cachedMode: Mode? = null

    fun currentTweaks(): Tweaks {
        val data = App.config.data
        return Tweaks(
            fps = data.flagTweakFps,
            fpsCounter = data.flagTweakFpsCounter,
            sky = data.flagTweakSky,
            grass = data.flagTweakGrass,
            shadows = data.flagTweakShadows,
            textures = data.flagTweakTextures
        )
    }

    fun resetTweaks() {
        val data = App.config.data
        data.flagTweakFps = false
        data.flagTweakFpsCounter = false
        data.flagTweakSky = false
        data.flagTweakGrass = false
        data.flagTweakShadows = false
        data.flagTweakTextures = false
        data.performanceMode = "custom"
        data.fpsUnlockCap = "244"
        App.saveConfigIfChanged()
    }

    fun hasNativeRoot(): Boolean {
        return App.config.data.useRootAccess && PrivilegeStatus.suGranted()
    }

    fun hasShizuku(): Boolean = PrivilegedShell.isGranted()

    fun mode(): Mode = cachedMode ?: Mode.NONE

    fun refreshMode(): Mode {
        val detected = when {
            hasNativeRoot() -> Mode.NATIVE_ROOT
            hasShizuku() -> Mode.SHIZUKU
            else -> Mode.NONE
        }
        cachedMode = detected
        return detected
    }

    fun requestShizuku(): Boolean {
        PrivilegedShell.requestPermission()
        return hasShizuku()
    }

    fun apply(
        tweaks: Tweaks,
        customFlags: Map<String, String>,
        targetFps: String = App.config.data.fpsUnlockCap
    ): ShellResult {
        val invalidNames = customFlags.keys.filterNot { com.chevstrap.rbx.utility.fflags.FastFlagValidator.isWellFormedName(it.trim()) }
        if (invalidNames.isNotEmpty()) return ShellResult(false, "Malformed FastFlag names: ${invalidNames.joinToString()}")
        val json = buildFlags(tweaks, customFlags, targetFps)
        val undoToken = UUID.randomUUID().toString()

        val script = StringBuilder()
        script.append("set -e\n")
        script.append(snapshotUndoScript(undoToken))
        if (json.length() == 0) {
            script.append("rm -f $FLAGS_PATH $FLAGS_PATH.new\n")
        } else {
            script.append("cat > $FLAGS_PATH.new <<'CHEVSTRAP_FFLAGS_END'\n")
            script.append(json.toString(2))
            script.append("\nCHEVSTRAP_FFLAGS_END\n")
            script.append("mv -f $FLAGS_PATH.new $FLAGS_PATH\n")
            script.append("chmod 0644 $FLAGS_PATH\n")
        }
        script.append("if ! am force-stop $robloxPackage >/dev/null 2>&1; then echo 'Flags were applied, but Roblox could not be force-stopped.'; exit 1; fi\n")
        script.append(if (tweaks.fps) fpsOnScript() else fpsOffScript())
        script.append("echo 'Flags applied.'\n")
        val result = runShell(script.toString())
        if (result.success) return result
        val rollback = undoLastApply(undoToken)
        return if (rollback.success) result else ShellResult(false, result.output + "\nAutomatic rollback also failed: " + rollback.output)
    }

    fun expectedFlags(tweaks: Tweaks, customFlags: Map<String, String>, targetFps: String = App.config.data.fpsUnlockCap): Map<String, String> {
        val json = buildFlags(tweaks, customFlags, targetFps)
        return json.keys().asSequence().associateWith { name -> json.opt(name)?.toString().orEmpty() }
    }

    fun verifyApplied(tweaks: Tweaks, customFlags: Map<String, String>, targetFps: String = App.config.data.fpsUnlockCap): ShellResult {
        val expected = expectedFlags(tweaks, customFlags, targetFps)
        val result = readFlags()
        if (!result.success) return result
        val actual = try { JSONObject(result.output) } catch (e: Exception) {
            return ShellResult(false, "Could not parse the on-device flag file: ${e.message.orEmpty()}")
        }
        val mismatches = expected.mapNotNull { (name, value) ->
            val found = actual.opt(name)?.toString()
            if (found == value) null else "$name: expected $value, found ${found ?: "missing"}"
        }
        val unexpected = actual.keys().asSequence().filterNot { it in expected }.toList()
        return if (mismatches.isEmpty() && unexpected.isEmpty()) {
            ShellResult(true, "Verified all ${expected.size} applied FastFlags.")
        } else {
            val lines = buildList {
                add("Flag verification found differences.")
                addAll(mismatches)
                unexpected.forEach { add("Unexpected flag: $it") }
            }
            ShellResult(false, lines.joinToString("\n"))
        }
    }

    fun undoLastApply(expectedToken: String? = null): ShellResult {
        val tokenCheck = expectedToken?.let { "if [ \"\$(cat $UNDO_TOKEN_PATH 2>/dev/null)\" != '$it' ]; then echo 'This undo snapshot belongs to a different apply.'; exit 3; fi\n" }.orEmpty()
        val script = """
            set -e
            if [ ! -f $UNDO_META_PATH ]; then echo 'No previous FFlag apply is available to undo.'; exit 2; fi
            $tokenCheck
            flag_state=`sed -n '1p' $UNDO_META_PATH`
            previous_prop=`sed -n '2p' $UNDO_META_PATH`
            previous_peak=`sed -n '3p' $UNDO_META_PATH`
            previous_min=`sed -n '4p' $UNDO_META_PATH`
            refresh_state=`sed -n '5p' $UNDO_META_PATH`
            if [ "${'$'}flag_state" = present ]; then cp -f $UNDO_FLAGS_PATH $FLAGS_PATH; chmod 0644 $FLAGS_PATH; else rm -f $FLAGS_PATH $FLAGS_PATH.new; fi
            if [ -n "${'$'}previous_prop" ]; then setprop $FPS_PROP "${'$'}previous_prop"; else setprop $FPS_PROP false; fi
            if [ "${'$'}previous_peak" = null ]; then settings delete system peak_refresh_rate; else settings put system peak_refresh_rate "${'$'}previous_peak"; fi
            if [ "${'$'}previous_min" = null ]; then settings delete system min_refresh_rate; else settings put system min_refresh_rate "${'$'}previous_min"; fi
            if [ "${'$'}refresh_state" = present ]; then cp -f $UNDO_REFRESH_PATH $BACKUP_PATH; else rm -f $BACKUP_PATH; fi
            rm -f $UNDO_FLAGS_PATH $UNDO_META_PATH $UNDO_REFRESH_PATH $UNDO_TOKEN_PATH
            am force-stop $robloxPackage >/dev/null 2>&1 || true
            echo 'Restored the previous FFlag file and frame-pacing settings.'
        """.trimIndent() + "\n"
        return runShell(script)
    }

    private fun buildFlags(tweaks: Tweaks, customFlags: Map<String, String>, targetFps: String): JSONObject {
        val json = JSONObject()

        if (tweaks.fps) {
            json.put("DFIntTaskSchedulerTargetFps", PerformanceLaunchProfiles.targetFps(targetFps))
            json.put("FFlagEnableAndroidVsync", false)
            json.put("FFlagTaskSchedulerLimitTargetFpsTo2402", false)
        }
        if (tweaks.fpsCounter) {
            json.put("FFlagDebugDisplayFPS", true)
        }
        if (tweaks.sky) {
            json.put("FFlagDebugSkyGray", true)
        }
        if (tweaks.grass) {
            json.put("FIntFRMMinGrassDistance", 0)
            json.put("FIntFRMMaxGrassDistance", 0)
        }
        if (tweaks.shadows) {
            json.put("DFFlagDebugPauseVoxelizer", true)
        }
        if (tweaks.textures) {
            json.put("DFFlagTextureQualityOverrideEnabled", true)
            json.put("DFIntTextureQualityOverride", 0)
        }

        // Explicit user flags are applied last so they can override a built-in tweak.
        customFlags.forEach { (name, value) ->
            if (name.isNotBlank()) json.put(name.trim(), parseValue(value))
        }

        return json
    }

    private fun snapshotUndoScript(token: String): String = """
        if [ ! -f $UNDO_TOKEN_PATH ] || [ "${'$'}(cat $UNDO_TOKEN_PATH)" != '$token' ]; then
            if [ -f $FLAGS_PATH ]; then cp -f $FLAGS_PATH $UNDO_FLAGS_PATH; echo present > $UNDO_META_PATH; else rm -f $UNDO_FLAGS_PATH; echo absent > $UNDO_META_PATH; fi
            printf '%s\n%s\n%s\n' "${'$'}(getprop $FPS_PROP)" "${'$'}(settings get system peak_refresh_rate)" "${'$'}(settings get system min_refresh_rate)" >> $UNDO_META_PATH
            if [ -f $BACKUP_PATH ]; then cp -f $BACKUP_PATH $UNDO_REFRESH_PATH; echo present >> $UNDO_META_PATH; else rm -f $UNDO_REFRESH_PATH; echo absent >> $UNDO_META_PATH; fi
            echo '$token' > $UNDO_TOKEN_PATH
        fi
    """.trimIndent() + "\n"

    fun readFlags(): ShellResult = runShell("if [ -f $FLAGS_PATH ]; then cat $FLAGS_PATH; else echo '{}'; fi")

    fun view(): ShellResult {
        return runShell(
            "echo '== flags file =='; " +
                "if [ -f $FLAGS_PATH ]; then cat $FLAGS_PATH; else echo '(no flags file)'; fi; " +
                "echo; echo '== fps =='; " +
                "echo fps_prop=$(getprop $FPS_PROP); " +
                "echo peak=$(settings get system peak_refresh_rate) " +
                "min=$(settings get system min_refresh_rate)"
        )
    }

    fun remove(): ShellResult {
        val undoToken = UUID.randomUUID().toString()
        val script = StringBuilder()
        script.append("set -e\n")
        script.append(snapshotUndoScript(undoToken))
        script.append("rm -f $FLAGS_PATH $FLAGS_PATH.new\n")
        script.append("if ! am force-stop $robloxPackage >/dev/null 2>&1; then echo 'Flags were removed, but Roblox could not be force-stopped.'; exit 1; fi\n")
        script.append(fpsOffScript())
        script.append("echo 'All applied flags removed.'\n")
        val result = runShell(script.toString())
        if (result.success) return result
        val rollback = undoLastApply(undoToken)
        return if (rollback.success) result else ShellResult(false, result.output + "\nAutomatic rollback also failed: " + rollback.output)
    }

    private fun parseValue(value: String): Any {
        val trimmed = value.trim()
        return when {
            trimmed.equals("true", ignoreCase = true) -> true
            trimmed.equals("false", ignoreCase = true) -> false
            trimmed.matches(Regex("-?\\d+")) -> trimmed.toLongOrNull() ?: trimmed
            trimmed.matches(Regex("-?\\d*\\.\\d+")) -> trimmed.toDoubleOrNull() ?: trimmed
            else -> trimmed
        }
    }

    private fun fpsOnScript(): String = "setprop $FPS_PROP true\n"

    private fun fpsOffScript(): String {
        return "if [ -e $BACKUP_PATH ]; then\n" +
            "set -- $(cat $BACKUP_PATH)\n" +
            "if [ \"\$1\" = null ]; then settings delete system peak_refresh_rate; " +
            "else settings put system peak_refresh_rate \"\$1\"; fi\n" +
            "if [ \"\$2\" = null ]; then settings delete system min_refresh_rate; " +
            "else settings put system min_refresh_rate \"\$2\"; fi\n" +
            "rm -f $BACKUP_PATH\n" +
            "fi\n" +
            "setprop $FPS_PROP false\n"
    }

    private fun runShell(command: String): ShellResult {
        val failures = ArrayList<String>()

        if (App.config.data.useRootAccess && mode() == Mode.NATIVE_ROOT) {
            try {
                val result = RootShell.execAsNativeRoot(command, TIMEOUT_MS)
                if (result.exitCode == 0) {
                    return ShellResult(true, result.stdout.ifBlank { result.stderr })
                }
                failures.add("native root (${result.exitCode}): ${result.stderr.ifBlank { result.stdout }.trim()}")
            } catch (e: Exception) {
                failures.add("native root: ${e.message.orEmpty()}")
            }
        }

        if (PrivilegedShell.isGranted()) {
            try {
                val result = PrivilegedShell.execBytes(command, TIMEOUT_MS)
                if (result != null && result.exitCode == 0) {
                    val output = String(result.stdout, Charsets.UTF_8)
                    val error = String(result.stderr, Charsets.UTF_8)
                    return ShellResult(true, output.ifBlank { error })
                }
                if (result != null) {
                    failures.add("shizuku (${result.exitCode}): ${String(result.stderr, Charsets.UTF_8).ifBlank { String(result.stdout, Charsets.UTF_8) }.trim()}")
                }
            } catch (e: Exception) {
                failures.add("shizuku: ${e.message.orEmpty()}")
            }
        }

        return ShellResult(
            success = false,
            output = if (failures.isEmpty()) {
                "No privileged shell is available."
            } else {
                "No privileged shell succeeded.\n\n" + failures.joinToString("\n\n")
            }
        )
    }
}
