package dev.homedroid

import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import kotlin.math.min

/** The dock's customisation sheet: slides in from the right (landscape) or the bottom (portrait). */
class DockSettings(private val screen: DockScreen, private val host: DockScreen.Host) {
    private val ctx: Context = screen.ctx
    private val prefs = screen.prefs
    private val c get() = screen.colors
    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    private val scrim = View(ctx)
    private val sheet = FrameLayout(ctx)
    private val scroll = ScrollView(ctx)
    private val content = LinearLayout(ctx)
    private var landscape = false
    var open = false; private set

    init {
        scrim.setBackgroundColor(0x99000000.toInt())
        scrim.setOnClickListener { hide() }
        scrim.contentDescription = ctx.getString(R.string.dock_close_settings)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(24), dp(20), dp(24), dp(32))
        scroll.addView(content)
        scroll.isVerticalScrollBarEnabled = false
        sheet.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        sheet.isClickable = true // Touches on the sheet never reach the dock's gestures.
    }

    fun show(root: ViewGroup) {
        if (scrim.parent == null) { root.addView(scrim, FrameLayout.LayoutParams(-1, -1)); root.addView(sheet) }
        place(root)
        build()
        open = true
        scrim.visibility = View.VISIBLE; sheet.visibility = View.VISIBLE
        scrim.alpha = 0f; scrim.animate().alpha(1f).setDuration(220).start()
        val w = sheet.layoutParams.width.toFloat(); val h = sheet.layoutParams.height.toFloat()
        if (landscape) sheet.translationX = w else sheet.translationY = h
        sheet.alpha = 0f
        sheet.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(320).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
    }

    fun hide() {
        if (!open) return
        open = false
        scrim.animate().alpha(0f).setDuration(200).withEndAction { scrim.visibility = View.GONE }.start()
        val lp = sheet.layoutParams
        sheet.animate().alpha(0f).setDuration(240)
            .translationX(if (landscape) lp.width.toFloat() else 0f).translationY(if (landscape) 0f else lp.height.toFloat())
            .withEndAction { sheet.visibility = View.GONE }.start()
    }

    /** Re-anchors the sheet after a rotation. */
    fun place(root: ViewGroup) {
        val w = root.width.takeIf { it > 0 } ?: ctx.resources.displayMetrics.widthPixels
        val h = root.height.takeIf { it > 0 } ?: ctx.resources.displayMetrics.heightPixels
        landscape = w > h
        val r = dp(28).toFloat()
        val bg = GradientDrawable().apply {
            setColor(DockCore.blend(c.accent, 0xFF0D0F0F.toInt(), 0.07f))
            cornerRadii = if (landscape) floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r) else floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
        sheet.background = bg
        sheet.layoutParams = if (landscape) FrameLayout.LayoutParams(min(dp(440), (w * 0.56f).toInt()), -1, Gravity.END)
            else FrameLayout.LayoutParams(-1, (h * 0.78f).toInt(), Gravity.BOTTOM)
        // The dock root pads for cut-outs; the sheet should reach the screen edges.
        (sheet.layoutParams as FrameLayout.LayoutParams).setMargins(if (landscape) 0 else -root.paddingLeft, if (landscape) -root.paddingTop else 0, -root.paddingRight, -root.paddingBottom)
        (scrim.layoutParams as? FrameLayout.LayoutParams)?.setMargins(-root.paddingLeft, -root.paddingTop, -root.paddingRight, -root.paddingBottom)
        if (open) build()
    }

    private fun changed() {
        screen.touched()
        screen.applyPrefs()
        build()
    }

    // ---- Building --------------------------------------------------------------------------

    private fun build() {
        content.removeAllViews()
        val header = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(text(ctx.getString(R.string.dock_dock), 24f, c.ink, 700), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(pill(ctx.getString(R.string.dock_done), true) { hide() })
        content.addView(header)
        content.addView(text(ctx.getString(R.string.dock_your_server_as_a_bedside_clock), 14f, c.muted, 400).apply { setPadding(0, dp(4), 0, 0) })

        section(ctx.getString(R.string.dock_clock_face))
        chips(DockFaces.IDS.map { it to ctx.displayLabel(DockFaces.NAMES.getValue(it)) }, prefs.face) { prefs.face = it; changed() }

        section(ctx.getString(R.string.dock_accent_alt))
        val swatches = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        val options = DockCore.PALETTES.map { Triple(it.id, ctx.displayLabel(it.name), it.primary) }.toMutableList()
        if (Build.VERSION.SDK_INT >= 31) options.add(0, Triple(DockCore.DYNAMIC, ctx.getString(R.string.dock_wallpaper), ctx.getColor(android.R.color.system_accent1_200)))
        for ((id, name, color) in options) {
            swatches.addView(Swatch(ctx, color, id == prefs.palette, c.ink, id == DockCore.DYNAMIC).apply {
                contentDescription = ctx.getString(R.string.dock_accent, name)
                setOnClickListener { prefs.palette = id; changed() }
            }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(6) })
        }
        content.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(swatches) })
        val current = options.firstOrNull { it.first == prefs.palette }?.second ?: ctx.getString(R.string.dock_mint)
        content.addView(text(if (prefs.palette == DockCore.DYNAMIC) ctx.getString(R.string.dock_wallpaper_colours_android_12) else current, 13f, c.muted, 500).apply { setPadding(dp(2), dp(8), 0, 0) })

        section(ctx.getString(R.string.dock_time))
        toggle(ctx.getString(R.string.dock_24_hour_clock), null, prefs.use24h) { prefs.use24h = it; changed() }
        toggle(ctx.getString(R.string.dock_show_seconds), ctx.getString(R.string.dock_redraws_every_second_instead_of_every_minute), prefs.showSeconds) { prefs.showSeconds = it; changed() }

        section(ctx.getString(R.string.dock_tiles))
        content.addView(text(ctx.getString(R.string.dock_up_to_in_this_order, DockCore.MAX_TILES), 13f, c.muted, 400).apply { setPadding(0, 0, 0, dp(6)) })
        val on = prefs.tiles
        for (t in on + DockCore.Tile.entries.filter { it !in on }) tileRow(t, on)

        storageSection(on)

        section(ctx.getString(R.string.dock_night))
        chips(listOf(DockCore.NIGHT_OFF to ctx.getString(R.string.macro_off), DockCore.NIGHT_AUTO to ctx.getString(R.string.dock_scheduled), DockCore.NIGHT_ALWAYS to ctx.getString(R.string.dock_always)), prefs.night) { prefs.night = it; changed() }
        if (prefs.night == DockCore.NIGHT_AUTO) {
            action(ctx.getString(R.string.dock_dim_from), DockCore.clockLabel(prefs.nightStart, prefs.use24h)) { pickTime(prefs.nightStart) { prefs.nightStart = it; changed() } }
            action(ctx.getString(R.string.dock_until), DockCore.clockLabel(prefs.nightEnd, prefs.use24h)) { pickTime(prefs.nightEnd) { prefs.nightEnd = it; changed() } }
        }
        content.addView(text(ctx.getString(R.string.dock_night_mode_switches_to_deep_red_and), 13f, c.muted, 400).apply { setPadding(0, dp(8), 0, 0) })

        section(ctx.getString(R.string.dock_oled_care))
        toggle(ctx.getString(R.string.dock_oled_care), ctx.getString(R.string.dock_guards_oled_screens_against_burn_in_harmless), prefs.oledCare) { prefs.oledCare = it; changed() }
        if (prefs.oledCare) {
            toggle(ctx.getString(R.string.dock_pixel_shift), ctx.getString(R.string.dock_everything_drifts_a_few_pixels_each_minute), prefs.burnIn) { prefs.burnIn = it; changed() }
            toggle(ctx.getString(R.string.dock_swap_layout), ctx.getString(R.string.dock_clock_and_tiles_trade_places_every_minutes, DockCore.SWAP_MINUTES), prefs.layoutSwap) { prefs.layoutSwap = it; changed() }
            toggle(ctx.getString(R.string.dock_dim_text), ctx.getString(R.string.dock_lower_brightness_for_the_clock_and_tiles), prefs.dimText) { prefs.dimText = it; changed() }
            toggle(ctx.getString(R.string.dock_fade_labels_when_idle), ctx.getString(R.string.dock_tile_backgrounds_and_labels_fade_after_a), prefs.fadeChrome) { prefs.fadeChrome = it; changed() }
            content.addView(text(ctx.getString(R.string.dock_dim_when_nobody_touches_it_for), 14f, c.ink, 500).apply { setPadding(dp(2), dp(14), 0, dp(8)) })
            chips(listOf("0" to ctx.getString(R.string.dock_never), "5" to ctx.getString(R.string.dock_5_min), "10" to ctx.getString(R.string.dock_10_min), "30" to ctx.getString(R.string.dock_30_min)), prefs.autoDim.toString()) { prefs.autoDim = it.toInt(); changed() }
            content.addView(text(ctx.getString(R.string.dock_thin_strokes_and_dimmer_colours_on_every), 13f, c.muted, 400).apply { setPadding(0, dp(10), 0, 0) })
        }

        section(ctx.getString(R.string.dock_screen_off_hours))
        chips(listOf(DockCore.SCREEN_OFF_NONE to ctx.getString(R.string.macro_off), DockCore.SCREEN_OFF_BLANK to ctx.getString(R.string.dock_go_black), DockCore.SCREEN_OFF_SLEEP to ctx.getString(R.string.dock_let_it_sleep)), prefs.screenOff) { prefs.screenOff = it; changed() }
        if (prefs.screenOff != DockCore.SCREEN_OFF_NONE) {
            action(ctx.getString(R.string.dock_from), DockCore.clockLabel(prefs.offStart, prefs.use24h)) { pickTime(prefs.offStart) { prefs.offStart = it; changed() } }
            action(ctx.getString(R.string.dock_until), DockCore.clockLabel(prefs.offEnd, prefs.use24h)) { pickTime(prefs.offEnd) { prefs.offEnd = it; changed() } }
            content.addView(text(if (prefs.screenOff == DockCore.SCREEN_OFF_BLANK) ctx.getString(R.string.dock_the_screen_shows_pure_black_tap_to)
                else ctx.getString(R.string.dock_the_phone_s_normal_screen_timeout_applies), 13f, c.muted, 400).apply { setPadding(0, dp(8), 0, 0) })
        }

        section(ctx.getString(R.string.dock_charging_alt))
        toggle(ctx.getString(R.string.dock_open_when_charging), ctx.getString(R.string.dock_while_the_server_runs_plugging_in_offers), prefs.openOnCharge) {
            prefs.openOnCharge = it
            if (it) host.requestNotificationPermission()
            changed()
        }
        if (prefs.openOnCharge && Build.VERSION.SDK_INT >= 34 && !ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
            action(ctx.getString(R.string.dock_allow_full_screen), ctx.getString(R.string.dock_needed_to_open_over_the_lock_screen)) {
                val go = { launch(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}"))) }
                if (ctx is android.app.Activity) {
                    android.app.AlertDialog.Builder(ctx)
                        .setTitle(R.string.disclosure_full_screen_title)
                        .setMessage(R.string.disclosure_full_screen_body)
                        .setPositiveButton(R.string.disclosure_continue) { _, _ -> go() }
                        .setNegativeButton(R.string.disclosure_not_now, null)
                        .show()
                } else go()
            }
        }
        action(ctx.getString(R.string.dock_use_as_screen_saver), ctx.getString(R.string.dock_most_reliable_shows_whenever_the_phone_charges)) { launch(Intent(Settings.ACTION_DREAM_SETTINGS)) }
    }

    private fun launch(i: Intent) {
        try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) {
            try { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) {}
        }
    }

    private fun pickTime(minute: Int, done: (Int) -> Unit) {
        TimePickerDialog(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, h, m -> done(h * 60 + m) },
            minute / 60, minute % 60, prefs.use24h).show()
    }

    // ---- Pieces ----------------------------------------------------------------------------

    private fun text(s: String, size: Float, color: Int, weight: Int) = TextView(ctx).apply {
        text = s; textSize = size; setTextColor(color); typeface = DockFaces.sans(weight)
    }

    private fun section(title: String) {
        content.addView(text(title.uppercase(), 12f, c.accent, 700).apply { letterSpacing = 0.12f; setPadding(dp(2), dp(28), 0, dp(12)) })
    }

    private fun shape(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun touch(color: Int, radius: Int) = RippleDrawable(ColorStateList.valueOf((c.accent and 0x00FFFFFF) or 0x33000000), shape(color, radius), null)

    private fun pill(label: String, selected: Boolean, action: () -> Unit) = text(label, 14f, if (selected) c.bg else c.ink, 600).apply {
        background = touch(if (selected) c.accent else c.surface, 22)
        gravity = Gravity.CENTER
        minHeight = dp(44); minWidth = dp(64)
        setPadding(dp(18), dp(10), dp(18), dp(10))
        isSelected = selected
        setOnClickListener { action() }
    }

    private fun chips(items: List<Pair<String, String>>, selected: String, pick: (String) -> Unit) {
        val row = LinearLayout(ctx)
        for ((id, name) in items) row.addView(pill(name, id == selected) { pick(id) }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        content.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(row) })
    }

    private fun rowBase(title: String, detail: String?): Pair<LinearLayout, LinearLayout> {
        val row = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56)
            isFocusable = true // reachable with a D-pad or keyboard
            setPadding(dp(16), dp(10), dp(12), dp(10))
            background = touch(c.surface, 16)
        }
        val words = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        words.addView(text(title, 16f, c.ink, 500))
        if (detail != null) words.addView(text(detail, 13f, c.muted, 400))
        row.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        return row to words
    }

    private fun switchView(checked: Boolean) = Switch(ctx).apply {
        isChecked = checked
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        thumbTintList = ColorStateList(states, intArrayOf(c.accent, c.muted))
        trackTintList = ColorStateList(states, intArrayOf(DockCore.blend(c.accent, c.bg, 0.45f), c.track))
        isClickable = false; isFocusable = false // the row handles the tap
    }

    private fun toggle(title: String, detail: String?, checked: Boolean, set: (Boolean) -> Unit) {
        val (row, _) = rowBase(title, detail)
        val sw = switchView(checked)
        row.addView(sw)
        row.contentDescription = title
        row.accessibilityDelegate = checkedDelegate(checked)
        row.setOnClickListener { set(!checked) }
    }

    private fun action(title: String, detail: String, go: () -> Unit) {
        val (row, _) = rowBase(title, detail)
        row.addView(text("›", 24f, c.muted, 400).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO })
        row.isFocusable = true
        row.setOnClickListener { go() }
    }

    private fun tileRow(t: DockCore.Tile, on: List<DockCore.Tile>) {
        val enabled = t in on
        val full = on.size + prefs.storageTiles.size >= DockCore.MAX_TILES
        val (row, words) = rowBase(ctx.displayLabel(t.title), if (enabled) "#${on.indexOf(t) + 1}" else if (full) ctx.getString(R.string.dock_turn_another_off_first) else null)
        if (!enabled && full) words.alpha = 0.5f
        if (enabled) {
            fun arrow(glyph: String, label: String, delta: Int, active: Boolean) = text(glyph, 20f, c.ink, 500).apply {
                gravity = Gravity.CENTER
                contentDescription = "$label ${ctx.displayLabel(t.title)}"
                alpha = if (active) 1f else 0.25f
                isEnabled = active
                background = touch(c.surface, 20)
                setOnClickListener { prefs.tiles = DockCore.move(prefs.tiles, t, delta); changed() }
                row.addView(this, LinearLayout.LayoutParams(dp(48), dp(48)))
            }
            arrow("↑", ctx.getString(R.string.dock_move_up), -1, on.indexOf(t) > 0)
            arrow("↓", ctx.getString(R.string.dock_move_down), 1, on.indexOf(t) < on.size - 1)
        }
        row.addView(switchView(enabled), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(4) })
        row.contentDescription = ctx.getString(R.string.dock_tile, ctx.displayLabel(t.title))
        row.accessibilityDelegate = checkedDelegate(enabled)
        row.setOnClickListener { if (enabled || !full) { prefs.tiles = DockCore.toggle(on, t, !enabled); changed() } }
    }

    // ---- Storage tiles ---------------------------------------------------------------------

    private val activity get() = ctx as? android.app.Activity
    private val background = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "dock-settings").apply { isDaemon = true } }

    /** Lists the storage tiles with move/remove buttons, and the two ways to add one. */
    private fun storageSection(builtIn: List<DockCore.Tile>) {
        section(ctx.getString(R.string.dock_storage_section))
        content.addView(text(ctx.getString(R.string.dock_storage_intro, DockCore.MAX_TILES), 13f, c.muted, 400).apply { setPadding(0, 0, 0, dp(6)) })
        val tiles = prefs.storageTiles
        tiles.forEachIndexed { i, t ->
            val (row, _) = rowBase(t.label, t.path)
            row.isFocusable = true
            row.contentDescription = ctx.getString(R.string.dock_storage_row_desc, t.label, t.path)
            fun button(glyph: String, label: String, active: Boolean, go: () -> Unit) = text(glyph, 20f, c.ink, 500).apply {
                gravity = Gravity.CENTER
                contentDescription = label
                alpha = if (active) 1f else 0.25f
                isEnabled = active
                isFocusable = active; isClickable = active
                background = touch(c.surface, 20)
                setOnClickListener { go() }
                row.addView(this, LinearLayout.LayoutParams(dp(48), dp(48)))
            }
            button("↑", ctx.getString(R.string.dock_storage_move_up, t.label), i > 0) { prefs.storageTiles = DockCore.moveStorageTile(tiles, t.id, -1); changed() }
            button("↓", ctx.getString(R.string.dock_storage_move_down, t.label), i < tiles.size - 1) { prefs.storageTiles = DockCore.moveStorageTile(tiles, t.id, 1); changed() }
            button("✕", ctx.getString(R.string.dock_storage_remove, t.label), true) { prefs.storageTiles = DockCore.removeStorageTile(tiles, t.id); changed() }
        }
        val full = tiles.size >= DockCore.MAX_STORAGE_TILES || tiles.size + builtIn.size >= DockCore.MAX_TILES
        if (activity == null) return
        if (full) {
            content.addView(text(ctx.getString(R.string.dock_storage_full), 13f, c.muted, 400).apply { setPadding(dp(2), dp(4), 0, 0) })
            return
        }
        action(ctx.getString(R.string.dock_storage_add_drive), ctx.getString(R.string.dock_storage_add_drive_detail)) { pickDrive(builtIn.size) }
        action(ctx.getString(R.string.dock_storage_add_folder), ctx.getString(R.string.dock_storage_add_folder_detail)) { enterFolder(builtIn.size) }
    }

    /** Detected volumes are listed off the main thread (it reads the mounts), then offered in a list dialog. */
    private fun pickDrive(builtIn: Int) {
        val host = activity ?: return
        val loading = android.widget.Toast.makeText(ctx, R.string.dock_storage_loading, android.widget.Toast.LENGTH_SHORT).also { it.show() }
        background.execute {
            val taken = prefs.storageTiles
            val found = try { Storage.volumes(ctx).filter { v -> taken.none { DockCore.samePath(it.path, v.root.path) } } } catch (_: Exception) { emptyList() }
            screen.root.post {
                loading.cancel()
                if (host.isFinishing || host.isDestroyed) return@post
                val dialog = android.app.AlertDialog.Builder(host, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(R.string.dock_storage_pick_drive)
                if (found.isEmpty()) dialog.setMessage(R.string.dock_storage_no_drives)
                else dialog.setItems(found.map { "${it.label} · ${DockCore.size(it.free shr 20)}" }.toTypedArray()) { _, i ->
                    add(builtIn, found[i].label, found[i].root.path)
                }
                dialog.setNegativeButton(R.string.dock_storage_cancel, null).show()
            }
        }
    }

    /** A path typed by hand: cleaned at once, then checked for being a readable folder off the main thread. */
    private fun enterFolder(builtIn: Int) {
        val host = activity ?: return
        val input = android.widget.EditText(host).apply {
            hint = ctx.getString(R.string.dock_storage_folder_hint)
            setSingleLine(); inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            contentDescription = ctx.getString(R.string.dock_storage_folder_title)
            setText("/storage/")
            setSelection(text.length)
        }
        val frame = FrameLayout(host).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(input) }
        val dialog = android.app.AlertDialog.Builder(host, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(R.string.dock_storage_folder_title).setView(frame)
            .setPositiveButton(R.string.dock_storage_add, null).setNegativeButton(R.string.dock_storage_cancel, null).create()
        dialog.setOnShowListener {
            val ok = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
            fun submit() {
                val check = DockCore.checkPath(input.text.toString())
                val path = check.path
                if (path == null) {
                    input.error = ctx.getString(when (check.problem) {
                        DockCore.PathProblem.EMPTY -> R.string.dock_storage_err_empty
                        DockCore.PathProblem.NOT_ABSOLUTE -> R.string.dock_storage_err_relative
                        else -> R.string.dock_storage_err_invalid
                    })
                    return
                }
                ok.isEnabled = false; input.error = null
                input.isEnabled = false
                background.execute {
                    val dir = java.io.File(path)
                    val problem = when {
                        !dir.exists() -> R.string.dock_storage_err_missing
                        !dir.isDirectory -> R.string.dock_storage_err_not_dir
                        !dir.canRead() || DockData.space(path) == null -> R.string.dock_storage_err_missing
                        else -> 0
                    }
                    screen.root.post {
                        if (!dialog.isShowing) return@post
                        ok.isEnabled = true; input.isEnabled = true
                        if (problem != 0) { input.error = ctx.getString(problem); return@post }
                        val added = DockCore.addStorageTile(prefs.storageTiles, builtIn, DockCore.pathLabel(path), path)
                        when (added.problem) {
                            DockCore.AddProblem.DUPLICATE -> input.error = ctx.getString(R.string.dock_storage_err_duplicate)
                            DockCore.AddProblem.FULL -> input.error = ctx.getString(R.string.dock_storage_err_full)
                            null -> { prefs.storageTiles = added.tiles; dialog.dismiss(); changed() }
                        }
                    }
                }
            }
            ok.setOnClickListener { submit() }
            input.setOnEditorActionListener { _, _, _ -> submit(); true }
        }
        dialog.show()
        input.requestFocus()
    }

    private fun add(builtIn: Int, label: String, path: String) {
        val added = DockCore.addStorageTile(prefs.storageTiles, builtIn, label, path)
        if (added.problem == null) { prefs.storageTiles = added.tiles; changed() }
    }

    private fun checkedDelegate(checked: Boolean) = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.isCheckable = true
            if (Build.VERSION.SDK_INT >= 36) info.setChecked(if (checked) android.view.accessibility.AccessibilityNodeInfo.CHECKED_STATE_TRUE else android.view.accessibility.AccessibilityNodeInfo.CHECKED_STATE_FALSE)
            else @Suppress("DEPRECATION") info.setChecked(checked)
        }
    }

    /** A colour choice; the wallpaper one is split to hint that it follows the system. */
    private class Swatch(ctx: Context, private val color: Int, private val chosen: Boolean, private val ring: Int, private val dynamic: Boolean) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        init { isClickable = true; isFocusable = true; isSelected = chosen }
        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val r = min(cx, cy)
            p.color = color
            canvas.drawCircle(cx, cy, r * 0.66f, p)
            if (dynamic) {
                p.color = 0x55000000
                canvas.drawArc(cx - r * 0.66f, cy - r * 0.66f, cx + r * 0.66f, cy + r * 0.66f, 90f, 180f, true, p)
            }
            if (chosen) { stroke.color = ring; stroke.strokeWidth = r * 0.09f; canvas.drawCircle(cx, cy, r * 0.88f, stroke) }
        }
    }
}
