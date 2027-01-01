package com.chevstrap.rbx.ui.views.settings.pages

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.toColorInt
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.integrations.MacroAccessibilityService
import com.chevstrap.rbx.models.persistable.MacroActionType
import com.chevstrap.rbx.models.persistable.MacroDefinition
import com.chevstrap.rbx.models.persistable.MacroStep
import com.chevstrap.rbx.ui.components.FluentTheme
import com.chevstrap.rbx.ui.views.customDialogs.FluentDialog
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class MacroManagerActivity : AppCompatActivity() {
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.macro_manager_title)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(24)); setBackgroundColor(FluentTheme.BACKGROUND.toColorInt()) }
        setContentView(ScrollView(this).apply { addView(content) })
        render()
    }

    private fun render() {
        content.removeAllViews()
        content.addView(label(getString(R.string.macro_accessibility_help)))
        content.addView(button(getString(R.string.macro_create)) { createMacro() })
        content.addView(button(getString(R.string.macro_create_clicker)) { createClicker() })
        content.addView(button(getString(R.string.macro_import_clipboard)) { importMacro() })
        content.addView(button(getString(R.string.macro_stop)) { MacroAccessibilityService.stop(); toast("Stopped") })
        content.addView(label(getString(R.string.macro_saved)))
        if (App.config.data.macros.isEmpty()) content.addView(label(getString(R.string.macro_empty)))
        App.config.data.macros.forEach { macro ->
            content.addView(button("${macro.name} · ${macro.steps.size} steps · ${repeatLabel(macro.repeatCount)}") { showMacro(macro) })
        }
    }

    private fun createMacro() {
        FluentDialog.showInput(this, getString(R.string.macro_new_title), getString(R.string.macro_name_hint), getString(R.string.macro_continue)) { raw ->
            val name = raw.trim().take(48)
            if (name.isBlank()) { toast("Enter a name"); return@showInput }
            editSteps(name, mutableListOf(), 1)
        }
    }

    private fun editSteps(name: String, steps: MutableList<MacroStep>, repeatCount: Int) {
        val items = listOf(
            FluentDialog.Item(getString(R.string.macro_add_tap), "Normalized coordinates from 0 to 1") {
                inputCoordinates("Tap coordinates", "x,y", "0.5,0.5") { values ->
                    if (values.size == 2) { steps.add(MacroStep(MacroActionType.TAP, values[0], values[1], durationMs = 80)); editSteps(name, steps, repeatCount) }
                    else toast("Enter x,y values from 0 to 1")
                }
            },
            FluentDialog.Item(getString(R.string.macro_add_swipe), "Start x,y, then end x,y") {
                inputCoordinates("Swipe coordinates", "x1,y1,x2,y2", "0.25,0.5,0.75,0.5") { values ->
                    if (values.size == 4) { steps.add(MacroStep(MacroActionType.SWIPE, values[0], values[1], values[2], values[3], 350)); editSteps(name, steps, repeatCount) }
                    else toast("Enter x1,y1,x2,y2 values from 0 to 1")
                }
            },
            FluentDialog.Item(getString(R.string.macro_add_delay), "Pause before the next step") {
                FluentDialog.showInput(this, "Delay", "Milliseconds", "Add", inputType = android.text.InputType.TYPE_CLASS_NUMBER) { raw ->
                    val ms = raw.toIntOrNull()?.coerceIn(0, 60_000) ?: return@showInput
                    steps.add(MacroStep(MacroActionType.DELAY, durationMs = ms))
                    editSteps(name, steps, repeatCount)
                }
            },
            FluentDialog.Item(getString(R.string.macro_set_repeat), "Current: ${repeatLabel(repeatCount)}") {
                FluentDialog.showInput(this, "Repeat count", "1–100 or -1 for repeat until stopped", "Save", initial = repeatCount.toString(), inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED) { raw ->
                    val count = raw.toIntOrNull()?.takeIf { it == -1 || it in 1..100 } ?: return@showInput
                    editSteps(name, steps, count)
                }
            },
            FluentDialog.Item(getString(R.string.macro_save), "${steps.size} step(s)") {
                if (steps.isEmpty()) {
                    toast("Add at least one step")
                    editSteps(name, steps, repeatCount)
                } else {
                    val macro = MacroDefinition(UUID.randomUUID().toString(), name, steps.toList(), repeatCount)
                    App.config.data.macros = App.config.data.macros + macro
                    App.saveConfigIfChanged()
                    render()
                }
            }
        )
        FluentDialog.showList(this, name, items, getString(android.R.string.cancel), subtitle = "Tap steps run in order. Swipe coordinates are normalized to the display.")
    }

    private fun inputCoordinates(title: String, hint: String, initial: String, callback: (List<Float>) -> Unit) {
        FluentDialog.showInput(this, title, hint, "Add", initial = initial) { raw ->
            val values = raw.split(',').mapNotNull { it.trim().toFloatOrNull()?.takeIf { value -> value in 0f..1f } }
            callback(values)
        }
    }

    private fun createClicker() {
        FluentDialog.showInput(this, getString(R.string.macro_create_clicker), "Clicks per second (1–10)", getString(R.string.macro_create), inputType = android.text.InputType.TYPE_CLASS_NUMBER) { raw ->
            val cps = raw.toIntOrNull()?.coerceIn(1, 10) ?: return@showInput
            val macro = MacroDefinition(
                UUID.randomUUID().toString(), "Clicker · $cps CPS",
                listOf(MacroStep(MacroActionType.TAP, 0.5f, 0.5f, durationMs = 50), MacroStep(MacroActionType.DELAY, durationMs = 1000 / cps)),
                repeatCount = -1
            )
            App.config.data.macros = App.config.data.macros + macro
            App.saveConfigIfChanged()
            render()
        }
    }

    private fun showMacro(macro: MacroDefinition) {
        FluentDialog.showList(this, macro.name, listOf(
            FluentDialog.Item(getString(R.string.macro_run), "Repeat: ${repeatLabel(macro.repeatCount)}") { runMacro(macro) },
            FluentDialog.Item(getString(R.string.macro_share_json)) { shareMacro(macro) },
            FluentDialog.Item(getString(R.string.macro_delete), icon = R.drawable.lucide_trash_2) {
                App.config.data.macros = App.config.data.macros.filterNot { it.id == macro.id }
                App.saveConfigIfChanged()
                render()
            }
        ), getString(android.R.string.cancel), subtitle = macro.steps.joinToString(" → ") { it.type.name.lowercase() })
    }

    private fun runMacro(macro: MacroDefinition) {
        if (!MacroAccessibilityService.isConnected()) {
            FluentDialog.showContent(this, "Enable macro runner", label("Enable Nullstrap macro runner in Android Accessibility settings. Gesture access is required for macros and screenshot capture."), "Open settings", secondaryText = "Cancel", onPrimary = {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                true
            })
            return
        }
        if (!MacroAccessibilityService.start(macro)) toast("A macro is already running or this macro has no steps.")
        else toast("Running ${macro.name}. Use Stop to cancel.")
    }

    private fun shareMacro(macro: MacroDefinition) {
        val json = Json.encodeToString(macro)
        val intent = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_TEXT, json)
        startActivity(Intent.createChooser(intent, "Share macro JSON"))
    }

    private fun importMacro() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val raw = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        val macro = runCatching { Json.decodeFromString<MacroDefinition>(raw) }.getOrNull()
        if (macro == null || macro.steps.isEmpty() || macro.steps.size > 100) { toast("Clipboard does not contain a valid macro."); return }
        App.config.data.macros = App.config.data.macros + macro.copy(id = UUID.randomUUID().toString(), repeatCount = macro.repeatCount.coerceIn(-1, 100))
        App.saveConfigIfChanged()
        render()
    }

    private fun repeatLabel(count: Int) = if (count == -1) "until stopped" else "$count times"
    private fun label(text: String) = TextView(this).apply { this.text = text; textSize = 14f; setTextColor(FluentTheme.TEXT.toColorInt()); setPadding(0, dp(8), 0, dp(8)) }
    private fun button(text: String, action: () -> Unit) = Button(this).apply { this.text = text; setOnClickListener { action() } }
    private fun toast(message: String) = android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
