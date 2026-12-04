package io.github.ghghuser.correctmode

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import java.util.Date
import kotlin.math.roundToInt

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

fun Context.themeColor(attr: Int, fallback: Int): Int {
    val tv = TypedValue()
    return if (theme.resolveAttribute(attr, tv, true) && tv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) tv.data else fallback
}

/**
 * Android 15+ draws apps edge-to-edge, so the content must keep clear of the status bar, the cut-out, the
 * navigation bar and the keyboard itself. (The old version only handled the bottom and relied on an action
 * bar, which is how the widget setup screen ended up with its first entries hidden under the title.)
 */
fun View.applySystemInsets() {
    setOnApplyWindowInsetsListener { v, ins ->
        val b = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
        v.setPadding(b.left, b.top, b.right, b.bottom)
        WindowInsets.CONSUMED
    }
}

/** A size from res/values/ui_metrics.xml in pixels. */
fun Context.px(id: Int): Int = resources.getDimensionPixelSize(id)

/** A text size from res/values/ui_metrics.xml as the sp number that Ui.text() / textSize take. */
fun Context.sp(id: Int): Float =
    TypedValue.deriveDimension(TypedValue.COMPLEX_UNIT_SP, resources.getDimension(id), resources.displayMetrics)

object Ui {
    /**
     * A whole screen: own header (back arrow, title, action buttons on the right) above the scrolling body.
     * No system action bar is used, so nothing can overlap the content.
     */
    fun screen(a: Activity, title: String, back: Boolean, body: View, actions: List<View> = emptyList()): View {
        a.title = title
        val root = vbox(a)
        val header = hbox(a).apply { setPadding(a.dp(4), a.dp(4), a.dp(8), a.dp(4)) }
        if (back) {
            header.addView(text(a, "←", 24f).apply {
                setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8))
                contentDescription = Loc.str(a, R.string.back)
                setOnClickListener { (a as? BackGuard)?.leave() ?: a.finish() }
            })
        } else header.setPadding(a.dp(16), a.dp(4), a.dp(8), a.dp(4))
        header.addView(text(a, title, 20f, bold = true), lp(0, weight = 1f))
        actions.forEach { header.addView(it) }
        root.addView(header)
        root.addView(ScrollView(a).apply { addView(body); clipToPadding = false }, lp(h = 0, weight = 1f))
        root.applySystemInsets()
        return root
    }

    /** A big tappable symbol for the header (settings gear, save check). */
    fun headerButton(ctx: Context, symbol: String, description: String, onClick: () -> Unit): TextView =
        text(ctx, symbol, 26f, bold = true).apply {
            setPadding(ctx.dp(12), ctx.dp(6), ctx.dp(12), ctx.dp(6))
            contentDescription = description
            setOnClickListener { onClick() }
        }

    /** Two (or more) tabs. Long press = rename (when onLong is given). */
    /**
     * A segmented control: one rounded outline around all segments, thin dividers between them, the chosen segment filled
     * (a long press on a segment = [onLong]). Used for the tab rows (own / templates, off / on, ...).
     */
    fun tabBar(ctx: Context, names: List<String>, selected: Int, onSelect: (Int) -> Unit, onLong: ((Int) -> Unit)? = null): LinearLayout {
        val outer = hbox(ctx).apply { setPadding(ctx.px(R.dimen.ui_tab_outer_side), ctx.px(R.dimen.ui_tab_outer_vert), ctx.px(R.dimen.ui_tab_outer_side), ctx.px(R.dimen.ui_tab_outer_vert)) }
        val seg = hbox(ctx).apply {
            background = GradientDrawable().apply { cornerRadius = ctx.px(R.dimen.ui_tab_radius).toFloat(); setStroke(ctx.dp(1), 0x66808080) }
            clipToOutline = true // the filled segment follows the rounded corners
        }
        names.forEachIndexed { i, n ->
            val on = i == selected
            if (i > 0) seg.addView(View(ctx).apply { setBackgroundColor(0x66808080) }, lp(ctx.dp(1), ViewGroup.LayoutParams.MATCH_PARENT))
            seg.addView(text(ctx, n, ctx.sp(R.dimen.ui_tab_text), bold = on).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                minHeight = ctx.px(R.dimen.ui_tab_min_height)
                setPadding(ctx.px(R.dimen.ui_tab_pad_side), ctx.px(R.dimen.ui_tab_pad_vert), ctx.px(R.dimen.ui_tab_pad_side), ctx.px(R.dimen.ui_tab_pad_vert))
                if (on) setBackgroundColor(0x441F6FEB)
                isSelected = on
                setOnClickListener { onSelect(i) }
                if (onLong != null) setOnLongClickListener { onLong(i); true }
            }, lp(0, weight = 1f))
        }
        outer.addView(seg, lp(ViewGroup.LayoutParams.MATCH_PARENT))
        return outer
    }

    fun promptText(
        a: Activity, title: String, hint: String, initial: String, maxLen: Int,
        numeric: Boolean = false, onCancel: (() -> Unit)? = null, cb: (String) -> Unit,
    ) {
        val et = android.widget.EditText(a).apply {
            setText(initial); setSelection(initial.length); setSingleLine()
            if (numeric) inputType = android.text.InputType.TYPE_CLASS_DATETIME or android.text.InputType.TYPE_DATETIME_VARIATION_TIME
            filters = arrayOf(android.text.InputFilter.LengthFilter(maxLen))
            this.hint = hint
        }
        AlertDialog.Builder(a).setTitle(title).setView(et)
            .setPositiveButton(android.R.string.ok) { _, _ -> cb(et.text.toString()) }
            .setNegativeButton(android.R.string.cancel) { _, _ -> onCancel?.invoke() }
            .setOnCancelListener { onCancel?.invoke() }
            .show()
    }

    fun text(ctx: Context, s: CharSequence, sp: Float = 14f, bold: Boolean = false, secondary: Boolean = false): TextView =
        TextView(ctx).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            // dark theme: slightly brighter text than the system default, for readability on the blue
            if (ctx.isNight()) setTextColor(0xFFF3F6FB.toInt())
            if (secondary) alpha = if (ctx.isNight()) 0.82f else 0.75f
        }

    /**
     * "Apps that may interrupt" is a setting of the system, shared by all profiles (this app cannot change it).
     * The target screen is not verified on every device, so there are fallbacks.
     */
    fun openPrioritySettings(a: Activity) {
        for (action in listOf("android.settings.ZEN_MODE_PRIORITY_SETTINGS", android.provider.Settings.ACTION_SOUND_SETTINGS)) {
            try { a.startActivity(Intent(action)); return } catch (e: Exception) { /* try the next one */ }
        }
        toast(a, a.getString(R.string.apps_open_fail), true)
    }

    fun clock(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

    /** "⏰ 22:00–07:00 Mon Tue" or null when the profile has no timer. */
    fun timerLabel(ctx: Context, p: Profile): String? {
        if (!p.schedOn) return null
        val days = if (p.schedDays == 127) Loc.str(ctx, R.string.sched_everyday)
        else Loc.str(ctx, R.string.sched_day_names).split(',').filterIndexed { i, _ -> (p.schedDays shr i) and 1 != 0 }.joinToString(" ")
        return "⏰ " + clock(p.schedStart) + (if (p.schedEnd >= 0) "–" + clock(p.schedEnd) else "") + " " + days
    }

    fun button(ctx: Context, s: CharSequence, onClick: () -> Unit): Button =
        Button(ctx).apply {
            text = s
            isAllCaps = false
            setOnClickListener { onClick() }
        }

    /**
     * "What sounds" at a glance: one small column per source, the function (📞) above and its state (📳) below,
     * with a thin gap (less than a half-width space) between the columns.
     */
    fun chipsView(ctx: Context, p: Profile, centered: Boolean = false): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            if (centered) gravity = Gravity.CENTER_HORIZONTAL
        }
        for (r in Describe.matrix(p)) {
            val col = vbox(ctx).apply { gravity = Gravity.CENTER_HORIZONTAL }
            col.addView(text(ctx, r.emoji + r.badge, ctx.sp(R.dimen.ui_chip_text)).apply { gravity = Gravity.CENTER })
            col.addView(text(ctx, r.cell.mark, ctx.sp(R.dimen.ui_chip_text)).apply { gravity = Gravity.CENTER })
            row.addView(col, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = ctx.px(R.dimen.ui_chip_gap) })
        }
        return row
    }

    /** The profile's own icon (picture, built-in icon or emoji, in that order) at the size of 15 sp text, for list rows. */
    fun profileIcon(ctx: Context, p: Profile, sp: Float = 15f, marginStartDp: Int = 0): View {
        val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp * 1.25f, ctx.resources.displayMetrics).roundToInt()
        val bmp = p.imageFile?.let { android.graphics.BitmapFactory.decodeFile(Store.imageFile(ctx, it).path) }
        val res = FlatIcons.res(p.iconKey)
        return when {
            // a fixed size: a saved picture must not keep its own (larger) size and push the name out of the row
            bmp != null -> android.widget.ImageView(ctx).apply {
                setImageBitmap(bmp); scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(px, px).apply { marginStart = ctx.dp(marginStartDp) }
            }
            res != null -> android.widget.ImageView(ctx).apply {
                setImageResource(res); scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                setColorFilter(text(ctx, "", sp).currentTextColor)
                layoutParams = LinearLayout.LayoutParams(px, px).apply { marginStart = ctx.dp(marginStartDp) }
            }
            else -> text(ctx, p.emoji, sp).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = ctx.dp(marginStartDp) }
            }
        }
    }

    /** Boxes side by side (emoji above the label); the chosen one is outlined. */
    fun boxChoice(ctx: Context, items: List<Pair<String, String>>, current: Int, onPick: (Int) -> Unit): LinearLayout {
        val row = hbox(ctx)
        items.forEachIndexed { i, (emoji, label) ->
            val on = i == current
            val box = vbox(ctx).apply {
                gravity = Gravity.CENTER
                setPadding(ctx.dp(4), ctx.dp(10), ctx.dp(4), ctx.dp(10))
                background = GradientDrawable().apply {
                    cornerRadius = ctx.dp(12).toFloat()
                    if (on) { setColor(0x331F6FEB); setStroke(ctx.dp(2), 0xFF1F6FEB.toInt()) } else setStroke(ctx.dp(1), 0x55808080)
                }
                isClickable = true
                isSelected = on
                contentDescription = label
                stateDescription = if (on) Loc.str(ctx, R.string.selected_state) else null // read out by screen readers
                setOnClickListener { onPick(i) }
            }
            box.addView(text(ctx, emoji, 22f).apply { gravity = Gravity.CENTER })
            box.addView(text(ctx, label, 13f, bold = on).apply { gravity = Gravity.CENTER })
            row.addView(box, lp(0, weight = 1f).apply { if (i < items.lastIndex) marginEnd = ctx.dp(6) })
        }
        return row
    }

    /** "What makes a sound": the emojis sit in a fixed-width column, so every line starts at the same place. */
    fun matrixView(ctx: Context, p: Profile): LinearLayout {
        val box = vbox(ctx)
        box.addView(text(ctx, Loc.str(ctx, R.string.matrix_title), 13f))
        for (r in Describe.matrix(p)) {
            val row = hbox(ctx).apply { gravity = Gravity.TOP }
            row.addView(text(ctx, r.emoji, 13f).apply { gravity = Gravity.CENTER }, lp(ctx.dp(28)))
            row.addView(text(ctx, Loc.str(ctx, r.labelRes) + r.badge + ": " + r.cell.mark + " " + Loc.str(ctx, r.cell.textRes), 13f), lp(0, weight = 1f))
            box.addView(row)
        }
        return box
    }

    fun vbox(ctx: Context): LinearLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    fun hbox(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    /** Light card on the blue background, with a clearly visible edge; the active profile gets a blue edge. */
    fun card(ctx: Context, active: Boolean = false): LinearLayout = vbox(ctx).apply {
        val pad = ctx.px(R.dimen.ui_card_pad)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            cornerRadius = ctx.px(R.dimen.ui_card_radius).toFloat()
            setColor(ctx.getColor(R.color.card_bg))
            if (active) setStroke(ctx.dp(2), 0xFF1F6FEB.toInt()) else setStroke((ctx.resources.displayMetrics.density * 1.5f).toInt(), ctx.getColor(R.color.card_stroke))
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(0, ctx.px(R.dimen.ui_card_gap), 0, ctx.px(R.dimen.ui_card_gap)) }
    }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight)

    fun toast(ctx: Context, s: String, long: Boolean = false) {
        Toast.makeText(ctx, s, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }

    fun choose(a: Activity, title: String, labels: List<String>, current: Int, cb: (Int) -> Unit) {
        AlertDialog.Builder(a)
            .setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), current) { d, which -> cb(which); d.dismiss() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** The title of a pop-up, centred (the system title is left aligned). */
    fun centeredTitle(a: Activity, title: String): TextView = text(a, title, a.sp(R.dimen.ui_dialog_title_text), bold = true).apply {
        gravity = Gravity.CENTER
        setPadding(a.px(R.dimen.ui_dialog_title_pad_side), a.px(R.dimen.ui_dialog_title_pad_top), a.px(R.dimen.ui_dialog_title_pad_side), a.px(R.dimen.ui_dialog_title_pad_bottom))
    }

    /** A small (i) that opens [text] in a pop-up: help text kept off the screen until it is wanted. */
    fun infoButton(a: Activity, text: String): TextView = text(a, "ⓘ", a.sp(R.dimen.ui_info_text), secondary = true).apply {
        gravity = Gravity.CENTER
        minWidth = a.dp(44); minHeight = a.dp(44)
        contentDescription = Loc.str(a, R.string.info_desc)
        isClickable = true
        setOnClickListener { AlertDialog.Builder(a).setMessage(text).setPositiveButton(android.R.string.ok, null).show() }
    }

    /**
     * Auto start / auto release / timers need "alarms and reminders". Without it they can be minutes late: say so before it is used.
     * [onContinue] = go on anyway (also when the permission is there or the warning was switched off), [onAbort] = do not.
     */
    fun warnExactAlarm(a: Activity, onContinue: () -> Unit, onAbort: () -> Unit) {
        val prefs = a.getSharedPreferences("ui", Context.MODE_PRIVATE)
        if (Scheduler.canExact(a) || prefs.getBoolean("exact_warn_off", false)) { onContinue(); return }
        val dont = android.widget.CheckBox(a).apply { text = Loc.str(a, R.string.exact_warn_dont) }
        val box = vbox(a).apply { setPadding(a.px(R.dimen.ui_warn_pad), a.px(R.dimen.ui_warn_pad), a.px(R.dimen.ui_warn_pad), a.dp(8)) }
        var dialog: AlertDialog? = null
        box.addView(text(a, Loc.str(a, R.string.exact_warn_msg), a.sp(R.dimen.ui_warn_text)).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, a.dp(8)) }, lp())
        box.addView(button(a, Loc.str(a, R.string.exact_warn_open)) {
            dialog?.dismiss()
            try { a.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + a.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { toast(a, e.javaClass.simpleName, true) }
            onAbort()
        })
        box.addView(button(a, Loc.str(a, R.string.exact_warn_continue)) {
            dialog?.dismiss()
            if (dont.isChecked) prefs.edit().putBoolean("exact_warn_off", true).apply()
            onContinue()
        })
        box.addView(dont, android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.END })
        dialog = AlertDialog.Builder(a, R.style.AppDialogCompact)
            .setView(android.widget.ScrollView(a).apply { addView(box) }) // scrolls: large text / split screen must not hide "continue"
            .setOnCancelListener { onAbort() }
            .show()
        fitDialogWidth(a, dialog)
    }

    /** Width of every pop-up made by the app: up to ui_dialog_max_width and ui_dialog_screen_percent (res/values/ui_metrics.xml). Height follows the content. */
    fun fitDialogWidth(a: Activity, d: android.app.Dialog) {
        val percent = a.resources.getInteger(R.integer.ui_dialog_screen_percent)
        val w = minOf(a.px(R.dimen.ui_dialog_max_width), a.resources.displayMetrics.widthPixels * percent / 100)
        d.window?.setLayout(w, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    /** show() for a message pop-up (confirmations): the same width as the other pop-ups instead of the system width. */
    fun showCompact(a: Activity, b: AlertDialog.Builder): AlertDialog = b.show().also { fitDialogWidth(a, it) }

    /** A pop-up with one button per entry (what setItems showed). Plain buttons in a column, not a ListView, so they look like the other pop-ups. */
    fun pickList(a: Activity, title: String, labels: List<String>, withCancel: Boolean = false, onPick: (Int) -> Unit) {
        val side = a.px(R.dimen.ui_dialog_list_pad_side)
        val vert = a.px(R.dimen.ui_dialog_list_pad_vert)
        val box = vbox(a).apply { setPadding(side, vert, side, vert) }
        var dialog: AlertDialog? = null
        labels.forEachIndexed { i, label -> box.addView(button(a, label) { dialog?.dismiss(); onPick(i) }) }
        val b = AlertDialog.Builder(a, R.style.AppDialogCompact).setCustomTitle(centeredTitle(a, title)).setView(android.widget.ScrollView(a).apply { addView(box) })
        if (withCancel) b.setNegativeButton(android.R.string.cancel, null)
        dialog = b.show()
        fitDialogWidth(a, dialog)
    }

    fun openAccessSettings(a: Activity) {
        try {
            // NEW_TASK: the widget tap screen removes its own task when it finishes; the settings screen
            // must not be part of that task (it used to disappear right after opening).
            a.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            toast(a, e.javaClass.simpleName + ": " + e.message, true)
        }
    }

    /** A time for display: the clock time today, the date and the time on another day. */
    fun clockText(ctx: Context, millis: Long): String {
        val d = Date(millis)
        val sameDay = Calendar.getInstance().apply { timeInMillis = millis }.let { t ->
            val n = Calendar.getInstance()
            t.get(Calendar.YEAR) == n.get(Calendar.YEAR) && t.get(Calendar.DAY_OF_YEAR) == n.get(Calendar.DAY_OF_YEAR)
        }
        val f = if (sameDay) java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
        else java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
        return f.format(d)
    }

    /** "Until ..." time of a release. */
    fun untilText(ctx: Context, millis: Long): String = Loc.str(ctx, R.string.until_time, clockText(ctx, millis))

    /** Label of a "turn on when" setting (Profile.startDelay). */
    fun startLabel(ctx: Context, d: Int): String = when (d) {
        Dur.NONE -> Loc.str(ctx, R.string.start_now)
        Dur.ASK -> Loc.str(ctx, R.string.start_ask)
        Dur.ASK_TIME -> Loc.str(ctx, R.string.start_time_every)
        30 -> Loc.str(ctx, R.string.start_30)
        60 -> Loc.str(ctx, R.string.start_60)
        120 -> Loc.str(ctx, R.string.start_120)
        else -> Loc.str(ctx, R.string.start_minutes, d)
    }

    fun durationLabel(ctx: Context, d: Int): String = when (d) {
        Dur.ASK -> Loc.str(ctx, R.string.duration_ask)
        Dur.NONE -> Loc.str(ctx, R.string.duration_none)
        Dur.ASK_TIME -> Loc.str(ctx, R.string.duration_time_every)
        30 -> Loc.str(ctx, R.string.duration_30)
        60 -> Loc.str(ctx, R.string.duration_60)
        120 -> Loc.str(ctx, R.string.duration_120)
        else -> Loc.str(ctx, R.string.duration_minutes, d)
    }
}

/** Turning a profile on / off from the widget, the main screen or the notification. */
/** A screen that asks before it is left with unsaved changes: the header arrow calls [leave]. */
interface BackGuard { fun leave() }

object Flow {
    /** true while a tap on a widget / on a profile icon is handled: a successful switch then gives the profile's vibration. */
    @Volatile var vibrateOnSwitch = false

    /**
     * While a "turn on later" tap is handled: the planned start time of that profile. The release is counted from it, not
     * from the tap. Kept per profile, so a dialog left open for one profile cannot leak its start time into another tap.
     */
    private val plannedStart = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** the moment the profile will be on from: the planned start, or now */
    private fun startBase(p: Profile): Long = plannedStart[p.id] ?: System.currentTimeMillis()

    private fun rel(p: Profile, minutes: Int): Long = startBase(p) + minutes * 60_000L

    fun toggle(a: Activity, p: Profile, onDone: () -> Unit) {
        if (Store.state(a).activeId == p.id) {
            val r = Engine.release(a, Reason.USER)
            if (!r.ok || r.message != null) Ui.toast(a, r.message ?: "", true)
            if (r.ok) Settle.begin(a, if (vibrateOnSwitch && p.tapVibe) Settle.Tick.OFF else Settle.Tick.NONE)
            onDone()
        } else start(a, p, onDone)
    }

    fun start(a: Activity, p: Profile, onDone: () -> Unit) {
        if (!Engine.hasAccess(a)) {
            Ui.toast(a, Loc.str(a, R.string.err_no_access), true)
            Ui.openAccessSettings(a)
            onDone()
            return
        }
        // a planned turn-on of this profile is waiting: tapping it again cancels the plan
        if (Schedules.onceFor(a, p.id) != null) {
            Schedules.cancelOnce(a, p.id)
            Ui.toast(a, Loc.str(a, R.string.start_cancelled, p.name), true)
            onDone()
            return
        }
        val done = { plannedStart.remove(p.id); onDone() }
        if (p.startDelay == Dur.NONE) chooseRelease(a, p, done)
        else chooseStart(a, p, done) { at -> // at = 0: right away
            if (at > 0L) plannedStart[p.id] = at
            chooseRelease(a, p, done)
        }
    }

    private fun chooseRelease(a: Activity, p: Profile, onDone: () -> Unit) {
        when (p.duration) {
            Dur.ASK -> ask(a, p, onDone)
            Dur.NONE -> go(a, p, 0L, onDone)
            Dur.ASK_TIME -> pickTime(a, p, onDone)
            else -> go(a, p, rel(p, p.duration), onDone)
        }
    }

    /** When to turn on: [onPick] gets the start time, 0 = right away. */
    private fun chooseStart(a: Activity, p: Profile, onDone: () -> Unit, onPick: (Long) -> Unit) {
        when (p.startDelay) {
            Dur.ASK -> askStart(a, onDone, onPick)
            Dur.ASK_TIME -> pickTimeAt(a, onDone, onPick = onPick)
            else -> onPick(System.currentTimeMillis() + p.startDelay * 60_000L)
        }
    }

    private fun askStart(a: Activity, onDone: () -> Unit, onPick: (Long) -> Unit) {
        TimeChooser.show(a, Loc.str(a, R.string.start_ask_title), TimeChooser.Kind.START, null, false, onCancel = onDone) { code ->
            when (code) {
                Dur.NONE -> onPick(0L)
                Dur.ASK_TIME -> pickTimeAt(a, onDone, onPick = onPick)
                else -> onPick(System.currentTimeMillis() + code * 60_000L)
            }
        }
    }

    /** "5", "90" = minutes, "1:30" = 1 h 30 min. null = not a usable number (1 minute .. 7 days). */
    fun parseMinutes(text: String): Int? {
        val t = text.trim()
        val m = if (':' in t) {
            val parts = t.split(':')
            val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
            val mi = parts.getOrNull(1)?.toIntOrNull() ?: return null
            if (parts.size != 2) return null
            h * 60 + mi
        } else t.toIntOrNull() ?: return null
        return if (m in 1..Dur.MAX_MINUTES) m else null
    }

    private fun ask(a: Activity, p: Profile, onDone: () -> Unit) {
        val remember = android.widget.CheckBox(a).apply { text = Loc.str(a, R.string.ask_dont_again) }

        // a fixed length (minutes, 0 = no limit): with the tick, it is kept for next time after one more confirmation
        fun pickDuration(minutes: Int) {
            if (!remember.isChecked) { go(a, p, if (minutes == 0) 0L else rel(p, minutes), onDone); return }
            val label = if (minutes == 0) Ui.durationLabel(a, Dur.NONE) else Ui.durationLabel(a, minutes)
            AlertDialog.Builder(a)
                .setMessage(Loc.str(a, R.string.ask_dont_again_confirm, label))
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    Store.upsert(a, p.copy(duration = if (minutes == 0) Dur.NONE else minutes))
                    Widgets.updateAll(a)
                    go(a, p, if (minutes == 0) 0L else rel(p, minutes), onDone)
                }
                .setNegativeButton(android.R.string.cancel) { _, _ -> ask(a, p, onDone) } // back to the question
                .setOnCancelListener { ask(a, p, onDone) }
                .let { Ui.showCompact(a, it) }
        }

        TimeChooser.show(a, p.titlePrefix() + p.name, TimeChooser.Kind.RELEASE, null, false,
            footer = { box ->
                // bottom right: "do not ask again" (the dialog is built again after a history delete: take the tick out of the old one)
                (remember.parent as? ViewGroup)?.removeView(remember)
                box.addView(remember, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    gravity = Gravity.END; topMargin = a.dp(8)
                })
            },
            onCancel = onDone,
            subtitle = Loc.str(a, R.string.duration_menu_hint),
        ) { code ->
            when (code) {
                Dur.ASK_TIME -> {
                    if (remember.isChecked) Ui.toast(a, Loc.str(a, R.string.ask_time_not_saved), true)
                    pickTime(a, p, onDone)
                }
                else -> pickDuration(code) // 0 = no limit, else minutes
            }
        }
    }

    private fun pickTime(a: Activity, p: Profile, onDone: () -> Unit) = pickTimeAt(a, onDone, plannedStart[p.id]) { go(a, p, it, onDone) }

    /** [from] = the moment the picked time must come after (a release: the planned start); null = now */
    fun pickTimeAt(a: Activity, onDone: () -> Unit, from: Long? = null, onPick: (Long) -> Unit) {
        val now = Calendar.getInstance().apply { if (from != null) timeInMillis = from }
        var chosen = false
        val dlg = TimePickerDialog(
            a,
            { _, h, m ->
                chosen = true
                // today if that time is still ahead, otherwise the next day. A time that does not exist on a day (the hour skipped
                // when the clock goes forward) is moved by Calendar, so it is checked for each day and that day is skipped
                val base = from ?: System.currentTimeMillis() // read once: the days are counted from the same moment
                fun candidate(dayOffset: Int): Calendar? = Calendar.getInstance().apply {
                    timeInMillis = base
                    add(Calendar.DAY_OF_YEAR, dayOffset)
                    set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }.takeIf { it.get(Calendar.HOUR_OF_DAY) == h && it.get(Calendar.MINUTE) == m }
                // the next day (within a week) on which that time exists and is still ahead
                val c = (0..7).firstNotNullOfOrNull { off -> candidate(off)?.takeIf { it.timeInMillis > base + 1000 } }
                if (c == null) {
                    Ui.toast(a, Loc.str(a, R.string.duration_datetime_invalid), true)
                    onDone()
                } else onPick(c.timeInMillis)
            },
            (now.get(Calendar.HOUR_OF_DAY) + 1) % 24, 0,
            android.text.format.DateFormat.is24HourFormat(a),
        )
        dlg.setOnDismissListener { if (!chosen) onDone() }
        dlg.show()
    }

    private fun go(a: Activity, p: Profile, expiresAt: Long, onDone: () -> Unit) {
        // an auto release or a planned start needs the exact alarm permission: warn first (the choice is not lost: abort = nothing is turned on)
        if ((expiresAt > 0L || (plannedStart[p.id] ?: 0L) > 0L) && !Scheduler.canExact(a)) {
            Ui.warnExactAlarm(a, {
                // the time was worked out before the dialog: if it has passed while the dialog was open, do not turn on with an expired end
                val now = System.currentTimeMillis()
                val planned = plannedStart[p.id] ?: 0L
                if (expiresAt in 1L..(now + 1000) || planned in 1L..(now + 1000)) {
                    plannedStart.remove(p.id)
                    Ui.toast(a, Loc.str(a, R.string.duration_datetime_past), true)
                    onDone()
                } else goNow(a, p, expiresAt, onDone)
            }, { plannedStart.remove(p.id); onDone() })
            return
        }
        goNow(a, p, expiresAt, onDone)
    }

    private fun goNow(a: Activity, p: Profile, expiresAt: Long, onDone: () -> Unit) {
        // "turn on later": only the plan is saved now; Schedules turns the profile on at that time
        val at = plannedStart.remove(p.id) ?: 0L
        if (at > 0L) {
            // last check: a release that is not after the planned start would silently cancel the plan
            if (expiresAt != 0L && expiresAt <= at) {
                Ui.toast(a, Loc.str(a, R.string.duration_datetime_past), true)
                onDone()
                return
            }
            Schedules.planOnce(a, p.id, at, expiresAt)
            Ui.toast(a, Loc.str(a, R.string.start_planned, p.name, Ui.clockText(a, at)), true)
            onDone()
            return
        }
        // The tick is given when the device has settled (Settle), not after a fixed time. Unverified guess for the old
        // "no tick when switching from one profile to another": the system applies the change asynchronously and cancels
        // a vibration that is running meanwhile.
        val r = Engine.activate(a, p, expiresAt)
        if (r.ok) Settle.begin(a, if (vibrateOnSwitch && p.tapVibe) Settle.Tick.ON else Settle.Tick.NONE)
        if (!r.ok || r.message != null) Ui.toast(a, r.message ?: "", true)
        if (!r.ok && r.needAccess) Ui.openAccessSettings(a)
        if (r.ok) nagPermissions(a, p)
        onDone()
    }

    /**
     * The profile works without these, but part of it does not (no "on" notification / no Bluetooth media
     * switching). Point to the permission screen - at most once a day, so it is not a nuisance.
     */
    private fun nagPermissions(a: Activity, p: Profile) {
        val needNotif = a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        val needBt = p.dnd == Dnd.PRIORITY && p.mediaOnBt && !p.media && !Bt.hasConnectPermission(a)
        if (!needNotif && !needBt) return
        val prefs = a.getSharedPreferences("ui", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("permNag", 0L) < 24 * 3600_000L) return
        prefs.edit().putLong("permNag", now).apply()
        Ui.toast(a, Loc.str(a, R.string.perm_nag), true)
        try {
            a.startActivity(Intent(a, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { /* the toast was shown; nothing else to do */ }
    }
}

fun Context.isNight(): Boolean =
    (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
