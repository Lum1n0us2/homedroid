package dev.homedroid

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/**
 * Appearance sheet for the deck, a profile or a page. Every change is written to the in-memory deck
 * and reported through [changed] so the deck behind the sheet previews it live; nothing is saved
 * until the caller's primary action, and cancelling restores the original.
 */
@SuppressLint("SetTextI18n")
internal class MacroLookEditor(
    private val ui: MobileUi,
    private val model: JSONObject,
    private val profile: JSONObject,
    private val page: JSONObject,
    private val pickAsset: (kind: String, square: Boolean, then: (String) -> Unit) -> Unit,
    private val changed: () -> Unit,
) {
    private var scope = 0
    private lateinit var body: LinearLayout
    private fun owner(): JSONObject = when (scope) { 1 -> profile; 2 -> page; else -> model }
    private fun look(): JSONObject = owner().optJSONObject("look") ?: JSONObject().also { owner().put("look", it) }
    private fun group(name: String): JSONObject = look().optJSONObject(name) ?: JSONObject().also { look().put(name, it) }

    /** Sets (or, for null, clears) one option; empty groups disappear, and any hand edit clears the theme tag. */
    private fun set(group: String, key: String, value: Any?, rebuild: Boolean = false) {
        val g = group(group)
        if (value == null) g.remove(key) else g.put(key, value)
        if (g.length() == 0) look().remove(group)
        look().remove("theme")
        if (look().length() == 0) owner().remove("look")
        changed(); if (rebuild) build()
    }
    private fun get(group: String, key: String): Any? = owner().optJSONObject("look")?.optJSONObject(group)?.opt(key)?.takeIf { it != JSONObject.NULL }
    private fun num(group: String, key: String, default: Int) = (get(group, key) as? Number)?.toInt() ?: default

    fun show(onSave: (JSONObject) -> Boolean, onCancel: () -> Unit) {
        val sheet = ui.sheet(ui.activity.getString(R.string.macro_deck_appearance), ui.activity.getString(R.string.look_changes_preview_live_behind_this_sheet))
        body = sheet.body
        sheet.onClosed = onCancel
        build()
        sheet.actions(ui.activity.getString(R.string.look_save_look)) { onSave(model) }
        sheet.show()
    }

    private fun heading(text: String) = body.addView(ui.text(text, TypeStyle.TitleSmall, ui.p.primary), ui.lp(top = 24))
    private fun note(text: String) = body.addView(ui.text(text, TypeStyle.BodySmall, ui.p.onSurfaceVariant), ui.lp(top = 6))

    private fun slider(title: String, group: String, key: String, min: Int, max: Int, default: Int, unit: String) {
        val value = num(group, key, default)
        val label = ui.text("$title · $value$unit", TypeStyle.LabelLarge, ui.p.onSurfaceVariant)
        body.addView(label, ui.lp(top = 14, start = 4))
        body.addView(SeekBar(ui.activity).apply {
            this.max = max - min; progress = value - min
            progressTintList = ColorStateList.valueOf(ui.p.primary); thumbTintList = ColorStateList.valueOf(ui.p.primary)
            contentDescription = title
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    label.text = "$title · ${p + min}$unit"; set(group, key, p + min)
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        }, ui.lp(-1, ui.dp(40)))
    }

    private fun colorField(title: String, group: String, key: String, fallback: String?, help: String? = null, onSet: (String?) -> Unit = { set(group, key, it) }) {
        val initial = (get(group, key) as? String) ?: fallback.orEmpty()
        val field = ui.field(body, title, initial, hint = "#RRGGBB", supporting = help)
        field.edit.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                val v = s.toString().trim()
                if (v.isEmpty()) { field.error(null); onSet(null) }
                else if (Regex("#[0-9a-fA-F]{6}").matches(v)) { field.error(null); onSet(v) }
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        val row = ui.row()
        listOf("#000000", "#101418", "#1B2230", "#285A78", "#67509B", "#A53E54", "#23765A", "#F1E7D0", "#FFFFFF").forEach { c ->
            row.addView(TextView(ui.activity).apply {
                text = "●"; textSize = 26f; gravity = Gravity.CENTER; setTextColor(Color.parseColor(c)); contentDescription = "$title $c"; isFocusable = true
                background = ui.ripple(ui.shape(ui.p.surfaceHigh, 12), ui.shape(Color.WHITE, 12))
                setOnClickListener { field.edit.setText(c) }
            }, ui.lp(0, ui.dp(44), 1f, start = 1, end = 1))
        }
        body.addView(row, ui.lp(top = 6))
    }

    private fun choiceButton(title: String, options: List<Pair<String, String>>, group: String, key: String, default: String, rebuild: Boolean = false, then: ((String) -> Unit)? = null) {
        val current = (get(group, key) as? String) ?: default
        body.addView(ui.button("$title · ${options.firstOrNull { it.first == current }?.second ?: current}", ButtonKind.Tonal, Icon.ChevronDown) {
            ui.choose(title, options.map { it.second to null }, options.indexOfFirst { it.first == current }) { i ->
                val v = options[i].first
                if (then != null) then(v) else set(group, key, v, rebuild = true)
            }
        }, ui.lp(top = 12))
    }

    private fun build() {
        body.removeAllViews()
        body.addView(ui.segmented(listOf(ui.activity.getString(R.string.look_deck), ui.activity.getString(R.string.look_profile), ui.activity.getString(R.string.look_page)), scope) { scope = it; build() }.view, ui.lp(top = 8))
        note(when (scope) { 1 -> ui.activity.getString(R.string.look_applies_to_and_overrides_the_deck_look, profile.optString("name")); 2 -> ui.activity.getString(R.string.look_applies_to_the_page_only, page.optString("name")); else -> ui.activity.getString(R.string.look_the_default_look_of_every_profile_and) })

        heading(ui.activity.getString(R.string.look_themes))
        val themes = ui.row()
        MacroLookCore.themes.forEach { t ->
            themes.addView(ui.chip(ui.activity.displayLabel(t.name)) {
                owner().put("look", JSONObject(t.look.toString())); changed(); build()
            }, ui.lp(-2, -2, end = 6))
        }
        body.addView(android.widget.HorizontalScrollView(ui.activity).apply { isHorizontalScrollBarEnabled = false; addView(themes) })
        val tag = owner().optJSONObject("look")?.optString("theme").orEmpty()
        note(if (tag.isNotEmpty()) ui.activity.getString(R.string.look_theme_tweaking_any_option_below_makes_it, ui.activity.displayLabel(MacroLookCore.theme(tag)?.name ?: tag)) else ui.activity.getString(R.string.look_pick_a_theme_then_tweak_anything_below))
        body.addView(ui.button(ui.activity.getString(R.string.look_reset_to_app_default), ButtonKind.DangerText, Icon.Refresh) { owner().remove("look"); changed(); build() }, ui.lp(top = 4))

        heading(ui.activity.getString(R.string.look_background))
        val types = listOf("app", "color", "gradient", "image", "oled")
        val type = (get("bg", "type") as? String) ?: "app"
        body.addView(ui.segmented(listOf(ui.activity.getString(R.string.look_app), ui.activity.getString(R.string.look_color_alt), ui.activity.getString(R.string.look_gradient), ui.activity.getString(R.string.look_image), "OLED"), types.indexOf(type).coerceAtLeast(0)) { i ->
            when (types[i]) {
                "app" -> { look().remove("bg"); look().remove("theme"); if (look().length() == 0) owner().remove("look"); changed() }
                "color" -> { set("bg", "type", "color"); if (get("bg", "color") == null) set("bg", "color", "#101418") }
                "gradient" -> { set("bg", "type", "gradient"); if (get("bg", "colors") == null) set("bg", "colors", JSONArray(listOf("#1B2230", "#0E121A"))) }
                "image" -> set("bg", "type", "image")
                else -> set("bg", "type", "oled")
            }
            build()
        }.view, ui.lp(top = 8))
        when (type) {
            "color" -> colorField(ui.activity.getString(R.string.look_background_color), "bg", "color", "#101418")
            "gradient" -> {
                val stops = (get("bg", "colors") as? JSONArray)?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: listOf("#1B2230", "#0E121A")
                fun write(list: List<String?>) { val v = list.filterNotNull(); if (v.size >= 2) set("bg", "colors", JSONArray(v)) }
                val edit = stops.toMutableList<String?>().also { while (it.size < 3) it.add(null) }
                for (i in 0 until 3) colorField(if (i < 2) ui.activity.getString(R.string.look_color, i + 1) else ui.activity.getString(R.string.look_color_3_optional), "bg", "colors", edit[i]) { v -> edit[i] = v; write(edit) }
                choiceButton(ui.activity.getString(R.string.look_angle), (0 until 8).map { (it * 45).toString() to "${it * 45}°" }, "bg", "angle", "135", then = { set("bg", "angle", it.toInt()); build() })
            }
            "image" -> {
                val image = get("bg", "image") as? String
                body.addView(ui.button(if (image == null) ui.activity.getString(R.string.look_choose_image_from_gallery) else ui.activity.getString(R.string.look_change_image), ButtonKind.Tonal, Icon.Image) {
                    pickAsset("image", false) { id -> set("bg", "image", id, rebuild = true) }
                }, ui.lp(top = 12))
                if (image != null) {
                    slider(ui.activity.getString(R.string.look_blur), "bg", "blur", 0, 25, 0, "")
                    slider(ui.activity.getString(R.string.look_dim), "bg", "dim", 0, 90, 0, "%")
                } else note(ui.activity.getString(R.string.look_the_image_is_scaled_to_fit_and))
            }
        }

        heading(ui.activity.getString(R.string.look_font))
        val families = listOf("system" to ui.activity.getString(R.string.look_system), "sans" to ui.activity.getString(R.string.look_sans), "serif" to ui.activity.getString(R.string.look_serif), "mono" to ui.activity.getString(R.string.look_monospace), "rounded" to ui.activity.getString(R.string.look_rounded), "condensed" to ui.activity.getString(R.string.look_condensed), "custom" to ui.activity.getString(R.string.look_my_font_file))
        choiceButton(ui.activity.getString(R.string.look_family), families, "font", "family", "system", then = { v ->
            if (v == "custom") pickAsset("font", false) { id -> look().remove("theme"); group("font").put("family", "custom").put("custom", id); changed(); build() }
            else { group("font").remove("custom"); set("font", "family", v, rebuild = true) }
        })
        if (get("font", "family") == "custom") note(ui.activity.getString(R.string.look_custom_font_file_in_use_choose_my))
        choiceButton(ui.activity.getString(R.string.look_weight), listOf(300, 400, 500, 600, 700, 800, 900).map { it.toString() to when (it) { 300 -> ui.activity.getString(R.string.look_light); 400 -> ui.activity.getString(R.string.look_regular); 500 -> ui.activity.getString(R.string.look_medium); 600 -> ui.activity.getString(R.string.look_semibold); 700 -> ui.activity.getString(R.string.look_bold); 800 -> ui.activity.getString(R.string.look_extra_bold); else -> ui.activity.getString(R.string.look_black) } },
            "font", "weight", "500", then = { set("font", "weight", it.toInt(), rebuild = true) })
        slider(ui.activity.getString(R.string.look_text_size), "font", "scale", 50, 200, 100, "%")
        choiceButton(ui.activity.getString(R.string.look_label_position), listOf("below" to ui.activity.getString(R.string.look_below_the_icon), "inside" to ui.activity.getString(R.string.look_beside_the_icon), "none" to ui.activity.getString(R.string.look_hidden)), "font", "position", "below")
        colorField(ui.activity.getString(R.string.macro_text_color), "font", "color", null, ui.activity.getString(R.string.look_leave_empty_to_use_each_key_s_alt))
        body.addView(ui.switchRow(null, ui.activity.getString(R.string.look_uppercase_labels), null, get("font", "upper") == true) { set("font", "upper", if (it) true else null) }.row.view, ui.lp(top = 8))

        heading(ui.activity.getString(R.string.look_keys))
        slider(ui.activity.getString(R.string.look_corner_radius), "key", "radius", 0, 40, 20, " dp")
        slider(ui.activity.getString(R.string.look_gap), "key", "gap", 0, 24, 6, " dp")
        slider(ui.activity.getString(R.string.look_border), "key", "border", 0, 6, 1, " dp")
        colorField(ui.activity.getString(R.string.look_border_color), "key", "borderColor", null, ui.activity.getString(R.string.look_leave_empty_for_an_automatic_edge_color))
        slider(ui.activity.getString(R.string.look_glow), "key", "glow", 0, 100, 0, "%")
        slider(ui.activity.getString(R.string.look_shadow), "key", "shadow", 0, 100, 0, "%")
        colorField(ui.activity.getString(R.string.macro_key_color), "key", "color", null, ui.activity.getString(R.string.look_leave_empty_to_use_each_key_s))
        body.addView(ui.switchRow(null, ui.activity.getString(R.string.look_gradient_on_keys), null, get("key", "gradient") != false) { set("key", "gradient", if (it) null else false) }.row.view, ui.lp(top = 8))

        heading(ui.activity.getString(R.string.look_icons))
        slider(ui.activity.getString(R.string.look_icon_size), "icon", "size", 16, 64, 30, " dp")
        colorField(ui.activity.getString(R.string.look_icon_tint), "icon", "tint", null, ui.activity.getString(R.string.look_leave_empty_to_match_the_label_color))
    }
}
