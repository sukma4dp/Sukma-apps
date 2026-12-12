package com.fallahibagaskara.museswitcher

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.text.InputType
import kotlinx.coroutines.delay
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Single-activity app: dashboard, account WebViews, account management,
 * cookie tutorial, group chats. Screens are built programmatically (Ui.kt)
 * and swapped into one container; group-chat WebViews live in a layer
 * behind the UI while a round runs, attached at real size so Chromium
 * does not throttle them.
 */
class MainActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var ui: Ui
    private lateinit var store: AppStore
    private lateinit var webViews: WebViewManager
    private lateinit var engine: GroupEngine

    private lateinit var webLayer: FrameLayout
    private lateinit var uiLayer: FrameLayout

    private sealed class Screen {
        object Dashboard : Screen()
        object AddAccount : Screen()
        object Manage : Screen()
        object Tutorial : Screen()
        object Groups : Screen()
        data class Account(val id: String) : Screen()
        data class Thread(val groupId: String) : Screen()
        data class GroupSettings(val groupId: String?) : Screen() // null = new
    }

    private var screen: Screen = Screen.Dashboard
    private var manageSelected = mutableSetOf<String>()
    // Thread screen pieces kept across streaming updates, so the composer
    // draft and scroll position are never rebuilt under the user.
    private var threadMessages: LinearLayout? = null
    private var threadScroll: ScrollView? = null
    private var threadComposer: EditText? = null
    private var threadChips: LinearLayout? = null
    private var threadActions: LinearLayout? = null
    private val chipTargets = mutableSetOf<String>()
    private var chipAuto = false
    private var chipGroupId: String? = null

    private var pendingExport: String? = null
    private var pendingExportName: String = "sukma-switcher-backup.sukmabackup"
    private var pendingExportType: String = "application/octet-stream"
    private var lockLayer: FrameLayout? = null
    private var locked = false
    private var backgroundedAt: Long = 0L
    private var webFileCallback: ValueCallback<Array<Uri>>? = null
    // Login popup overlay (window.open / target=_blank, BUG 2): the layer and
    // the one popup currently shown in it, if any.
    private var popupLayer: FrameLayout? = null
    private var activePopupAccountId: String? = null
    private var activePopupView: WebView? = null
    // Anti-phishing host labels (auth-flow containment keeps unknown IdP
    // hosts in-app, so the current host is always on screen): one in the
    // popup bar, one under the account bar. Host only, never a full URL.
    private var popupHostLabel: TextView? = null
    private var accountHostLabel: TextView? = null
    private var accountHostAccountId: String? = null

    companion object {
        private const val REQ_IMPORT_FILE = 41
        private const val REQ_EXPORT_FILE = 42
        private const val REQ_WEB_FILE = 43
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        store = AppStore(this)

        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            setContentView(blockingScreen())
            return
        }
        // Finish last process's account deletions BEFORE touching any
        // profile: deleteProfile is only clean for untouched profiles.
        val pending = store.pendingProfileDeletions()
        if (pending.isNotEmpty()) {
            val remaining = mutableListOf<String>()
            for (id in pending) {
                try {
                    ProfileStore.getInstance().deleteProfile(id)
                } catch (e: IllegalStateException) {
                    remaining.add(id) // try again next startup
                } catch (e: Exception) { /* gone or unknown: drop it */ }
            }
            store.setPendingProfileDeletions(remaining)
        }

        webViews = WebViewManager(this, store, Scripts(this), scope)
        webViews.quota = QuotaService(store, scope) { refreshSoft() }
        engine = GroupEngine(store, webViews, scope) { refreshSoft() }
        engine.onMountChanged = { syncWebLayer() }
        webViews.protectedIds = {
            val ids = mutableSetOf<String>()
            (screen as? Screen.Account)?.let { ids.add(it.id) }
            store.accounts.forEach { acc ->
                val v = webViews.existing(acc.id)
                if (v != null && engine.mountedWebViews.any { it === v }) ids.add(acc.id)
            }
            ids
        }
        webViews.onRendererGone = { id ->
            if ((screen as? Screen.Account)?.id == id) {
                toast("Halaman akun itu diambil alih Android. Membuka lagi…")
                show(Screen.Account(id))
            }
        }
        webViews.fileChooserHandler = { callback, params -> openWebFileChooser(callback, params) }
        webViews.onPopupOpened = { accountId, popup -> showPopup(accountId, popup) }
        webViews.onPopupClosed = { accountId, popup -> hidePopup(accountId, popup) }
        webViews.onHostChanged = { accountId, view, host ->
            if (view === activePopupView) {
                popupHostLabel?.text = host?.let { "Masuk \u00b7 $it" } ?: "Masuk"
            } else if (accountId == accountHostAccountId) {
                accountHostLabel?.text = host ?: ""
            }
        }

        webLayer = FrameLayout(this)
        uiLayer = FrameLayout(this)
        popupLayer = FrameLayout(this).apply { visibility = View.GONE }
        val root = FrameLayout(this)
        root.setBackgroundColor(ui.bg)
        root.addView(webLayer, FrameLayout.LayoutParams(ui.match, ui.match))
        root.addView(uiLayer, FrameLayout.LayoutParams(ui.match, ui.match))
        root.addView(popupLayer, FrameLayout.LayoutParams(ui.match, ui.match))
        lockLayer = FrameLayout(this).apply { visibility = View.GONE }
        root.addView(lockLayer, FrameLayout.LayoutParams(ui.match, ui.match))
        setContentView(root)
        if (Build.VERSION.SDK_INT >= 33) {
            try { requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 51) } catch (e: Exception) {}
        }
        show(Screen.Dashboard)
        if (PinLock.isEnabled(this)) showLock()
    }

    override fun onPause() {
        super.onPause()
        backgroundedAt = System.currentTimeMillis()
    }

    override fun onResume() {
        super.onResume()
        if (PinLock.isEnabled(this) && !locked && backgroundedAt > 0 &&
            System.currentTimeMillis() - backgroundedAt > 60_000) showLock()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // A login popup closes first; only then does Back mean "leave the page".
        if (locked) return
        val popupId = activePopupAccountId
        if (popupId != null) { webViews.closePopup(popupId); return }
        when (val s = screen) {
            Screen.Dashboard -> super.onBackPressed()
            is Screen.Account -> {
                val view = webViews.existing(s.id)
                if (view != null && view.canGoBack()) view.goBack() else show(Screen.Dashboard)
            }
            is Screen.Thread -> show(Screen.Groups)
            is Screen.GroupSettings ->
                if (s.groupId != null) show(Screen.Thread(s.groupId)) else show(Screen.Groups)
            Screen.Tutorial -> show(Screen.AddAccount)
            else -> show(Screen.Dashboard)
        }
    }

    // ---- Blocking screen: no multi-profile, no app (never cookie-swap) ----

    private fun blockingScreen(): View {
        val pkg = WebViewCompat.getCurrentWebViewPackage(this)
        val version = pkg?.versionName ?: "unknown"
        val name = pkg?.packageName ?: "unknown"
        return ui.page(
            ui.spacer(48),
            ui.title("WebView perlu diperbarui"),
            ui.spacer(14),
            ui.label(
                "Sukma Switcher menyimpan tiap akun di profil browser terpisah, " +
                    "yang butuh Multi-Profile API di Android System WebView terbaru. " +
                    "WebView perangkat ini tidak mendukungnya, dan aplikasi tidak akan " +
                    "beralih ke cara tukar cookie — cara itulah yang membuat login tercampur."
            ),
            ui.spacer(14),
            ui.cardView(ui.column(
                ui.mutedLabel("Paket WebView saat ini"),
                ui.label(name, 15f, ui.text, true),
                ui.spacer(6),
                ui.mutedLabel("Versi"),
                ui.label(version, 15f, ui.text, true)
            )),
            ui.spacer(18),
            ui.button("Perbarui Android System WebView", primary = true) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW,
                        Uri.parse("market://details?id=com.google.android.webview")))
                } catch (e: Exception) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.webview")))
                    } catch (e2: Exception) { toast("Tidak ada toko aplikasi atau browser di perangkat ini.") }
                }
            },
            ui.spacer(12),
            ui.mutedLabel(
                "Di sebagian HP, WebView berasal dari Chrome — perbarui Chrome " +
                    "jika toko aplikasi bilang WebView sudah terbaru. Lalu buka lagi Sukma Switcher."
            )
        )
    }

    // ---- Screen plumbing ----

    private fun show(s: Screen) {
        screen = s
        threadMessages = null; threadScroll = null; threadComposer = null
        threadChips = null; threadActions = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        uiLayer.removeAllViews()
        val view = when (s) {
            Screen.Dashboard -> dashboardScreen()
            Screen.AddAccount -> addAccountScreen()
            Screen.Manage -> manageScreen()
            Screen.Tutorial -> tutorialScreen()
            Screen.Groups -> groupsScreen()
            is Screen.Account -> accountScreen(s.id)
            is Screen.Thread -> threadScreen(s.groupId)
            is Screen.GroupSettings -> groupSettingsScreen(s.groupId)
        }
        uiLayer.addView(view, FrameLayout.LayoutParams(ui.match, ui.match))
        syncWebLayer()
    }

    /** Streaming/quota updates: patch the thread in place, redraw simple screens. */
    private fun refreshSoft() {
        when (val s = screen) {
            is Screen.Thread -> updateThread(s.groupId)
            Screen.Dashboard -> if (!engine.isRunning) show(Screen.Dashboard)
            else -> { }
        }
        if (engine.isRunning) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun syncWebLayer() {
        // Group waves stay attached behind the UI; the account on screen
        // owns its WebView in the UI layer instead.
        val onScreen = (screen as? Screen.Account)?.let { webViews.existing(it.id) }
        val wanted = engine.mountedWebViews.filter { it !== onScreen }
        val current = (0 until webLayer.childCount).map { webLayer.getChildAt(it) }
        for (child in current) if (wanted.none { it === child }) webLayer.removeView(child)
        for (view in wanted) {
            if (view.parent !== webLayer) {
                (view.parent as? ViewGroup)?.removeView(view)
                webLayer.addView(view, FrameLayout.LayoutParams(ui.match, ui.match))
            }
            view.visibility = View.VISIBLE
        }
    }

    // ---- Login popup (window.open / target=_blank), same-profile ----

    private fun showPopup(accountId: String, popup: WebView) {
        val layer = popupLayer ?: return
        // One popup visible at a time; a replaced popup is destroyed by the
        // manager, which calls hidePopup first, so detach anything stale.
        layer.removeAllViews()
        activePopupAccountId = accountId
        activePopupView = popup
        (popup.parent as? ViewGroup)?.removeView(popup)

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ui.card)
            setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8))
        }
        val hostLabel = ui.label("Masuk", 16f, ui.text, true)
        popupHostLabel = hostLabel
        bar.addView(hostLabel, ui.lp(0, weight = 1f))
        bar.addView(ui.button("Tutup") { webViews.closePopup(accountId) }, ui.lp(ui.wrap))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ui.bg)
        }
        col.addView(bar, LinearLayout.LayoutParams(ui.match, ui.wrap))
        col.addView(popup, LinearLayout.LayoutParams(ui.match, 0, 1f))
        layer.addView(col, FrameLayout.LayoutParams(ui.match, ui.match))
        layer.visibility = View.VISIBLE
    }

    private fun hidePopup(accountId: String, popup: WebView) {
        if (activePopupView !== popup) return
        activePopupAccountId = null
        activePopupView = null
        popupHostLabel = null
        popupLayer?.removeAllViews()
        popupLayer?.visibility = View.GONE
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun alert(title: String, message: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setPositiveButton("OK", null).show()
    }

    private fun confirm(title: String, message: String, action: String, onYes: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setNegativeButton("Batal", null)
            .setPositiveButton(action) { _, _ -> onYes() }
            .show()
    }

    private fun header(title: String, back: (() -> Unit)? = null): View {
        val row = ui.row()
        if (back != null) {
            row.addView(ui.button("‹ Kembali") { back() }, ui.lp(ui.wrap, end = 10))
        }
        row.addView(ui.title(title, 21f), ui.lp(0, weight = 1f))
        return row
    }

    // ---- Dashboard ----

    private fun quotaRows(acc: MuseAccount): View {
        val snap = store.quota[acc.id]
        val col = ui.column()
        if (snap == null) {
            // iOS quotaSection, unchecked: tinted box, "Open to check quota · last opened …".
            val box = ui.row()
            box.background = ui.rounded(ui.line, 12)
            box.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10))
            box.addView(ui.mutedLabel("◉", 15f))
            val text = if (webViews.quota.isRefreshing(acc.id)) "Mengecek kuota…"
            else "Buka untuk cek kuota" + (acc.lastOpenedAt?.let { " · terakhir dibuka " + ui.relativeTime(it) } ?: "")
            box.addView(ui.mutedLabel(text, 15f), ui.lp(0, weight = 1f, start = 8))
            col.addView(box)
            return col
        }
        // One QuotaMeter per row, like iOS Theme.QuotaMeter: label + "% left"
        // on top, the bar under it, then value + subtext as a caption.
        fun addRow(label: String?, value: String?, sub: String?, remaining: Int?) {
            if (label == null && value == null) return
            val r = ui.row()
            r.addView(ui.label(label ?: "Kuota", 15f, ui.text, true), ui.lp(0, weight = 1f))
            if (remaining != null) {
                r.addView(ui.label("$remaining% tersisa", 15f, ui.quotaColor(remaining), true))
            } else if (!value.isNullOrEmpty()) {
                r.addView(ui.label(value, 15f, ui.text, true))
            }
            col.addView(r)
            if (remaining != null) {
                col.addView(ui.spacer(6)); col.addView(ui.quotaBar(remaining))
            }
            val detail = listOfNotNull(
                if (remaining != null) value?.takeIf { it.isNotBlank() } else null,
                sub?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (detail.isNotEmpty()) {
                col.addView(ui.spacer(6)); col.addView(ui.mutedLabel(detail, 12f))
            }
            col.addView(ui.spacer(12))
        }
        addRow(snap.planLabel, snap.planValue, snap.planSubtext, snap.planRemainingPercent)
        addRow(snap.extraLabel, snap.extraValue, snap.extraSubtext, snap.extraRemainingPercent)
        col.addView(ui.mutedLabel(
            "◷ " + (if (webViews.quota.isRefreshing(acc.id)) "Memuat ulang… · " else "") +
                "Dicek " + ui.relativeTime(snap.checkedAt), 12f
        ))
        return col
    }

    private fun dashboardScreen(): View {
        val col = ui.column()
        // iOS navigation title + "+" toolbar button.
        val titleRow = ui.row()
        titleRow.addView(ui.title("Sukma Switcher", 27f), ui.lp(0, weight = 1f))
        col.addView(ui.mutedLabel("by sukma4dp", 13f))
        titleRow.addView(ui.button("+", primary = true) { show(Screen.AddAccount) }, ui.lp(ui.wrap))
        col.addView(titleRow)
        col.addView(ui.spacer(16))

        if (store.accounts.isEmpty()) {
            // iOS emptyState.
            val empty = ui.column()
            empty.gravity = Gravity.CENTER_HORIZONTAL
            empty.addView(ui.gradientTile("👥", 84, 34f, 42))
            empty.addView(ui.spacer(16))
            empty.addView(ui.label("Belum ada akun", 20f, ui.text, true))
            empty.addView(ui.spacer(6))
            val desc = ui.mutedLabel(
                "Tambahkan akun Muse pertamamu dan pindah-pindah akun tanpa login lagi. " +
                    "Tiap akun punya sesi terpisah sendiri, dengan tampilan desktop muse.ai asli.", 15f)
            desc.gravity = Gravity.CENTER
            empty.addView(desc)
            empty.addView(ui.spacer(16))
            empty.addView(ui.button("+ Tambah akun", primary = true) { show(Screen.AddAccount) }, ui.lp(ui.match))
            empty.addView(ui.spacer(8))
            empty.addView(ui.textButton("Impor dari backup saja") { pickImportFile() })
            col.addView(ui.cardView(empty))
            col.addView(ui.spacer(24))
        } else {
            // ---- Summary card (iOS DashboardView.summaryCard) ----
            val n = store.accounts.size
            val heroInner = ui.column()
            val headRow = ui.row()
            val headCol = ui.column()
            headCol.addView(ui.whiteLabel(if (n == 1) "1 akun" else "$n akun", 20f, bold = true))
            headCol.addView(ui.spacer(2))
            val loggedIn = store.accounts.count { it.cookies.isNotEmpty() }
            val checked = store.accounts.count { store.quota[it.id] != null }
            headCol.addView(ui.whiteLabel("$loggedIn sudah login · $checked kuota dicek", 15f, alpha = 217))
            headRow.addView(headCol, ui.lp(0, weight = 1f))
            if (webViews.liveIds().isNotEmpty()) {
                val refreshing = store.accounts.any { webViews.quota.isRefreshing(it.id) }
                val pill = ui.ghostPillButton(if (refreshing) "↻ Memuat…" else "↻ Kuota") { refreshLiveQuota() }
                if (refreshing) { pill.isEnabled = false; pill.alpha = 0.6f }
                headRow.addView(pill)
            }
            heroInner.addView(headRow)
            heroInner.addView(ui.spacer(14))
            heroInner.addView(ui.dividerWhite())
            heroInner.addView(ui.spacer(14))
            val best = store.accounts.mapNotNull { acc ->
                store.quota[acc.id]?.planRemainingPercent?.let { acc to it }
            }.maxByOrNull { it.second }
            if (best != null) {
                val r = ui.row()
                r.addView(ui.ghostCircle("⚡", 36, 16f))
                val bestCol = ui.column()
                bestCol.addView(ui.whiteLabel("Kuota terbanyak tersisa", 12f, alpha = 217, bold = true))
                bestCol.addView(ui.spacer(1))
                bestCol.addView(ui.whiteLabel("${best.first.name} — ${best.second}% tersisa", 17f, bold = true))
                r.addView(bestCol, ui.lp(0, weight = 1f, start = 12))
                r.addView(ui.whitePillButton("Buka") { show(Screen.Account(best.first.id)) })
                heroInner.addView(r)
            } else {
                val r = ui.row()
                r.addView(ui.whiteLabel("◉", 15f, alpha = 230))
                r.addView(ui.whiteLabel(
                    "Buka satu akun dan kuotanya akan tampil di sini.", 15f, alpha = 230),
                    ui.lp(0, weight = 1f, start = 8))
                heroInner.addView(r)
            }
            col.addView(ui.heroCard(heroInner))
            col.addView(ui.spacer(24))

            // ---- Group Chats card (iOS DashboardView.groupChatsCard) ----
            val gcInner = ui.row()
            gcInner.addView(ui.gradientTile("👥", 52, 22f))
            val gcCol = ui.column()
            gcCol.addView(ui.label("Group Chat", 17f, ui.text, true))
            gcCol.addView(ui.spacer(2))
            gcCol.addView(ui.mutedLabel("Grupmu, dengan @mention, peran, review, dan relay A2A.", 15f))
            gcInner.addView(gcCol, ui.lp(0, weight = 1f, start = 14))
            gcInner.addView(ui.label("›", 22f, ui.muted))
            col.addView(ui.cardView(gcInner) { show(Screen.Groups) })
            col.addView(ui.spacer(24))

            // ---- Accounts header (iOS DashboardView.accountsSection) ----
            val accHead = ui.row()
            accHead.addView(ui.label("Akun", 17f, ui.text, true))
            accHead.addView(ui.countPill("$n"), ui.lp(ui.wrap, start = 8))
            // Height must be an explicit 0, never WRAP_CONTENT: spacer() is a
            // plain View, and a plain View measured AT_MOST takes the whole
            // spec size (View.getDefaultSize), so lp(0, weight = 1f) — whose
            // height defaults to WRAP_CONTENT — inflated this row to all the
            // height left in the viewport whenever the dashboard content was
            // shorter than the screen (fillViewport remeasure), pushing the
            // account cards below the fold with no scroll range. With two
            // accounts the content exceeded the viewport, no remeasure
            // happened, and the cards appeared — the reported bug.
            accHead.addView(ui.spacer(0), ui.lp(0, 0, weight = 1f))
            accHead.addView(ui.textButton("Kelola") { manageSelected.clear(); show(Screen.Manage) })
            col.addView(accHead)
            col.addView(ui.spacer(12))

            for (acc in store.accounts) {
                val inner = ui.column()
                val r = ui.row()
                r.addView(ui.avatar(acc.name, acc.colorHex, 52))
                val names = ui.column()
                names.addView(ui.label(acc.name, 17f, ui.text, true))
                names.addView(ui.mutedLabel(
                    acc.email ?: if (acc.cookies.isNotEmpty()) "Sudah login" else "Belum login", 15f))
                r.addView(names, ui.lp(0, weight = 1f, start = 12))
                if (webViews.quota.isRefreshing(acc.id)) {
                    r.addView(ui.mutedLabel("…", 17f))
                } else {
                    r.addView(ui.label("›", 22f, ui.muted))
                }
                inner.addView(r)
                inner.addView(ui.spacer(14))
                inner.addView(quotaRows(acc))
                col.addView(ui.cardView(inner) { show(Screen.Account(acc.id)) })
                col.addView(ui.spacer(12))
            }
        }

        // ---- Kuota Terbaik + Keamanan (Sukma Switcher) ----
        col.addView(ui.button("⚡ Kuota Terbaik", primary = true) { openBestQuota() }, ui.lp(ui.match))
        col.addView(ui.spacer(12))
        val secInner = ui.row()
        secInner.addView(ui.colorTile("🔒", "#0E7C66", 36, 18f, 9))
        val secCol = ui.column()
        secCol.addView(ui.label("Keamanan", 17f, ui.text, true))
        secCol.addView(ui.mutedLabel(
            if (PinLock.isEnabled(this)) "Kunci aplikasi aktif (PIN" +
                (if (PinLock.biometricEnabled(this)) " + sidik jari" else "") + ")"
            else "Kunci aplikasi belum aktif", 15f))
        secInner.addView(secCol, ui.lp(0, weight = 1f, start = 14))
        secInner.addView(ui.label("›", 22f, ui.muted))
        col.addView(ui.cardView(secInner) { securityMenu() })
        col.addView(ui.spacer(12))

        // ---- Backup (iOS DashboardView.backupSection; Android's dialog covers export + import) ----
        col.addView(ui.spacer(12))
        col.addView(ui.label("Backup", 17f, ui.text, true))
        col.addView(ui.spacer(12))
        val bkInner = ui.row()
        bkInner.addView(ui.colorTile("⇪", "#007AFF", 36, 18f, 9))
        val bkCol = ui.column()
        bkCol.addView(ui.label("Ekspor / Impor backup", 15f, ui.text, true))
        bkCol.addView(ui.mutedLabel("Backup terenkripsi (.sukmabackup) / polos (JSON)", 12f))
        bkInner.addView(bkCol, ui.lp(0, weight = 1f, start = 12))
        bkInner.addView(ui.label("›", 22f, ui.muted))
        col.addView(ui.cardView(bkInner) { backupMenu() })
        col.addView(ui.spacer(8))
        col.addView(ui.mutedLabel(
            "Backup terenkripsi dilindungi password. Backup polos berisi cookie = loginmu tanpa perlindungan — " +
                "perlakukan seperti kata sandi dan jangan kirim ke siapa pun.", 12f))

        col.addView(ui.spacer(12))
        col.addView(ui.mutedLabel("Sukma Switcher 1.0.0 · by sukma4dp · Android", 11f))
        col.addView(ui.mutedLabel("Dikembangkan dari Muse Switcher (lisensi MIT) oleh fallahibagaskara, upstream lucaisgrowing. Bukan aplikasi resmi Meta.", 11f))
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    private fun refreshLiveQuota() {
        // Only live WebViews, like iOS: the dashboard never opens pages itself.
        val live = webViews.liveIds()
        if (live.isEmpty()) {
            toast("Belum ada halaman akun yang terbuka. Buka akun sekali dan kuotanya akan terisi.")
            return
        }
        for (id in live) webViews.existing(id)?.let { webViews.quota.refresh(id, it, force = true) }
        show(Screen.Dashboard)
    }

    // ---- Account WebView + quick switch ----

    private fun accountScreen(id: String): View {
        val acc = store.account(id) ?: return dashboardScreen()
        acc.lastOpenedAt = System.currentTimeMillis(); store.saveAccounts()
        val view = webViews.webView(acc)
        (view.parent as? ViewGroup)?.removeView(view)

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ui.card)
            setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8))
        }
        bar.addView(ui.button("‹") { show(Screen.Dashboard) }, ui.lp(ui.wrap, end = 8))
        val snap = store.quota[acc.id]
        val pillText = acc.name + (snap?.planRemainingPercent?.let { " · $it%" } ?: "") + "  ▾"
        bar.addView(ui.chip(pillText, true) { quickSwitch(acc.id) }, ui.lp(0, weight = 1f, end = 8))
        bar.addView(ui.button("↻") {
            webViews.quota.refresh(acc.id, view, force = true)
            toast("Mengecek kuota…")
        }, ui.lp(ui.wrap, end = 8))
        bar.addView(ui.button("⌂") { view.loadUrl(WebViewManager.MUSE_URL) }, ui.lp(ui.wrap, end = 8))
        bar.addView(ui.button("⇄") { handoffDialog(acc, view) }, ui.lp(ui.wrap))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ui.bg)
        }
        col.addView(bar, LinearLayout.LayoutParams(ui.match, ui.wrap))
        // Current host, always visible: a contained sign-in may be on an
        // IdP host inside this view, and the user must see which one.
        val hostLabel = ui.mutedLabel(
            view.url?.let { Uri.parse(it).host } ?: "muse.ai", 11f)
        hostLabel.setPadding(ui.dp(12), ui.dp(2), ui.dp(12), ui.dp(4))
        hostLabel.setBackgroundColor(ui.card)
        accountHostLabel = hostLabel
        accountHostAccountId = acc.id
        col.addView(hostLabel, LinearLayout.LayoutParams(ui.match, ui.wrap))
        col.addView(view, LinearLayout.LayoutParams(ui.match, 0, 1f))
        return col
    }

    private fun quickSwitch(currentId: String) {
        val names = store.accounts.map { acc ->
            val q = store.quota[acc.id]?.planRemainingPercent?.let { " · $it% tersisa" } ?: ""
            (if (acc.id == currentId) "● " else "") + acc.name + q
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Ganti akun")
            .setItems(names) { _, which -> show(Screen.Account(store.accounts[which].id)) }
            .setNegativeButton("Batal", null).show()
    }

    // ---- Add account ----

    private fun addAccountScreen(): View {
        val nameInput = ui.input("Nama akun (mis. Utama, Kerja 2)")
        val emailInput = ui.input("Email (opsional, hanya label)")
        val cookieInput = ui.input("Tempel cookie…", multiline = true, minLines = 5)

        fun named(): String? {
            val n = nameInput.text.toString().trim()
            if (n.isEmpty()) { toast("Beri nama akunnya dulu."); return null }
            if (store.accounts.any { it.name.equals(n, true) }) {
                toast("Akun dengan nama itu sudah ada."); return null
            }
            return n
        }

        val col = ui.column()
        col.addView(header("Tambah akun") { show(Screen.Dashboard) })
        col.addView(ui.spacer(16))
        col.addView(nameInput); col.addView(ui.spacer(10)); col.addView(emailInput)
        col.addView(ui.spacer(20))
        col.addView(ui.label("Masuk di sini", 16f, ui.text, true))
        col.addView(ui.spacer(6))
        col.addView(ui.mutedLabel("Setelah akun dibuat, muse.ai terbuka di tampilan terpisahnya sendiri. Masuk sekali saja — sesimu tersimpan otomatis."))
        col.addView(ui.spacer(10))
        col.addView(ui.button("Buat dan masuk", primary = true) {
            val n = named() ?: return@button
            val acc = MuseAccount(
                name = n, email = emailInput.text.toString().trim().ifEmpty { null },
                colorHex = accountPalette[store.accounts.size % accountPalette.size]
            )
            store.accounts.add(acc); store.saveAccounts()
            // The user explicitly asked to sign in: arm auth-flow
            // containment so the login's first hop stays in-app whatever
            // IdP host muse.ai sends it to.
            webViews.armAuthFlow(acc.id)
            show(Screen.Account(acc.id))
        })
        col.addView(ui.spacer(24))
        col.addView(ui.label("Atau impor cookie", 16f, ui.text, true))
        col.addView(ui.spacer(6))
        col.addView(ui.mutedLabel("Array JSON, Netscape cookies.txt, atau header mentah name=value;. Cookie adalah loginmu — jangan pernah kirim ke siapa pun."))
        col.addView(ui.spacer(10))
        col.addView(cookieInput)
        col.addView(ui.spacer(10))
        col.addView(ui.button("Impor cookie", primary = true) {
            val n = named() ?: return@button
            val cookies = CookieLogic.parseCookieInput(cookieInput.text.toString())
            if (cookies.isEmpty()) {
                alert("Cookie tidak ditemukan",
                    "Teks itu tidak berisi cookie dalam bentuk JSON, Netscape, atau header mentah. Tutorialnya menunjukkan persis apa yang harus disalin.")
                return@button
            }
            createImportedAccount(n, emailInput.text.toString().trim().ifEmpty { null }, cookies)
        })
        col.addView(ui.spacer(10))
        val r = ui.row()
        r.addView(ui.button("Pilih file…") { pickImportFile() }, ui.lp(0, weight = 1f, end = 8))
        r.addView(ui.button("Bagaimana cara dapat cookie?") { show(Screen.Tutorial) }, ui.lp(0, weight = 1f))
        col.addView(r)
        col.addView(ui.spacer(10))
        col.addView(ui.mutedLabel("File bisa berupa backup polos Muse Switcher/Sukma Switcher (semua akun, duplikat dilewati) atau cookie satu akun."))
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    private fun createImportedAccount(name: String, email: String?, cookies: List<StoredCookie>) {
        val acc = MuseAccount(
            name = name, email = email,
            colorHex = accountPalette[store.accounts.size % accountPalette.size],
            cookies = cookies.toMutableList()
        )
        store.accounts.add(acc); store.saveAccounts()
        scope.launch {
            val report = webViews.importCookies(acc.id, cookies)
            alert("Akun ditambahkan", report.summary() +
                if (report.accepted == 0) "\n\nTidak ada yang bisa diimpor — cookie mungkin kedaluwarsa. Salin yang baru atau masuk sekali di sini."
                else "\n\nMembuka akun sekarang.")
            if (report.accepted > 0) show(Screen.Account(acc.id)) else show(Screen.Dashboard)
        }
    }

    // ---- Manage: rename, reorder, multi-select delete ----

    private fun manageScreen(): View {
        val col = ui.column()
        col.addView(header("Kelola akun") { show(Screen.Dashboard) })
        col.addView(ui.spacer(8))
        col.addView(ui.mutedLabel("Ganti nama, pindah akun naik/turun, atau centang beberapa lalu hapus bersama. Menghapus akan menghapus profil terpisah akun itu di HP ini; akun Muse-nya sendiri tidak tersentuh."))
        col.addView(ui.spacer(14))
        val top = ui.row()
        top.addView(ui.button(if (manageSelected.size == store.accounts.size && store.accounts.isNotEmpty()) "Batal pilih semua" else "Pilih semua") {
            manageSelected = if (manageSelected.size == store.accounts.size) mutableSetOf()
            else store.accounts.map { it.id }.toMutableSet()
            show(Screen.Manage)
        }, ui.lp(0, weight = 1f, end = 8))
        top.addView(ui.button("Hapus terpilih (${manageSelected.size})", dangerBtn = true) {
            if (manageSelected.isEmpty()) { toast("Centang minimal satu akun dulu."); return@button }
            val names = store.accounts.filter { it.id in manageSelected }.joinToString(", ") { it.name }
            confirm("Hapus ${manageSelected.size} akun?",
                "$names\n\nTheir saved sessions on this phone are wiped. The Muse accounts and chats themselves stay. This cannot be undone.",
                "Hapus") { deleteAccounts(manageSelected.toSet()) }
        }, ui.lp(0, weight = 1f))
        col.addView(top)
        col.addView(ui.spacer(14))

        store.accounts.forEachIndexed { index, acc ->
            val inner = ui.column()
            val r = ui.row()
            val box = ui.check("", acc.id in manageSelected)
            box.setOnCheckedChangeListener { _, checked ->
                if (checked) manageSelected.add(acc.id) else manageSelected.remove(acc.id)
            }
            r.addView(box)
            r.addView(ui.avatar(acc.name, acc.colorHex, 38))
            r.addView(ui.label("  ${acc.name}", 16f, ui.text, true), ui.lp(0, weight = 1f))
            r.addView(ui.button("↑") { moveAccount(index, -1) }, ui.lp(ui.wrap, end = 6))
            r.addView(ui.button("↓") { moveAccount(index, 1) }, ui.lp(ui.wrap))
            inner.addView(r)
            inner.addView(ui.spacer(8))
            val r2 = ui.row()
            r2.addView(ui.button("Ganti nama") { renameAccount(acc) }, ui.lp(0, weight = 1f, end = 8))
            r2.addView(ui.button("Hapus", dangerBtn = true) {
                confirm("Hapus ${acc.name}?",
                    "Sesi tersimpannya di HP ini dihapus. Akun Muse-nya sendiri tetap ada.",
                    "Hapus") { deleteAccounts(setOf(acc.id)) }
            }, ui.lp(0, weight = 1f))
            inner.addView(r2)
            col.addView(ui.cardView(inner))
            col.addView(ui.spacer(10))
        }
        if (store.accounts.isEmpty()) col.addView(ui.mutedLabel("Belum ada akun."))
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    private fun moveAccount(index: Int, delta: Int) {
        val target = index + delta
        if (target !in store.accounts.indices) return
        val acc = store.accounts.removeAt(index)
        store.accounts.add(target, acc)
        store.saveAccounts()
        show(Screen.Manage)
    }

    private fun renameAccount(acc: MuseAccount) {
        val input = ui.input("Nama", acc.name)
        val email = ui.input("Email (opsional)", acc.email ?: "")
        val box = ui.column(input, ui.spacer(10), email)
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        AlertDialog.Builder(this).setTitle("Ganti nama akun").setView(box)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan") { _, _ ->
                val n = input.text.toString().trim()
                if (n.isNotEmpty()) {
                    acc.name = n
                    acc.email = email.text.toString().trim().ifEmpty { null }
                    store.saveAccounts()
                }
                show(Screen.Manage)
            }.show()
    }

    private fun deleteAccounts(ids: Set<String>) {
        for (id in ids) webViews.purgeAccount(id)
        webViews.quota.forget(ids)
        store.accounts.removeAll { it.id in ids }
        // Group members are left in place on purpose, like iOS: the engine
        // skips accounts that no longer exist and transcripts keep names.
        manageSelected.removeAll(ids)
        store.saveAccounts()
        toast("Dihapus. Data profil selesai dibersihkan saat aplikasi dibuka lagi.")
        show(Screen.Manage)
    }

    // ---- Backup / files ----

    private fun backupMenu() {
        AlertDialog.Builder(this).setTitle("Backup akun")
            .setMessage("Pilihan utama: backup terenkripsi (.sukmabackup) dilindungi password.\n\n" +
                "PERINGATAN backup polos (JSON): file itu berisi cookie = loginmu tanpa perlindungan. " +
                "Siapa pun yang memegangnya bisa masuk sebagai kamu.")
            .setPositiveButton("Ekspor terenkripsi") { _, _ -> exportEncrypted() }
            .setNeutralButton("Impor file…") { _, _ -> pickImportFile() }
            .setNegativeButton("Ekspor polos") { _, _ ->
                confirm("Ekspor backup polos?",
                    "File JSON ini berisi cookie = loginmu TANPA perlindungan. Jangan kirim ke siapa pun.",
                    "Tetap ekspor polos") { exportBackup() }
            }.show()
    }

    private fun passwordInput(hint: String): EditText = ui.input(hint).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }

    private fun exportEncrypted() {
        if (store.accounts.isEmpty()) { toast("Belum ada akun untuk diekspor."); return }
        val pw = passwordInput("Password backup (minimal 6 karakter)")
        val pw2 = passwordInput("Ulangi password")
        val box = ui.column(pw, ui.spacer(10), pw2)
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        AlertDialog.Builder(this).setTitle("Backup terenkripsi")
            .setMessage("File .sukmabackup hanya bisa dibuka dengan password ini. Lupa password = backup tidak bisa dipakai.")
            .setView(box)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Ekspor") { _, _ ->
                val a = pw.text.toString(); val b = pw2.text.toString()
                when {
                    a.length < 6 -> toast("Password minimal 6 karakter.")
                    a != b -> toast("Password tidak sama.")
                    else -> {
                        for (acc in store.accounts) webViews.syncMirror(acc.id)
                        pendingExport = BackupCrypto.encrypt(CookieLogic.exportBackup(store.accounts), a)
                        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        pendingExportName = "sukma-switcher-backup-$stamp.sukmabackup"
                        pendingExportType = "application/octet-stream"
                        launchExport()
                    }
                }
            }.show()
    }

    private fun launchExport() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = pendingExportType
            putExtra(Intent.EXTRA_TITLE, pendingExportName)
        }
        try { startActivityForResult(intent, REQ_EXPORT_FILE) }
        catch (e: Exception) { toast("Tidak ada pemilih file di perangkat ini.") }
    }

    private fun exportBackup() {
        if (store.accounts.isEmpty()) { toast("Belum ada akun untuk diekspor."); return }
        var live = 0
        for (acc in store.accounts) if (webViews.syncMirror(acc.id)) live++
        pendingExport = CookieLogic.exportBackup(store.accounts)
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        pendingExportName = "sukma-switcher-cookies-$stamp.json"
        pendingExportType = "application/json"
        toast(if (live > 0) "Membaca cookie langsung untuk $live akun."
              else "WebView tidak memberi cookie langsung; mengekspor salinan tersimpan.")
        launchExport()
    }

    private fun pickImportFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try { startActivityForResult(intent, REQ_IMPORT_FILE) }
        catch (e: Exception) { toast("Tidak ada pemilih file di perangkat ini.") }
    }

    private fun handleImportedText(text: String) {
        val trimmed = text.trim()
        if (BackupCrypto.isEncrypted(trimmed)) {
            val pw = passwordInput("Password backup")
            val box = ui.column(pw)
            box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
            AlertDialog.Builder(this).setTitle("Backup terenkripsi")
                .setMessage("Masukkan password backup untuk membuka file ini.")
                .setView(box)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Buka") { _, _ ->
                    val plain = BackupCrypto.decrypt(trimmed, pw.text.toString())
                    if (plain == null) alert("Password salah", "Backup tidak bisa dibuka. Periksa password-nya lalu coba lagi.")
                    else handleImportedText(plain)
                }.show()
            return
        }
        if (trimmed.startsWith("{")) {
            val result = CookieLogic.importBackup(trimmed, store.accounts)
            if (!result.valid) {
                alert("Bukan file backup",
                    "JSON itu tidak punya daftar akun. Backup polos Muse Switcher/Sukma Switcher, atau cookie satu akun, bisa dipakai di sini. File terenkripsi .musebackup tidak bisa.")
                return
            }
            store.accounts.addAll(result.added); store.saveAccounts()
            scope.launch {
                var accepted = 0; var expired = 0; var rejected = 0
                for (acc in result.added) {
                    val r = webViews.importCookies(acc.id, acc.cookies)
                    accepted += r.accepted; expired += r.expired.size; rejected += r.rejected.size
                }
                alert("Backup diimpor",
                    "${result.added.size} akun ditambahkan, ${result.skipped} duplikat dilewati. " +
                        "$accepted cookie diterima, $expired sudah kedaluwarsa, $rejected ditolak WebView.")
                show(Screen.Dashboard)
            }
            return
        }
        val cookies = CookieLogic.parseCookieInput(trimmed)
        if (cookies.isEmpty()) {
            alert("Cookie tidak ditemukan", "File itu tidak berisi cookie dalam bentuk JSON, Netscape, atau header mentah.")
            return
        }
        val input = ui.input("Nama akun")
        val box = ui.column(input)
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        AlertDialog.Builder(this).setTitle("Beri nama akun ini")
            .setMessage("${cookies.size} cookie ditemukan di file.")
            .setView(box)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Impor") { _, _ ->
                val n = input.text.toString().trim()
                if (n.isEmpty() || store.accounts.any { it.name.equals(n, true) }) {
                    toast("Nama itu kosong atau sudah dipakai.")
                } else createImportedAccount(n, null, cookies)
            }.show()
    }

    private fun openWebFileChooser(
        callback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams
    ): Boolean {
        webFileCallback?.onReceiveValue(null)
        webFileCallback = callback
        return try {
            startActivityForResult(params.createIntent(), REQ_WEB_FILE); true
        } catch (e: Exception) {
            webFileCallback = null; false
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_IMPORT_FILE -> {
                val uri = data?.data ?: return
                if (resultCode != RESULT_OK) return
                val text = try {
                    contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                } catch (e: Exception) { null }
                if (text.isNullOrEmpty()) toast("File itu tidak bisa dibaca.") else handleImportedText(text)
            }
            REQ_EXPORT_FILE -> {
                val uri = data?.data; val text = pendingExport
                pendingExport = null
                if (resultCode != RESULT_OK || uri == null || text == null) return
                try {
                    contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    toast("Backup tersimpan. Jaga seperti kata sandi, hapus salinan yang tidak perlu.")
                } catch (e: Exception) { toast("Backup tidak bisa ditulis.") }
            }
            REQ_WEB_FILE -> {
                val callback = webFileCallback; webFileCallback = null
                val uris = when {
                    resultCode != RESULT_OK -> null
                    data?.clipData != null -> Array(data.clipData!!.itemCount) { data.clipData!!.getItemAt(it).uri }
                    data?.data != null -> arrayOf(data.data!!)
                    else -> null
                }
                callback?.onReceiveValue(uris)
            }
        }
    }


    // ---- Sukma Switcher: Kuota Terbaik, kunci aplikasi, handoff ----

    private fun openBestQuota() {
        val best = store.accounts.mapNotNull { acc ->
            store.quota[acc.id]?.planRemainingPercent?.let { acc to it }
        }.maxByOrNull { it.second }
        if (best == null) {
            toast("Kuota belum terbaca. Buka akun sekali dulu agar kuotanya terisi.")
        } else {
            toast("Kuota terbanyak: ${best.first.name} (${best.second}% tersisa)")
            show(Screen.Account(best.first.id))
        }
    }

    private fun pinInput(hint: String): EditText = ui.input(hint).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }

    private fun securityMenu() {
        val enabled = PinLock.isEnabled(this)
        val items = if (enabled)
            arrayOf("Ganti PIN", "Sidik jari: " + if (PinLock.biometricEnabled(this)) "aktif (ketuk untuk matikan)" else "mati (ketuk untuk aktifkan)", "Matikan kunci aplikasi")
        else arrayOf("Aktifkan kunci PIN")
        AlertDialog.Builder(this).setTitle("Keamanan")
            .setMessage(if (enabled)
                "Aplikasi terkunci saat dibuka dan setelah 1 menit di background. PIN disimpan sebagai hash dengan salt, bukan PIN polos."
            else "Kunci aplikasi dengan PIN (dan sidik jari bila perangkat mendukung) agar akun Muse-mu tidak dibuka orang lain.")
            .setItems(items) { _, which ->
                when {
                    !enabled -> setPinDialog()
                    which == 0 -> setPinDialog()
                    which == 1 -> {
                        PinLock.setBiometric(this, !PinLock.biometricEnabled(this))
                        toast("Pengaturan sidik jari disimpan."); show(Screen.Dashboard)
                    }
                    else -> {
                        val pin = pinInput("PIN saat ini")
                        val box = ui.column(pin); box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
                        AlertDialog.Builder(this).setTitle("Matikan kunci")
                            .setView(box).setNegativeButton("Batal", null)
                            .setPositiveButton("Matikan") { _, _ ->
                                if (PinLock.verify(this, pin.text.toString())) {
                                    PinLock.disable(this); toast("Kunci aplikasi dimatikan."); show(Screen.Dashboard)
                                } else toast("PIN salah.")
                            }.show()
                    }
                }
            }
            .setNegativeButton("Tutup", null).show()
    }

    private fun setPinDialog() {
        val pin = pinInput("PIN baru (4-8 angka)")
        val pin2 = pinInput("Ulangi PIN")
        val box = ui.column(pin, ui.spacer(10), pin2)
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        AlertDialog.Builder(this).setTitle("Kunci aplikasi")
            .setMessage("PIN dipakai membuka Sukma Switcher. Sidik jari juga bisa dipakai bila perangkat mendukung.")
            .setView(box).setNegativeButton("Batal", null)
            .setPositiveButton("Simpan") { _, _ ->
                val a = pin.text.toString(); val b = pin2.text.toString()
                when {
                    a.length !in 4..8 || !a.all { it.isDigit() } -> toast("PIN harus 4-8 angka.")
                    a != b -> toast("PIN tidak sama.")
                    else -> { PinLock.setPin(this, a); toast("Kunci aplikasi aktif."); show(Screen.Dashboard) }
                }
            }.show()
    }

    private fun showLock() {
        val layer = lockLayer ?: return
        locked = true
        layer.removeAllViews()
        val pin = pinInput("PIN")
        val col = ui.column(
            ui.spacer(64),
            ui.title("Sukma Switcher", 26f),
            ui.mutedLabel("by sukma4dp · terkunci", 14f),
            ui.spacer(24),
            pin,
            ui.spacer(12),
            ui.button("Buka", primary = true) {
                if (PinLock.verify(this, pin.text.toString())) unlock()
                else toast("PIN salah.")
            }
        )
        col.setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(24))
        val bg = FrameLayout(this).apply { setBackgroundColor(ui.bg) }
        bg.addView(ui.scroll(col), FrameLayout.LayoutParams(ui.match, ui.match))
        layer.addView(bg, FrameLayout.LayoutParams(ui.match, ui.match))
        layer.visibility = View.VISIBLE
        if (PinLock.biometricEnabled(this)) tryBiometric()
    }

    private fun unlock() {
        locked = false
        lockLayer?.removeAllViews()
        lockLayer?.visibility = View.GONE
    }

    private fun tryBiometric() {
        if (Build.VERSION.SDK_INT < 28) return
        try {
            val bm = getSystemService(BiometricManager::class.java)
            if (bm.canAuthenticate() != BiometricManager.BIOMETRIC_SUCCESS) return
            val prompt = BiometricPrompt.Builder(this)
                .setTitle("Buka Sukma Switcher")
                .setSubtitle("Pakai sidik jari, atau batalkan untuk PIN")
                .setNegativeButton("Pakai PIN", mainExecutor) { _, _ -> }
                .build()
            prompt.authenticate(CancellationSignal(), mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        if (locked) unlock()
                    }
                })
        } catch (e: Exception) { /* PIN tetap bisa dipakai */ }
    }

    private fun handoffDialog(from: MuseAccount, view: WebView) {
        val others = store.accounts.filter { it.id != from.id }
        if (others.isEmpty()) { toast("Tambahkan akun lain dulu untuk lanjut di akun lain."); return }
        val text = ui.input("Ringkasan konteks untuk akun tujuan…", multiline = true, minLines = 5)
        val box = ui.column(
            ui.mutedLabel("Tulis ringkasan percakapan terakhir, atau ambil teks yang terlihat di halaman. " +
                "Teks akan disalin dan dicoba dimasukkan ke composer akun tujuan; kamu tetap memeriksa dan mengirim sendiri."),
            ui.spacer(10), text, ui.spacer(10),
            ui.button("Ambil teks terlihat") {
                view.evaluateJavascript(
                    "(function(){try{return (document.body.innerText||'').slice(-4000);}catch(e){return '';}})()"
                ) { raw ->
                    val decoded = try {
                        org.json.JSONArray("[" + (raw ?: "\"\"") + "]").optString(0)
                    } catch (e: Exception) { "" }
                    if (decoded.isBlank()) toast("Teks halaman tidak terbaca; tulis ringkasannya manual.")
                    else { text.setText(decoded); toast("Teks terlihat diambil — periksa dan rapikan dulu.") }
                }
            }
        )
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        AlertDialog.Builder(this).setTitle("Lanjut di akun lain")
            .setView(box)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Pilih akun tujuan") { _, _ ->
                val payload = text.text.toString().trim()
                if (payload.isEmpty()) { toast("Isi ringkasannya dulu."); return@setPositiveButton }
                val names = others.map { it.name }.toTypedArray()
                AlertDialog.Builder(this).setTitle("Kirim konteks ke akun")
                    .setItems(names) { _, which -> doHandoff(payload, others[which]) }
                    .setNegativeButton("Batal", null).show()
            }.show()
    }

    private fun doHandoff(payload: String, target: MuseAccount) {
        val cm = getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("Sukma Switcher handoff", payload))
        show(Screen.Account(target.id))
        val targetView = webViews.existing(target.id)
        if (targetView == null) {
            toast("Konteks tersalin ke clipboard. Tempel (paste) di composer akun ${target.name}, periksa, lalu kirim.")
            return
        }
        scope.launch {
            delay(2500)
            val quoted = org.json.JSONObject.quote(payload)
            val js = "(function(){try{" +
                "var el=document.querySelector('textarea')||document.querySelector('[contenteditable=\"true\"]');" +
                "if(!el)return 'no';" +
                "el.focus();" +
                "if(el.tagName==='TEXTAREA'||el.tagName==='INPUT'){el.value=" + quoted + ";" +
                "el.dispatchEvent(new Event('input',{bubbles:true}));}" +
                "else{document.execCommand('selectAll',false,null);" +
                "document.execCommand('insertText',false," + quoted + ");}" +
                "return 'ok';}catch(e){return 'err';}})()"
            targetView.evaluateJavascript(js) { raw ->
                if (raw != null && raw.contains("ok"))
                    toast("Konteks sudah di composer akun ${target.name}. Periksa dulu, lalu kirim sendiri.")
                else
                    toast("Konteks tersalin ke clipboard. Tempel (paste) di composer akun ${target.name}, periksa, lalu kirim.")
            }
        }
    }

    // ---- Cookie tutorial (iOS text, phone wording adapted to Android) ----

    private fun tutorialScreen(): View {
        val col = ui.column()
        fun section(title: String) {
            col.addView(ui.spacer(20)); col.addView(ui.label(title, 17f, ui.text, true)); col.addView(ui.spacer(8))
        }
        fun step(n: Int, s: String) { col.addView(ui.label("$n.  $s", 14f)); col.addView(ui.spacer(8)) }
        fun bullet(s: String) { col.addView(ui.label("•  $s", 14f)); col.addView(ui.spacer(6)) }
        fun note(s: String) {
            col.addView(ui.cardView(ui.label(s, 13f, ui.muted))); col.addView(ui.spacer(8))
        }
        col.addView(header("Cara mendapatkan cookie") { show(Screen.AddAccount) })
        col.addView(ui.spacer(10))
        col.addView(ui.mutedLabel("Cookie adalah yang membuatmu tetap login. Salin dari tempat akun itu sudah jalan, tempel di sini sekali, dan HP ini ikut login. Masuk langsung di aplikasi juga bisa dan tidak butuh cara ini."))

        section("Paling gampang: dari Muse Switcher di Mac")
        step(1, "Open Muse Switcher on your Mac. Click the account you want, so it opens and its card expands. Check that it is logged in — you can see its chats.")
        step(2, "On that account's card, click the small cookie icon in the bottom row. When you hover over it, it says “Copy Cookie (Netscape)”. The cookies are now copied — you will not see them yet.")
        step(3, "Get the copy to your phone in a way only you control: paste it into a text file and move that file to your own phone (USB, or your own private storage), then open it and copy everything. Do not send cookies through chats or websites.")
        step(4, "Back here: type a name for the account, tap the “Paste cookies” box, and paste. Long lines of gibberish are normal. Do not edit or shorten them.")
        step(5, "Tap “Import cookies”. The account is added and opened.")
        note("The cookie icon only shows on the account that is currently open, so always click the right account first.")

        section("Semua akun sekaligus: file backup")
        step(1, "In Muse Switcher on your Mac, click the cloud icon at the top (“Encrypted backup & WebDAV sync”).")
        step(2, "Find “Plain cookies backup (JSON)” and click “Export all cookies”. Save the file.")
        step(3, "Move that file to your own phone.")
        step(4, "Back here, tap “Choose a file…” and pick it. Every account in the file is added, and accounts you already have are skipped.")
        note("Do not paste a backup file into the text box — always use “Choose a file…”. The encrypted .musebackup file does not work in this app; you need the plain JSON one, so treat the file like a password and delete it when you are done.")

        section("Dari browser desktop")
        step(1, "On your computer, open muse.ai in your browser and log in. Check that your chats load. Make sure it is the account you want.")
        step(2, "Install a cookie exporter extension, for example Cookie Editor. Only get it from your browser's official extension store.")
        step(3, "Keep the muse.ai tab open and in front, then open the extension. Export or copy ALL cookies for this site, as JSON.")
        step(4, "Move the text or file to your own phone, then paste it into the “Paste cookies” box here — or, if it is a .json file, use “Choose a file…”.")
        step(5, "Type a name and tap “Import cookies”.")
        note("Export while you are on muse.ai, not on another site. One browser profile holds one Muse account, so repeat this per account.")

        section("Yang diterima kotak tempel")
        bullet("A JSON array — text that starts with [ — like a browser extension export.")
        bullet("Netscape cookies.txt — lines separated by tabs. This is what the Mac app's cookie icon copies.")
        bullet("A raw cookie header, like name=value; name2=value2. This works, but it leaves out details, so JSON or Netscape is better.")

        section("Kalau tetap diminta login")
        bullet("The cookies were expired or cut off in the middle — copy fresh ones, or just sign in once in this app.")
        bullet("The cookies came from a different account or browser profile. On the Mac, click the right account before the cookie icon.")
        bullet("The import report tells you how many cookies were accepted, expired, or rejected — if the login cookie expired, fresh cookies are the only fix.")
        note("Penting: cookie adalah loginmu. Siapa pun yang punya bisa masuk akunmu tanpa kata sandi, jadi jangan kirim ke siapa pun dan jangan tempel ke website atau chat.")

        section("Ringkasan (Bahasa Indonesia)")
        step(1, "Paling gampang dari Muse Switcher di Mac: klik akun yang mau dipindah sampai kartunya terbuka dan pastikan sudah login, lalu klik ikon cookie kecil di kartu itu (“Copy Cookie (Netscape)”). Cookies langsung ter-copy.")
        step(2, "Pindahkan ke HP sendiri lewat cara yang cuma kamu yang pegang — file teks via USB atau penyimpanan pribadi sendiri. Jangan lewat chat atau website.")
        step(3, "Di app ini: isi nama, paste ke kotak “Paste cookies” tanpa diedit, lalu tap “Import cookies”. Teks panjang kayak acak-acakan itu normal.")
        bullet("Semua akun sekaligus: di Mac klik ikon awan di atas, cari “Plain cookies backup (JSON)”, klik “Export all cookies”, pindahkan file .json-nya ke HP, lalu di sini pakai “Choose a file…” — jangan di-paste ke kotak teks.")
        bullet("Dari browser: login dulu di muse.ai, lalu pakai ekstensi cookie exporter (misalnya Cookie Editor) untuk ekspor SEMUA cookie situs itu sebagai JSON, baru paste di sini.")
        bullet("Kalau tetap diminta login, cookies-nya sudah kedaluwarsa atau kepotong — login sekali di app ini, atau copy ulang yang masih segar.")
        note("Penting: cookies itu sama dengan login kamu. Siapa pun yang punya bisa masuk akunmu tanpa password, jadi jangan kirim ke siapa pun dan jangan paste ke website atau chat.")

        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    // ---- Group chats ----

    private fun groupsScreen(): View {
        val col = ui.column()
        col.addView(header("Group chat") { show(Screen.Dashboard) })
        col.addView(ui.spacer(8))
        col.addView(ui.mutedLabel("One prompt to several accounts, answers side by side. Prompts go into each account's chat that is already open, like the Mac app — a group does not start new muse.ai chats. At most ${GroupEngine.MAX_CONCURRENT} accounts run at once; the rest queue."))
        col.addView(ui.spacer(14))
        col.addView(ui.button("+ New group", primary = true) {
            if (store.accounts.isEmpty()) toast("Tambahkan minimal satu akun dulu.")
            else show(Screen.GroupSettings(null))
        })
        col.addView(ui.spacer(16))
        if (store.groups.isEmpty()) col.addView(ui.mutedLabel("Belum ada grup."))
        for (group in store.groups) {
            val inner = ui.column()
            val r = ui.row()
            r.addView(ui.label(group.name.ifEmpty { "Grup" }, 17f, ui.text, true), ui.lp(0, weight = 1f))
            r.addView(ui.chip(group.workflowMode.label, false) { show(Screen.Thread(group.id)) })
            inner.addView(r)
            inner.addView(ui.spacer(6))
            val names = group.members.mapNotNull { store.account(it.accountId)?.name }
            inner.addView(ui.mutedLabel(
                "${names.size} member(s)" + if (names.isNotEmpty()) ": " + names.joinToString(", ") else ""))
            inner.addView(ui.mutedLabel("${group.messages.size} message(s)" +
                if (engine.runningGroupId == group.id) " · round running…" else "", 12f))
            col.addView(ui.cardView(inner) { show(Screen.Thread(group.id)) })
            col.addView(ui.spacer(12))
        }
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    private fun threadScreen(groupId: String): View {
        val group = store.group(groupId) ?: return groupsScreen()
        if (chipGroupId != groupId) {
            chipGroupId = groupId; chipTargets.clear(); chipAuto = false
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(ui.bg)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ui.card); setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8))
        }
        bar.addView(ui.button("‹") { show(Screen.Groups) }, ui.lp(ui.wrap, end = 8))
        val titles = ui.column()
        titles.addView(ui.label(group.name.ifEmpty { "Grup" }, 17f, ui.text, true))
        titles.addView(ui.mutedLabel(
            "${group.workflowMode.label} · ${group.members.count { store.account(it.accountId) != null }} members · max ${GroupEngine.MAX_CONCURRENT} at once", 11f))
        bar.addView(titles, ui.lp(0, weight = 1f))
        bar.addView(ui.button("Pengaturan") { show(Screen.GroupSettings(groupId)) }, ui.lp(ui.wrap))
        col.addView(bar)

        val messages = ui.column()
        messages.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
        threadMessages = messages
        val scroll = ScrollView(this).apply { addView(messages); isFillViewport = true }
        threadScroll = scroll
        col.addView(scroll, LinearLayout.LayoutParams(ui.match, 0, 1f))

        val chips = ui.row()
        threadChips = chips
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(2))
            addView(chips)
        }
        col.addView(chipScroll)

        val composer = ui.input("Pesan…  @all, @nama, atau @Muse", multiline = true, minLines = 2)
        threadComposer = composer
        val inputRow = ui.row()
        inputRow.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(4))
        inputRow.addView(ui.button("@") { mentionPicker(groupId) }, ui.lp(ui.wrap, end = 8))
        inputRow.addView(composer, ui.lp(0, weight = 1f))
        col.addView(inputRow)

        val actions = ui.row()
        actions.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(14))
        threadActions = actions
        col.addView(actions)

        updateThread(groupId, scrollToBottom = true)
        return col
    }

    private fun updateThread(groupId: String, scrollToBottom: Boolean = false) {
        val group = store.group(groupId) ?: return
        val messages = threadMessages ?: return
        messages.removeAllViews()
        if (group.messages.isEmpty()) {
            messages.addView(ui.mutedLabel(
                "No rounds yet. Write a prompt below. No mention sends to everyone; @name picks members, @Muse picks the account with the healthiest quota."))
        }
        for (m in group.messages) {
            messages.addView(messageView(groupId, m))
            messages.addView(ui.spacer(10))
        }
        // Chips: targets used only when the text names nobody (iOS rule).
        threadChips?.let { chips ->
            chips.removeAllViews()
            chips.addView(ui.chip("@Muse auto", chipAuto) {
                chipAuto = !chipAuto; if (chipAuto) chipTargets.clear(); updateThread(groupId)
            }, ui.lp(ui.wrap, end = 6))
            for (member in group.members) {
                val acc = store.account(member.accountId) ?: continue
                chips.addView(ui.chip(acc.name, acc.id in chipTargets) {
                    if (acc.id in chipTargets) chipTargets.remove(acc.id) else chipTargets.add(acc.id)
                    chipAuto = false; updateThread(groupId)
                }, ui.lp(ui.wrap, end = 6))
            }
        }
        threadActions?.let { actions ->
            actions.removeAllViews()
            if (engine.isRunning) {
                actions.addView(ui.button("Batalkan ronde", dangerBtn = true) { engine.cancel() },
                    ui.lp(0, weight = 1f))
            } else {
                actions.addView(ui.button("Kirim", primary = true) {
                    val text = threadComposer?.text?.toString() ?: ""
                    val refusal = engine.send(groupId, text, chipTargets.toList(), chipAuto)
                    if (refusal != null) alert("Tidak terkirim", refusal)
                    else {
                        threadComposer?.setText("")
                        updateThread(groupId, scrollToBottom = true)
                    }
                }, ui.lp(0, weight = 1f))
            }
        }
        if (scrollToBottom || engine.isRunning) {
            threadScroll?.post { threadScroll?.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun messageView(groupId: String, m: GroupChatMessage): View {
        val inner = ui.column()
        val r = ui.row()
        if (m.isUser) {
            r.addView(ui.label("Me", 14f, ui.accent, true), ui.lp(0, weight = 1f))
        } else {
            r.addView(ui.avatar(m.senderName, m.colorHex ?: "#2462EA", 30))
            var head = "  " + m.senderName
            m.stageLabel?.let { head += " · $it" }
            if (m.autoRouted) head += " · @Muse"
            r.addView(ui.label(head, 14f, ui.text, true), ui.lp(0, weight = 1f))
            val statusColor = when (m.status) {
                GroupChatStatus.DONE -> ui.muted
                GroupChatStatus.FAILED, GroupChatStatus.NEEDS_LOGIN,
                GroupChatStatus.TIMED_OUT -> ui.danger
                else -> ui.accent
            }
            r.addView(ui.label(m.status.label, 12f, statusColor, true))
        }
        inner.addView(r)
        val progress = engine.progressByMessage[m.id]
        if (m.content.isNotEmpty()) {
            inner.addView(ui.spacer(6))
            inner.addView(ui.label(m.content, 14f).apply { setTextIsSelectable(true) })
        } else if (!m.isUser && !m.status.isTerminal) {
            inner.addView(ui.spacer(6))
            inner.addView(ui.mutedLabel(progress ?: when (m.status) {
                GroupChatStatus.QUEUED -> "Antre — mulai saat ada slot kosong."
                else -> "Bekerja…"
            }, 13f))
        }
        m.error?.let {
            inner.addView(ui.spacer(6))
            inner.addView(ui.label(it, 13f, ui.danger))
        }
        val card = ui.cardView(inner)
        card.setOnLongClickListener { messageMenu(groupId, m); true }
        if (!m.isUser && m.status in listOf(
                GroupChatStatus.FAILED, GroupChatStatus.NEEDS_LOGIN, GroupChatStatus.TIMED_OUT)
        ) {
            val wrapCol = ui.column()
            wrapCol.addView(card)
            wrapCol.addView(ui.spacer(6))
            val r2 = ui.row()
            r2.addView(ui.button("Coba lagi") {
                engine.retry(groupId, m.id)?.let { alert("Tidak dicoba lagi", it) }
            }, ui.lp(0, weight = 1f, end = 8))
            r2.addView(ui.button("Buka akun") {
                m.accountId?.let { if (store.account(it) != null) show(Screen.Account(it)) }
            }, ui.lp(0, weight = 1f))
            wrapCol.addView(r2)
            return wrapCol
        }
        return card
    }

    private fun messageMenu(groupId: String, m: GroupChatMessage) {
        val options = mutableListOf("Salin teks")
        if (!m.isUser && store.account(m.accountId) != null) options.add("Lanjut di akun")
        if (!m.isUser && m.status in listOf(
                GroupChatStatus.FAILED, GroupChatStatus.NEEDS_LOGIN, GroupChatStatus.TIMED_OUT)
        ) options.add("Coba lagi")
        AlertDialog.Builder(this).setTitle(m.senderName.ifEmpty { "Pesan" })
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Salin teks" -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Sukma Switcher", m.content))
                        toast("Tersalin.")
                    }
                    "Lanjut di akun" -> m.accountId?.let { show(Screen.Account(it)) }
                    "Coba lagi" -> engine.retry(groupId, m.id)?.let { alert("Tidak dicoba lagi", it) }
                }
            }.show()
    }

    private fun mentionPicker(groupId: String) {
        val group = store.group(groupId) ?: return
        val options = mutableListOf("@all — everyone", "@Muse — healthiest quota")
        val tokens = mutableListOf("@all ", "@Muse ")
        for (member in group.members) {
            val acc = store.account(member.accountId) ?: continue
            options.add("@" + acc.name); tokens.add("@" + acc.name + " ")
        }
        AlertDialog.Builder(this).setTitle("Mention")
            .setItems(options.toTypedArray()) { _, which ->
                val composer = threadComposer ?: return@setItems
                val at = composer.selectionStart.coerceAtLeast(0)
                composer.text.insert(at, tokens[which])
                composer.requestFocus()
            }.show()
    }

    // ---- Group settings: members, roles, context, skills, mode ----

    private fun groupSettingsScreen(groupId: String?): View {
        val existing = groupId?.let { store.group(it) }
        val group = existing ?: GroupChatGroup()
        val col = ui.column()
        col.addView(header(if (existing == null) "Grup baru" else "Pengaturan grup") {
            if (existing != null) show(Screen.Thread(group.id)) else show(Screen.Groups)
        })
        col.addView(ui.spacer(14))
        val nameInput = ui.input("Nama grup", group.name)
        col.addView(nameInput)
        col.addView(ui.spacer(18))
        col.addView(ui.label("Alur kerja", 16f, ui.text, true))
        col.addView(ui.spacer(6))
        col.addView(ui.mutedLabel("Parallel: semua menjawab prompt yang sama. Review: draf, saling review, sintesis akhir. Relay A2A: anggota bisa saling oper lewat @mention."))
        col.addView(ui.spacer(8))
        var mode = group.workflowMode
        val modeRow = ui.row()
        fun drawModes() {
            modeRow.removeAllViews()
            for (m in GroupWorkflowMode.values()) {
                modeRow.addView(ui.chip(m.label, mode == m) { mode = m; drawModes() },
                    ui.lp(ui.wrap, end = 6))
            }
        }
        drawModes()
        col.addView(modeRow)
        col.addView(ui.spacer(10))
        var hops = group.maxRelayHops
        val hopRow = ui.row()
        fun drawHops() {
            hopRow.removeAllViews()
            hopRow.addView(ui.mutedLabel("A2A hops:  "), ui.lp(ui.wrap))
            for (h in 1..3) {
                hopRow.addView(ui.chip(h.toString(), hops == h) { hops = h; drawHops() },
                    ui.lp(ui.wrap, end = 6))
            }
        }
        drawHops()
        col.addView(hopRow)

        col.addView(ui.spacer(18))
        col.addView(ui.label("Anggota", 16f, ui.text, true))
        col.addView(ui.mutedLabel("No upper limit — but every member is a full desktop muse.ai, run in waves of ${GroupEngine.MAX_CONCURRENT}, and every account spends its own quota. Two to five is the sweet spot on a phone.", 12f))
        col.addView(ui.spacer(8))
        val memberBoxes = mutableListOf<Triple<MuseAccount, android.widget.CheckBox, EditText>>()
        for (acc in store.accounts) {
            val member = group.members.firstOrNull { it.accountId == acc.id }
            val box = ui.check(acc.name, member != null)
            val role = ui.input("Peran (opsional, mis. reviewer skeptis)", member?.role ?: "")
            col.addView(box)
            col.addView(role)
            col.addView(ui.spacer(8))
            memberBoxes.add(Triple(acc, box, role))
        }

        col.addView(ui.spacer(10))
        col.addView(ui.label("Konteks bersama", 16f, ui.text, true))
        col.addView(ui.mutedLabel("Dikirim bersama giliran pertama anggota (dan lagi saat berubah). Maksimal 8000 karakter.", 12f))
        col.addView(ui.spacer(8))
        val contextInput = ui.input("Yang perlu diketahui grup ini…", group.sharedContext,
            multiline = true, minLines = 4)
        col.addView(contextInput)

        col.addView(ui.spacer(18))
        col.addView(ui.label("Skill (grup ini)", 16f, ui.text, true))
        col.addView(ui.mutedLabel("Cuplikan manual yang dibagikan ke grup, seperti iOS — belum ada pustaka skill di HP.", 12f))
        col.addView(ui.spacer(8))
        val skillsCol = ui.column()
        col.addView(skillsCol)
        fun drawSkills() {
            skillsCol.removeAllViews()
            for (skill in group.skills) {
                val r = ui.row()
                val box = ui.check(skill.name.ifEmpty { "Skill" }, skill.enabled)
                box.setOnCheckedChangeListener { _, checked -> skill.enabled = checked }
                r.addView(box, ui.lp(0, weight = 1f))
                r.addView(ui.button("Edit") { editSkill(skill) { drawSkills() } }, ui.lp(ui.wrap, end = 6))
                r.addView(ui.button("✕", dangerBtn = true) {
                    group.skills.remove(skill); drawSkills()
                }, ui.lp(ui.wrap))
                skillsCol.addView(r)
                skillsCol.addView(ui.spacer(6))
            }
            if (group.skills.isEmpty()) skillsCol.addView(ui.mutedLabel("Belum ada skill."))
        }
        drawSkills()
        col.addView(ui.spacer(6))
        col.addView(ui.button("+ Add skill") {
            val skill = GroupSharedSkill()
            editSkill(skill) {
                if (skill.name.isNotEmpty() || skill.content.isNotEmpty()) group.skills.add(skill)
                drawSkills()
            }
        })

        col.addView(ui.spacer(22))
        col.addView(ui.button(if (existing == null) "Buat grup" else "Simpan", primary = true) {
            val members = memberBoxes.filter { it.second.isChecked }.map {
                GroupChatMember(it.first.id, it.third.text.toString().trim().ifEmpty { null })
            }
            if (members.isEmpty()) { toast("Pilih minimal satu anggota."); return@button }
            group.name = nameInput.text.toString().trim().ifEmpty { "Grup" }
            group.workflowMode = mode
            group.maxRelayHops = hops.coerceIn(1, 3)
            group.members = members.toMutableList()
            group.sharedContext = contextInput.text.toString().take(8000)
            if (existing == null) store.groups.add(group)
            store.saveGroups()
            engine.invalidateKnowledge(group.id)
            show(Screen.Thread(group.id))
        })

        if (existing != null) {
            col.addView(ui.spacer(22))
            col.addView(ui.button("Tambahkan ringkasan ronde terakhir ke konteks bersama") {
                val summary = GroupLogic.summarizeLatestRound(group.messages)
                if (summary == null) toast("Belum ada ronde selesai untuk diringkas.")
                else {
                    group.sharedContext =
                        (group.sharedContext.trim() + "\n\n" + summary).trim().take(8000)
                    store.saveGroups(); engine.invalidateKnowledge(group.id)
                    toast("Ringkasan ditambahkan. Anggota menerimanya di ronde berikutnya.")
                    show(Screen.GroupSettings(group.id))
                }
            })
            col.addView(ui.spacer(10))
            col.addView(ui.button("Topik baru (hapus pesan)") {
                confirm("Hapus pesan grup ini?",
                    "“${group.name}” starts over: its messages here are cleared and every member is re-briefed on the next send. Members, roles and skills stay. Nothing is deleted inside the accounts' own muse.ai chats.",
                    "Hapus") {
                    group.messages.clear(); store.saveGroups()
                    engine.invalidateKnowledge(group.id)
                    show(Screen.Thread(group.id))
                }
            })
            col.addView(ui.spacer(10))
            col.addView(ui.button("Hapus grup", dangerBtn = true) {
                confirm("Hapus “${group.name}”?",
                    "The group and its whole message history (${group.messages.size} message(s)), shared context and skills are removed from this phone. The accounts themselves, and the chats inside muse.ai, are untouched. This cannot be undone.",
                    "Delete") {
                    store.groups.remove(group); store.saveGroups()
                    show(Screen.Groups)
                }
            })
        }
        val page = ui.column(col)
        page.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(32))
        return ui.scroll(page)
    }

    private fun editSkill(skill: GroupSharedSkill, done: () -> Unit) {
        val name = ui.input("Nama skill", skill.name)
        val desc = ui.input("Deskripsi (opsional)", skill.description)
        val content = ui.input("Isi skill…", skill.content, multiline = true, minLines = 5)
        val box = ui.column(name, ui.spacer(10), desc, ui.spacer(10), content)
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        val scroll = ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this).setTitle("Skill").setView(scroll)
            .setNegativeButton("Batal") { _, _ -> done() }
            .setPositiveButton("Simpan") { _, _ ->
                skill.name = name.text.toString().trim()
                skill.description = desc.text.toString().trim()
                skill.content = content.text.toString()
                done()
            }.show()
    }
}
