package io.github.ghghuser.correctmode

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

/** Main screen = the profiles (two tabs). Everything else lives behind the gear icon (SettingsActivity). */
class MainActivity : Activity() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Loc.wrap(newBase))

    private lateinit var content: LinearLayout
    private var tab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = try { getSharedPreferences("ui", MODE_PRIVATE).getInt("tab", 0).coerceIn(0, 1) } catch (e: Exception) { 0 }
        content = Ui.vbox(this).apply { setPadding(dp(16), dp(4), dp(16), dp(24)) }
        val gear = Ui.headerButton(this, "⚙", s(R.string.settings_title)) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        setContentView(Ui.screen(this, s(R.string.app_name), false, content, listOf(gear)))
        if (savedInstanceState == null) askFirstTime()
    }

    override fun onResume() {
        super.onResume()
        tab = try { getSharedPreferences("ui", MODE_PRIVATE).getInt("tab", tab).coerceIn(0, 1) } catch (e: Exception) { tab }
        val t0 = SystemClock.elapsedRealtime()
        Engine.reconcile(this)
        Schedules.reschedule(this) // safety net: keeps the timer alarm in step with the profiles
        // diagnostics only (Settings): where the time goes when this screen comes back
        Store.setPerf(this, "check", SystemClock.elapsedRealtime() - t0)
        rebuild()
        Settle.listener = { rebuild() } // a switch that settles while this screen is open redraws it (ends the greyed look)
    }

    override fun onPause() {
        Settle.listener = null
        super.onPause()
    }

    private fun s(id: Int, vararg a: Any): String = getString(id, *a)

    // ---- first start: ask for the permissions that are still missing -----------------------

    private fun askFirstTime() {
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        if (prefs.getBoolean("askedPerms", false)) return
        prefs.edit().putBoolean("askedPerms", true).apply()
        val missing = missingRuntime()
        if (missing.isEmpty() && Engine.hasAccess(this)) return
        // the very first notice of the app: the plain system look (not the app's card colours)
        AlertDialog.Builder(this, if (isNight()) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setTitle(s(R.string.perm_first_title))
            .setMessage(s(R.string.perm_first_body))
            .setPositiveButton(s(R.string.perm_first_go)) { _, _ ->
                if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1) else openAccessIfMissing()
            }
            .setNegativeButton(s(R.string.perm_first_later), null)
            .show()
    }

    private fun missingRuntime(): List<String> =
        listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.BLUETOOTH_CONNECT)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    private fun openAccessIfMissing() { if (!Engine.hasAccess(this)) Ui.openAccessSettings(this) }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Engine.reconcile(this)
        rebuild()
        if (requestCode == 1) openAccessIfMissing() // next step of the first-start flow
    }

    // ---- screen ---------------------------------------------------------------------------

    private fun rebuild() {
        val t0 = SystemClock.elapsedRealtime()
        content.removeAllViews()
        addNoAccessBanner()
        addStatus()
        addPending()
        addProfiles()
        // diagnostics only: every rebuild (coming back, switching the tab, ...) is measured, the last one is shown in Settings
        Store.setPerf(this, "list", SystemClock.elapsedRealtime() - t0)
    }

    private fun addNoAccessBanner() {
        if (Engine.hasAccess(this)) return
        val card = Ui.card(this)
        card.addView(Ui.text(this, "⚠️ " + s(R.string.perm_dnd_hint), 14f))
        card.addView(Ui.button(this, s(R.string.fix)) { Ui.openAccessSettings(this) })
        content.addView(card)
    }

    /** planned turn-ons ("30 minutes later"): shown with a button to cancel the plan */
    private fun addPending() {
        for (o in Schedules.onceList(this)) {
            val p = Store.profile(this, o.id) ?: continue
            val card = Ui.card(this)
            card.addView(Ui.text(this, s(R.string.pending_title), 13f, secondary = true))
            card.addView(Ui.text(this, p.name, 16f, bold = true))
            card.addView(Ui.text(this, s(R.string.pending_at, Ui.clockText(this, o.at)), 14f))
            card.addView(Ui.button(this, s(R.string.pending_cancel)) {
                // it may have been carried out meanwhile: then there is nothing to cancel, just show the current state
                if (Schedules.onceFor(this, o.id) != null) Schedules.cancelOnce(this, o.id)
                rebuild()
            })
            content.addView(card)
        }
    }

    private fun addStatus() {
        val st = Store.state(this)
        val p = Store.profile(this, st.activeId)
        val card = Ui.card(this)
        card.addView(Ui.text(this, s(R.string.status_title), 13f, secondary = true))
        if (p == null) {
            // as tall as the row of a profile (icon 60 dp), so the card does not jump when a profile is turned on
            card.addView(Ui.hbox(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(60)
                addView(Ui.text(this@MainActivity, s(R.string.status_none), 18f, bold = true))
            })
        } else {
            val head = Ui.hbox(this)
            head.addView(Widgets.preview(this, p, true, 48))
            val col = Ui.vbox(this).apply { setPadding(dp(12), 0, 0, 0) }
            col.addView(Ui.text(this, p.name, 18f, bold = true))
            val until = if (st.expiresAt > 0) Ui.untilText(this, st.expiresAt) else s(R.string.no_limit)
            col.addView(Ui.text(this, until, 14f))
            head.addView(col)
            card.addView(head)
            card.addView(Ui.text(this, Describe.detail(this, p), 13f, secondary = true))
            if (st.btMedia && p.dnd == Dnd.PRIORITY && p.mediaOnBt) card.addView(Ui.text(this, s(R.string.status_bt_media), 13f))
            card.addView(Ui.button(this, s(R.string.release)) {
                val r = Engine.release(this, Reason.USER)
                if (!r.ok || r.message != null) Ui.toast(this, r.message ?: "", true)
                rebuild()
            })
        }
        content.addView(card)
    }

    private fun addProfiles() {
        val head = Ui.hbox(this)
        head.addView(Ui.text(this, s(R.string.profiles_title), 18f, bold = true), Ui.lp(0, weight = 1f))
        // the templates tab is read-only: new profiles always go to the left tab, so the button is greyed there.
        // The app button background / text colour have no disabled state, so the grey look is set by alpha (same 0.4 as the wizard).
        head.addView(Ui.button(this, s(R.string.add)) { chooseHowToAdd() }.apply {
            isEnabled = tab != 1
            alpha = if (isEnabled) 1f else 0.4f
        })
        content.addView(head)
        content.addView(Ui.text(this, s(R.string.profiles_hint), 12f, secondary = true))

        content.addView(Ui.tabBar(this, listOf(Store.tabName(this, 0), Store.tabName(this, 1)), tab, { i ->
            tab = i
            try { getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("tab", i).apply() } catch (e: Exception) { }
            rebuild()
        }) { i ->
            Ui.promptText(this, s(R.string.tab_rename_title), s(R.string.tab_rename_hint), Store.rawTabName(this, i) ?: "", 20) { name ->
                Store.setTabName(this, i, name)
                rebuild()
            }
        })
        content.addView(Ui.text(this, s(if (tab == 1) R.string.tab_hint_presets else R.string.tab_hint), 11f, secondary = true))
        content.addView(Ui.text(this, s(R.string.main_hint), 11f, secondary = true))
        content.addView(Ui.text(this, s(R.string.legend), 11f, secondary = true).apply { setPadding(0, dp(4), 0, dp(2)) })

        val activeId = Store.state(this).activeId
        val list = Store.profiles(this).filter { it.tab == tab }
        if (list.isEmpty()) content.addView(Ui.text(this, s(R.string.tab_empty), 13f, secondary = true).apply { setPadding(0, dp(12), 0, dp(12)) })
        for (p in list) content.addView(profileCard(p, p.id == activeId))
        content.addView(Ui.text(this, s(R.string.widget_howto), 12f, secondary = true))
    }

    /** A tap on the icon of a profile: same as a widget tap (greyed until the change has settled, the profile's tick). */
    private fun switchFromApp(p: Profile) {
        if (Store.busyUntil(this) > System.currentTimeMillis()) return // the previous switch is still being applied
        Store.setBusyUntil(this, System.currentTimeMillis() + 4000L) // cut short by Settle when it has settled
        Flow.vibrateOnSwitch = true
        Scheduler.scheduleRedraw(applicationContext, 5000L) // safety net if the process dies while a dialog is open
        Widgets.updateAll(this)
        rebuild() // the icons of this screen are greyed too (also while a duration dialog is open)
        Flow.toggle(this, p) {
            Flow.vibrateOnSwitch = false
            Settle.endIfIdle(this)
            rebuild()
        }
    }

    /** Icon = turn on / off. Text area = edit (long press: menu). Right column = move up / down (inside the tab). */
    private fun profileCard(p: Profile, active: Boolean): View {
        val card = Ui.card(this, active)
        val row = Ui.hbox(this)
        row.gravity = Gravity.TOP

        // greyed (and taps ignored) while a switch is still being applied, like the widgets
        val busy = Store.busyUntil(this) > System.currentTimeMillis()
        val icon = Widgets.preview(this, p, active, 60, dim = busy)
        icon.contentDescription = p.name + ": " + s(if (active) R.string.release else R.string.turn_on)
        icon.setOnClickListener { switchFromApp(p) }
        row.addView(icon, Ui.lp(dp(60), dp(60)))

        val col = Ui.vbox(this).apply { setPadding(dp(12), 0, dp(8), 0) }
        col.addView(Ui.text(this, p.name, 16f, bold = true))
        // scrolls if large text makes it wider. A scroll view swallows taps and never calls its own click listener, so the
        // chips (its child) take the tap / long press (before, a tap on this row did nothing and the editor did not open).
        col.addView(android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true // the chip row is as wide as the screen: the empty part right of the last chip takes the tap too
            addView(Ui.chipsView(this@MainActivity, p).apply {
                // the chips take the touch (not col), so they need their own pressed state
                setBackgroundResource(R.drawable.row_press)
                setOnClickListener { edit(p) }
                setOnLongClickListener { showMenu(p); true }
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        col.addView(Ui.text(this, Describe.summary(this, p), 12f, secondary = true))
        val extra = listOfNotNull(s(R.string.duration_label) + ": " + Ui.durationLabel(this, p.duration), Ui.timerLabel(this, p)).joinToString("  ")
        col.addView(Ui.text(this, extra, 12f, secondary = true))
        // pressed feedback right away (the tap used to show nothing until the editor appeared)
        col.setBackgroundResource(R.drawable.row_press)
        col.setOnClickListener { edit(p) }
        col.setOnLongClickListener { showMenu(p); true }
        row.addView(col, Ui.lp(0, weight = 1f))

        val arrows = Ui.vbox(this).apply { gravity = Gravity.CENTER_HORIZONTAL }
        fun arrow(symbol: String, desc: String, topGap: Int, onClick: () -> Unit) {
            arrows.addView(Ui.button(this, symbol, onClick).apply {
                minWidth = 0; minHeight = 0; setPadding(0, 0, 0, 0); contentDescription = desc
            }, Ui.lp(dp(48), dp(40)).apply { topMargin = dp(topGap) })
        }
        arrow("▲", s(R.string.move_up), 0) { Store.move(this, p.id, -1); Widgets.updateAll(this); rebuild() }
        arrow("▼", s(R.string.move_down), 4) { Store.move(this, p.id, +1); Widgets.updateAll(this); rebuild() }
        row.addView(arrows)
        card.addView(row)
        return card
    }

    private fun edit(p: Profile) {
        startActivity(Intent(this, ProfileEditActivity::class.java).putExtra("id", p.id))
    }

    private fun showMenu(p: Profile) {
        val items = arrayOf(s(R.string.menu_edit), s(R.string.menu_copy), s(R.string.delete))
        AlertDialog.Builder(this, R.style.AppDialogCompact).setTitle(p.titlePrefix() + p.name).setItems(items) { _, which ->
            when (which) {
                0 -> edit(p)
                1 -> { ProfileOps.copy(this, p); tab = 0; rebuild() }
                else -> AlertDialog.Builder(this)
                    .setMessage(s(R.string.delete_confirm, p.name))
                    .setPositiveButton(s(R.string.delete)) { _, _ -> ProfileOps.delete(this, p); rebuild() }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }.show()
    }

    private fun chooseHowToAdd() {
        // a new profile always goes to the left tab (your own)
        val items = arrayOf(s(R.string.add_manual), s(R.string.add_wizard), s(R.string.add_pattern))
        AlertDialog.Builder(this, R.style.AppDialogCompact).setTitle(s(R.string.add_choose_title)).setItems(items) { _, which ->
            tab = 0
            try { getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("tab", 0).apply() } catch (e: Exception) { }
            when (which) {
                0 -> startActivity(Intent(this, ProfileEditActivity::class.java).putExtra("tab", 0))
                1 -> startActivity(Intent(this, WizardActivity::class.java))
                else -> choosePattern()
            }
        }.show()
    }

    private fun choosePattern() {
        val names = Patterns.NAMES.map { s(it) }.toTypedArray()
        AlertDialog.Builder(this, R.style.AppDialogCompact).setTitle(s(R.string.add_pattern_title)).setItems(names) { _, i ->
            startActivity(Intent(this, ProfileEditActivity::class.java).putExtra("pattern", i))
        }.setNegativeButton(android.R.string.cancel, null).show()
    }

}
