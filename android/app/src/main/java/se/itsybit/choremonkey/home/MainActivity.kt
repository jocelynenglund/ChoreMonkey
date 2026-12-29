package se.itsybit.choremonkey.home

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.glance.action.ActionParameters
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import se.itsybit.choremonkey.home.core.ApiException
import se.itsybit.choremonkey.home.core.ReminderRules
import se.itsybit.choremonkey.home.core.parseFamily
import se.itsybit.choremonkey.home.core.parseSessionMessage
import se.itsybit.choremonkey.home.notify.Notifications
import se.itsybit.choremonkey.home.work.Work

/** The ChoreMonkey site in a WebView, after asking once which family this is. */
class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private lateinit var setup: View
    private lateinit var offline: View
    private lateinit var changeFamily: View
    private lateinit var name: EditText
    private lateinit var error: TextView
    private lateinit var find: Button

    private val site: Uri = Uri.parse(BuildConfig.SITE_URL)
    private var askingFamily = false
    private var forgetHistory = false

    private var question: AlertDialog? = null
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        app.store.updateReminder { it.copy(refused = !granted) }
        val chosen = app.store.readReminder()
        if (granted) app.setReminder(true, chosen.at, chosen.sound)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        web = findViewById(R.id.web)
        setup = findViewById(R.id.setup)
        offline = findViewById(R.id.offline)
        changeFamily = findViewById(R.id.change_family)
        name = findViewById(R.id.family_name)
        error = findViewById(R.id.family_error)
        find = findViewById(R.id.family_find)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime(),
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        setUpWeb()
        find.setOnClickListener { findFamily() }
        name.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_GO) findFamily()
            action == EditorInfo.IME_ACTION_GO
        }
        changeFamily.setOnClickListener { askFamily() }
        findViewById<View>(R.id.offline_change_family).setOnClickListener { askFamily() }
        findViewById<View>(R.id.offline_retry).setOnClickListener { retry() }
        onBackPressedDispatcher.addCallback(this) { back() }
        offerShortcuts()

        // "Change family" shows while nobody is signed in.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.store.state.map { it.session == null }.distinctUntilChanged().collect { showFooter() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                app.store.state.map { it.session }.distinctUntilChanged().collect { askAboutReminder() }
            }
        }

        val restored = savedInstanceState != null && web.restoreState(savedInstanceState) != null
        // A recreated activity still holds the intent it was first started with: don't follow it twice.
        if (restored) checkReachable() else if (savedInstanceState != null || !open(intent)) start()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        open(intent)
    }

    override fun onStart() {
        super.onStart()
        Work.refresh(this)
        app.payslip.hide()
        lifecycleScope.launch { app.redrawPayslip() }
        if (!askingFamily) checkReachable()
    }

    override fun onStop() {
        super.onStop()
        Work.refresh(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() {
        question?.setOnCancelListener(null)
        question?.dismiss()
        super.onDestroy()
    }

    /** Asked once, after signing in. Only Yes leads on to Android's own question. */
    private fun askAboutReminder() {
        val reminder = app.store.readReminder()
        if (question?.isShowing == true || !ReminderRules.shouldAsk(reminder, app.store.read().session)) return
        val time = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, reminder.at / 60)
            set(Calendar.MINUTE, reminder.at % 60)
        }.time
        question = AlertDialog.Builder(this)
            .setMessage(getString(R.string.reminder_question, DateFormat.getTimeFormat(this).format(time)))
            .setPositiveButton(R.string.reminder_yes) { _, _ -> sayYes() }
            .setNegativeButton(R.string.reminder_not_now) { _, _ -> answered() }
            .setOnCancelListener { answered() }
            .show()
    }

    private fun answered() {
        app.store.updateReminder { it.copy(asked = true) }
    }

    private fun sayYes() {
        answered()
        if (Build.VERSION.SDK_INT >= 33 && Notifications.needsPermission(this)) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val reminder = app.store.readReminder()
            app.setReminder(true, reminder.at, reminder.sound)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setUpWeb() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setGeolocationEnabled(false)
        }
        web.webChromeClient = WebChromeClient() // for the site's confirm() boxes
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (sameOrigin(url)) return false
                if (url.scheme in listOf("https", "http", "mailto")) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE))
                    } catch (e: ActivityNotFoundException) {
                        // No browser to hand it to.
                    }
                }
                return true
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) showOffline()
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (forgetHistory) {
                    forgetHistory = false
                    view.clearHistory()
                }
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                recreate()
                return true
            }
        }

        // The site says who is signed in, so the widget knows. Only this origin gets the bridge.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            val origin = "${site.scheme}://${site.encodedAuthority}"
            WebViewCompat.addWebMessageListener(web, "ChoreMonkeyApp", setOf(origin)) { _, message, sourceOrigin, isMainFrame, _ ->
                if (!isMainFrame || !sameOrigin(sourceOrigin)) return@addWebMessageListener
                val news = parseSessionMessage(message.data ?: return@addWebMessageListener) ?: return@addWebMessageListener
                if (app.engine.signedIn(news.session)) {
                    Work.refresh(this)
                    sessionChanged()
                }
            }
            // Only this app version has it, so the site knows whether to offer "Reminders".
            WebViewCompat.addWebMessageListener(web, "ChoreMonkeyReminders", setOf(origin)) { _, message, sourceOrigin, isMainFrame, _ ->
                if (!isMainFrame || !sameOrigin(sourceOrigin) || message.data != "open") return@addWebMessageListener
                startActivity(Intent(this, ReminderActivity::class.java))
            }
        }
    }

    /** Somebody else now: the pay goes away and every widget is drawn again. */
    private fun sessionChanged() {
        app.payslip.hide()
        lifecycleScope.launch { app.redrawWidgets() }
    }

    private fun sameOrigin(url: Uri): Boolean =
        url.scheme == site.scheme && url.host == site.host && url.port == site.port

    /** A family link, or a request from the widget or the shortcut. False for a plain start. */
    private fun open(intent: Intent): Boolean {
        // Coming back from Recents must not replay an old link.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return false
        val linked = intent.data?.takeIf { it.scheme == "https" }?.let { parseFamily(it.toString()) }
        return when {
            linked != null -> {
                useFamily(linked)
                true
            }
            intent.action == CHANGE_FAMILY -> {
                askFamily()
                true
            }
            intent.getStringExtra(Open.name) == HOUSEHOLD && app.store.read().session != null -> {
                start()
                true
            }
            else -> false
        }
    }

    private fun start() {
        val session = app.store.read().session
        val family = app.store.family
        when {
            session != null -> load("/household/${session.householdId}")
            family != null -> load("/h/$family")
            else -> askFamily()
        }
    }

    private fun load(path: String) {
        askingFamily = false
        setup.visibility = View.GONE
        offline.visibility = View.GONE
        web.visibility = View.VISIBLE
        showFooter()
        web.loadUrl(BuildConfig.SITE_URL + path)
        checkReachable()
    }

    private fun askFamily() {
        askingFamily = true
        setup.visibility = View.VISIBLE
        offline.visibility = View.GONE
        web.visibility = View.GONE
        error.visibility = View.GONE
        name.setText(app.store.family.orEmpty())
        showFooter()
    }

    private fun findFamily() {
        val slug = parseFamily(name.text.toString())
        if (slug == null) {
            say(getString(R.string.family_unknown))
            return
        }
        find.isEnabled = false
        error.visibility = View.GONE
        lifecycleScope.launch {
            try {
                if (app.api.familyExists(slug)) useFamily(slug) else say(getString(R.string.family_unknown))
            } catch (e: IOException) {
                say(getString(if (e is ApiException) R.string.did_not_work else R.string.no_internet))
            } finally {
                find.isEnabled = true
            }
        }
    }

    private fun say(text: String) {
        error.text = text
        error.visibility = View.VISIBLE
    }

    /** Remembers the family and shows its PIN page. Another family starts from nothing. */
    private fun useFamily(slug: String) {
        val before = app.store.family
        app.store.family = slug
        if (before == null || before == slug) {
            load("/h/$slug")
            return
        }
        app.engine.signedIn(null)
        sessionChanged()
        forgetHistory = true
        val onSite = web.url?.let { sameOrigin(Uri.parse(it)) } == true
        if (onSite) {
            web.evaluateJavascript("localStorage.clear()") { load("/h/$slug") }
        } else {
            WebStorage.getInstance().deleteAllData()
            load("/h/$slug")
        }
    }

    private fun showFooter() {
        val signedOut = app.store.read().session == null
        changeFamily.visibility = if (signedOut && !askingFamily) View.VISIBLE else View.GONE
    }

    private fun back() {
        when {
            askingFamily && app.store.family != null -> start()
            !askingFamily && offline.visibility != View.VISIBLE && web.canGoBack() -> web.goBack()
            else -> finish()
        }
    }

    private fun showOffline() {
        if (askingFamily) return
        offline.visibility = View.VISIBLE
        web.visibility = View.INVISIBLE
    }

    private fun retry() {
        offline.visibility = View.GONE
        web.visibility = View.VISIBLE
        if (web.url == null) start() else web.reload()
        checkReachable()
    }

    /** The site's service worker can show a page without any network, so ask the server itself. */
    private fun checkReachable() {
        lifecycleScope.launch {
            val reachable = withContext(Dispatchers.IO) {
                try {
                    val connection = URL("${BuildConfig.SITE_URL}/favicon.ico").openConnection() as HttpURLConnection
                    connection.requestMethod = "HEAD"
                    connection.connectTimeout = 8_000
                    connection.readTimeout = 8_000
                    connection.useCaches = false
                    try {
                        connection.responseCode
                        true
                    } finally {
                        connection.disconnect()
                    }
                } catch (e: IOException) {
                    false
                }
            }
            if (!reachable) showOffline()
        }
    }

    private fun offerShortcuts() {
        ShortcutManagerCompat.setDynamicShortcuts(
            this,
            listOf(
                shortcut("change-family", R.string.change_family, Intent(this, MainActivity::class.java).setAction(CHANGE_FAMILY)),
                shortcut("reminders", R.string.reminders, Intent(this, ReminderActivity::class.java).setAction(Intent.ACTION_VIEW)),
            ),
        )
    }

    private fun shortcut(id: String, label: Int, intent: Intent) = ShortcutInfoCompat.Builder(this, id)
        .setShortLabel(getString(label))
        .setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher))
        .setIntent(intent)
        .build()

    companion object {
        val Open = ActionParameters.Key<String>("open")
        const val HOUSEHOLD = "household"
        private const val CHANGE_FAMILY = "se.itsybit.choremonkey.home.CHANGE_FAMILY"
    }
}
