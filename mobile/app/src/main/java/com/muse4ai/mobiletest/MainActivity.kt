package com.muse4ai.mobiletest

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.ArrayDeque
import java.util.UUID

/**
 * Step 2: employee layer.
 *
 * - Har employee ek Muse account hai. Pehla employee phone ke default
 *   WebView profile par hai, taaki step-1 wala login update ke baad bhi
 *   wahi rahe. Baaki har employee ka apna alag WebView profile hai
 *   (androidx.webkit multi-profile): cookies/storage bilkul alag,
 *   account mix nahi hote.
 * - Sign-in sirf dikhne wale WebView me hota hai, user khud Muse ki
 *   site par karta hai. App password kabhi nahi maangta, kabhi store
 *   nahi karta.
 * - Order bhejna step-1 wala hi tarika hai: chhupa hua (invisible)
 *   WebView https://muse.ai/robots.txt kholta hai, desktop ka gateway
 *   bundle chalata hai, message bhejta hai, jawab laata hai. Woh lamba
 *   robots wala text ab screen par nahi dikhta.
 * - "Sabko bhejo" ek-ek karke bhejta hai. Ek employee fail ho to baaki
 *   rukte nahi.
 */
class MainActivity : Activity() {

    private data class Employee(
        val id: String,
        var name: String,
        val profileName: String?, // null = default profile (pehla employee)
        var sessionId: String? = null,
        var status: String = STATUS_UNKNOWN
    )

    private data class Job(val employeeId: String, val order: String, val probeOnly: Boolean)

    private val employees = mutableListOf<Employee>()
    private var selectedId: String? = null
    private var defaultProfileUsed = false

    private lateinit var statusView: TextView
    private lateinit var listContainer: LinearLayout
    private lateinit var nameInput: EditText
    private lateinit var orderInput: EditText
    private lateinit var resultView: TextView
    private lateinit var resultScroll: ScrollView
    private val actionButtons = mutableListOf<Button>()
    private var updateDownloading = false
    private var updateDownloadId = -1L
    private var updateReceiver: BroadcastReceiver? = null
    private lateinit var employeeContainer: View
    private lateinit var signInContainer: LinearLayout
    private lateinit var signInTitle: TextView
    private lateinit var signInStatus: TextView
    private lateinit var hiddenHolder: FrameLayout
    private var signInWebView: WebView? = null
    private var signInEmployeeId: String? = null

    private val queue = ArrayDeque<Job>()
    private var busy = false
    private var currentJob: Job? = null
    private var currentToken = 0
    private var gatewayWebView: WebView? = null
    private var gatewayBundle: String? = null
    private val resultBlocks = LinkedHashMap<String, String>()
    private val handler = Handler(Looper.getMainLooper())
    private var watchdog: Runnable? = null

    private val multiProfileSupported: Boolean by lazy {
        try {
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        } catch (e: Exception) {
            false
        }
    }

    inner class Bridge(private val employeeId: String, private val token: Int) {
        @JavascriptInterface
        fun onProgress(message: String) {
            runOnUiThread {
                if (token != currentToken) return@runOnUiThread
                val emp = employeeById(employeeId) ?: return@runOnUiThread
                statusView.text = emp.name + ": " + message
                setBlock(employeeId, emp.name + " — " + message)
            }
        }

        @JavascriptInterface
        fun onResult(json: String) {
            runOnUiThread {
                if (token != currentToken) return@runOnUiThread
                handleResult(employeeId, json)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadEmployees()
        buildUi()
        refreshList()
        statusView.text = when {
            employees.size == 1 && employees[0].profileName == null ->
                "Pehla employee taiyaar hai — step-1 wala login isi me hai.\n" +
                    "Order likho aur \"Is employee ko bhejo\" dabao, ya naya employee jodo."
            else -> "Employee chuno, sign-in karo, phir order bhejo."
        }
        if (!multiProfileSupported) {
            statusView.text = statusView.text.toString() +
                "\nDhyaan do: is phone ka WebView alag-alag profile nahi deta, " +
                "isliye dusra employee nahi judega. WebView update karke dekho."
        }
        checkForUpdate(manual = false)
    }

    // ---------- UI ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float = 15f, color: Int = Color.DKGRAY): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            setPadding(0, dp(6), 0, dp(6))
        }

    private fun button(text: String, track: Boolean = true, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            if (track) actionButtons.add(this)
            setOnClickListener { onClick() }
        }

    // Kaam chal raha ho to action button band, taaki double-tap se
    // wahi order do baar na jaye. Update download ke time bhi band.
    private fun refreshActionStates() {
        val enabled = !busy && !updateDownloading
        for (b in actionButtons) b.isEnabled = enabled
        for (i in 0 until listContainer.childCount) {
            listContainer.getChildAt(i).isEnabled = enabled
        }
    }

    private fun row(vararg buttons: Button): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            for (b in buttons) {
                addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }

    private fun buildUi() {
        // Do alag full-screen mode: employee screen aur sign-in screen.
        // Ek time par sirf ek dikhta hai, isliye sign-in wala WebView
        // kabhi neeche chhoti patti me nahi dabta — woh poori screen
        // par khulta hai aur aaram se scroll hota hai.
        val root = FrameLayout(this)
        val employeeRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        // Employee screen scroll hoti hai: keyboard khulne par bhi
        // order dabba aur bhejne wale button dab kar gayab nahi hote,
        // upar-neeche karke sab tak pahuncha ja sakta hai.
        val employeeScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(employeeRoot, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        employeeContainer = employeeScroll
        root.addView(employeeScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        employeeRoot.addView(label("Muse4AI Mobile — Employee", 20f, Color.BLACK))
        statusView = label("")
        employeeRoot.addView(statusView)

        employeeRoot.addView(label("Employee list (tap karke chuno):"))
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val listScroll = ScrollView(this).apply {
            addView(listContainer)
            setOnTouchListener { v, _ ->
                v.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
        employeeRoot.addView(listScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(132)))

        nameInput = EditText(this).apply {
            hint = "Naye employee ka naam, jese MH12"
            setSingleLine(true)
        }
        employeeRoot.addView(nameInput)
        employeeRoot.addView(row(
            button("Employee jodo") { addEmployee() },
            button("Naam badlo") { renameSelected() }
        ))
        employeeRoot.addView(row(
            button("Sign-in karo") { openSignIn() },
            button("Login check") { queueProbe() }
        ))
        employeeRoot.addView(row(
            button("Nayi chat") { resetChat() },
            button("Employee hatao") { confirmRemove() }
        ))

        orderInput = EditText(this).apply {
            hint = "Order likho, jese: aaj ka kaam batao"
            minLines = 2
        }
        employeeRoot.addView(orderInput)
        employeeRoot.addView(row(
            button("Is employee ko bhejo") { sendToSelected() },
            button("Sabko bhejo") { sendToAll() }
        ))

        resultView = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.BLACK)
            setPadding(0, dp(8), 0, dp(8))
            setTextIsSelectable(true)
            text = "Jawab yaha aayega."
        }
        resultScroll = ScrollView(this).apply {
            addView(resultView)
            setOnTouchListener { v, _ ->
                v.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
        employeeRoot.addView(resultScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(240)))
        employeeRoot.addView(row(
            button("Jawab copy karo") { copyResults() },
            button("Update check karo") { checkForUpdate(manual = true) }
        ))

        signInContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            visibility = View.GONE
        }
        signInTitle = label("Sign-in", 20f, Color.BLACK)
        signInContainer.addView(signInTitle)
        signInStatus = label(
            "Apne Muse account se login karo. Chat wala page aane par " +
                "\"Sign-in ho gaya, wapas jao\" dabao.")
        signInContainer.addView(signInStatus)
        signInContainer.addView(button("Sign-in ho gaya, wapas jao", track = false) { closeSignIn() })
        // Sign-in WebView iske baad judta hai aur bachi hui poori
        // screen leta hai (createWebView weight 1 deta hai).
        root.addView(signInContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Gateway wala WebView hamesha chhupa rahega: robots wala lamba
        // text screen par kabhi nahi dikhega.
        hiddenHolder = FrameLayout(this).apply { visibility = View.INVISIBLE }
        employeeRoot.addView(hiddenHolder, LinearLayout.LayoutParams(dp(2), dp(2)))

        setContentView(root)
    }

    // ---------- Employee data ----------

    private fun employeeById(id: String?): Employee? = employees.firstOrNull { it.id == id }
    private fun selected(): Employee? = employeeById(selectedId)

    private fun statusText(emp: Employee): String = when (emp.status) {
        STATUS_LOGIN_HAI -> "login hai"
        STATUS_LOGIN_NAHI -> "login nahi hai"
        else -> "login check nahi hua"
    }

    private fun loadEmployees() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        defaultProfileUsed = prefs.getBoolean(KEY_DEFAULT_USED, false)
        val raw = prefs.getString(KEY_EMPLOYEES, null)
        if (raw == null) {
            // Step-2 pehli baar khula: step-1 wala login default profile
            // me hai, isliye pehla employee wahi profile use karega.
            val first = Employee(
                id = UUID.randomUUID().toString(),
                name = "Pehla account",
                profileName = null
            )
            employees.add(first)
            selectedId = first.id
            defaultProfileUsed = true
            saveEmployees()
            return
        }
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                employees.add(Employee(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    profileName = if (o.isNull("profile")) null else o.optString("profile"),
                    sessionId = if (o.isNull("session")) null else o.optString("session"),
                    status = o.optString("status", STATUS_UNKNOWN)
                ))
            }
        } catch (e: Exception) {
            employees.clear()
        }
        selectedId = prefs.getString(KEY_SELECTED, null)
        if (selected() == null) selectedId = employees.firstOrNull()?.id
    }

    private fun saveEmployees() {
        val arr = JSONArray()
        for (emp in employees) {
            arr.put(JSONObject().apply {
                put("id", emp.id)
                put("name", emp.name)
                put("profile", emp.profileName ?: JSONObject.NULL)
                put("session", emp.sessionId ?: JSONObject.NULL)
                put("status", emp.status)
            })
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_EMPLOYEES, arr.toString())
            .putString(KEY_SELECTED, selectedId)
            .putBoolean(KEY_DEFAULT_USED, defaultProfileUsed)
            .apply()
    }

    private fun refreshList() {
        listContainer.removeAllViews()
        if (employees.isEmpty()) {
            listContainer.addView(label("Koi employee nahi hai. Naam likh kar jodo."))
            return
        }
        for (emp in employees) {
            val marker = if (emp.id == selectedId) "▶ " else ""
            val b = button(marker + emp.name + " — " + statusText(emp), track = false) {
                selectedId = emp.id
                saveEmployees()
                refreshList()
                statusView.text = emp.name + " chuna gaya. " +
                    if (emp.status == STATUS_LOGIN_HAI) "Order bhejo."
                    else "Pehle sign-in karo, phir order bhejo."
            }
            listContainer.addView(b, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        refreshActionStates()
    }

    private fun addEmployee() {
        val name = nameInput.text.toString().trim()
        if (name.isEmpty()) {
            statusView.text = "Pehle employee ka naam likho, jese MH12."
            return
        }
        if (employees.any { it.name.equals(name, ignoreCase = true) }) {
            statusView.text = "Is naam ka employee pehle se hai. Dusra naam do."
            return
        }
        val emp: Employee
        if (!defaultProfileUsed) {
            emp = Employee(UUID.randomUUID().toString(), name, null)
            defaultProfileUsed = true
        } else {
            if (!multiProfileSupported) {
                AlertDialog.Builder(this)
                    .setTitle("Dusra employee nahi judega")
                    .setMessage(
                        "Is phone ka WebView alag-alag profile nahi deta, isliye " +
                            "dusra account alag rakhna mumkin nahi hai. Account mix " +
                            "karne ke bajaye app yahi ruk raha hai. Play Store se " +
                            "Android System WebView update karke phir try karo.")
                    .setPositiveButton("Samajh gaya", null)
                    .show()
                return
            }
            val profileName = "emp_" + UUID.randomUUID().toString().replace("-", "")
            try {
                ProfileStore.getInstance().getOrCreateProfile(profileName)
            } catch (e: Exception) {
                statusView.text = "Profile nahi bana: " + (e.message ?: e.toString())
                return
            }
            emp = Employee(UUID.randomUUID().toString(), name, profileName)
        }
        employees.add(emp)
        selectedId = emp.id
        nameInput.text.clear()
        saveEmployees()
        refreshList()
        statusView.text = emp.name + " jud gaya. Ab \"Sign-in karo\" dabao aur " +
            "uske apne Muse account se login karo."
    }

    private fun renameSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pehle list se employee chuno."
            return
        }
        val name = nameInput.text.toString().trim()
        if (name.isEmpty()) {
            statusView.text = "Naya naam upar wale dabbe me likho, phir \"Naam badlo\" dabao."
            return
        }
        emp.name = name
        nameInput.text.clear()
        saveEmployees()
        refreshList()
        statusView.text = "Naam badal gaya: " + name
    }

    private fun resetChat() {
        val emp = selected() ?: run {
            statusView.text = "Pehle list se employee chuno."
            return
        }
        emp.sessionId = null
        saveEmployees()
        statusView.text = emp.name + " ki nayi chat shuru hogi agle order se."
    }

    private fun confirmRemove() {
        val emp = selected() ?: run {
            statusView.text = "Pehle list se employee chuno."
            return
        }
        if (busy && currentJob?.employeeId == emp.id) {
            statusView.text = emp.name + " ko order ja raha hai, pehle woh pura hone do."
            return
        }
        val warning = if (emp.profileName == null) {
            "\n\nYe pehla (purane login wala) employee hai. Hatane par woh login " +
                "is list se gayab ho jayega."
        } else {
            "\n\nUska sign-in session bhi phone se hat jayega."
        }
        AlertDialog.Builder(this)
            .setTitle(emp.name + " hata dein?")
            .setMessage("Employee list se hat jayega." + warning)
            .setPositiveButton("Haan, hatao") { _, _ -> removeEmployee(emp) }
            .setNegativeButton("Nahi", null)
            .show()
    }

    private fun removeEmployee(emp: Employee) {
        if (signInEmployeeId == emp.id) closeSignIn()
        val profileName = emp.profileName
        if (profileName != null && multiProfileSupported) {
            try {
                ProfileStore.getInstance().deleteProfile(profileName)
            } catch (e: Exception) {
                // Profile delete na ho to bhi list se hata do; session
                // dobara use nahi hoga kyunki profile naam naya banta hai.
            }
        }
        employees.remove(emp)
        resultBlocks.remove(emp.id)
        renderResults()
        if (selectedId == emp.id) selectedId = employees.firstOrNull()?.id
        saveEmployees()
        refreshList()
        statusView.text = emp.name + " hat gaya."
    }

    // ---------- WebView banana (profile ke saath) ----------

    /**
     * WebView bana kar pehle container me lagata hai, phir employee ka
     * profile set karta hai (docs: profile sabse pehle set karo), phir
     * baaki settings. profileName null = default profile, setProfile
     * bilkul nahi bulaya jata taaki step-1 wala login wahi rahe.
     */
    private fun createWebView(emp: Employee, parent: ViewGroup): WebView? {
        val webView = WebView(this)
        if (parent is FrameLayout) {
            parent.addView(webView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        } else {
            parent.addView(webView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        val profileName = emp.profileName
        if (profileName != null) {
            if (!multiProfileSupported) {
                parent.removeView(webView)
                webView.destroy()
                return null
            }
            try {
                ProfileStore.getInstance().getOrCreateProfile(profileName)
                WebViewCompat.setProfile(webView, profileName)
            } catch (e: Exception) {
                parent.removeView(webView)
                webView.destroy()
                return null
            }
        }
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.databaseEnabled = true
        webView.settings.loadsImagesAutomatically = true
        webView.webChromeClient = WebChromeClient()
        val cookieManager = cookieManagerFor(emp)
        cookieManager.setAcceptCookie(true)
        try {
            cookieManager.setAcceptThirdPartyCookies(webView, true)
        } catch (e: Exception) {
            // Kuch WebView par ye mana ho sakta hai; sign-in phir bhi try hoga.
        }
        return webView
    }

    private fun cookieManagerFor(emp: Employee): CookieManager {
        val profileName = emp.profileName
        if (profileName != null && multiProfileSupported) {
            try {
                val profile = ProfileStore.getInstance().getProfile(profileName)
                if (profile != null) return profile.cookieManager
            } catch (e: Exception) {
                // Neeche default par gir jayega; sirf flush ke liye hai.
            }
        }
        return CookieManager.getInstance()
    }

    private fun flushCookies(emp: Employee?) {
        try {
            if (emp == null) CookieManager.getInstance().flush()
            else cookieManagerFor(emp).flush()
        } catch (e: Exception) {
            // Flush fail ho to bhi aage badho.
        }
    }

    // ---------- Sign-in (dikhne wala WebView) ----------

    private fun openSignIn() {
        val emp = selected() ?: run {
            statusView.text = "Pehle list se employee chuno."
            return
        }
        if (busy) {
            statusView.text = "Order ja raha hai, pehle woh pura hone do."
            return
        }
        closeSignIn(destroyOnly = true)
        val webView = createWebView(emp, signInContainer)
        if (webView == null) {
            statusView.text = emp.name + " ka alag profile is phone par nahi ban raha. " +
                "WebView update karke dekho."
            return
        }
        signInWebView = webView
        signInEmployeeId = emp.id
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                flushCookies(emp)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    signInStatus.text = "Page load nahi hua: " +
                        error.description + " (code " + error.errorCode + ")"
                }
            }
        }
        signInTitle.text = emp.name + " ka sign-in"
        signInStatus.text = "Uske apne Muse account se login karo. " +
            "Chat wala page aane par \"Sign-in ho gaya, wapas jao\" dabao."
        employeeContainer.visibility = View.GONE
        signInContainer.visibility = View.VISIBLE
        webView.loadUrl(MUSE_HOME)
    }

    private fun closeSignIn(destroyOnly: Boolean = false) {
        val emp = employeeById(signInEmployeeId)
        flushCookies(emp)
        signInWebView?.let {
            signInContainer.removeView(it)
            it.destroy()
        }
        signInWebView = null
        signInEmployeeId = null
        signInContainer.visibility = View.GONE
        employeeContainer.visibility = View.VISIBLE
        if (!destroyOnly && emp != null) {
            statusView.text = emp.name + " ka sign-in band. \"Login check\" dabakar " +
                "pakka kar lo, phir order bhejo."
        }
    }

    // ---------- Order bhejna (chhupa hua gateway WebView) ----------

    private fun queueProbe() {
        val emp = selected() ?: run {
            statusView.text = "Pehle list se employee chuno."
            return
        }
        enqueue(listOf(Job(emp.id, "", probeOnly = true)))
    }

    private fun sendToSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pehle list se employee chuno."
            return
        }
        val order = orderInput.text.toString().trim()
        if (order.isEmpty()) {
            statusView.text = "Pehle order likho."
            return
        }
        enqueue(listOf(Job(emp.id, order, probeOnly = false)))
    }

    private fun sendToAll() {
        val order = orderInput.text.toString().trim()
        if (order.isEmpty()) {
            statusView.text = "Pehle order likho."
            return
        }
        val targets = employees.filter { it.status != STATUS_LOGIN_NAHI }
        val skipped = employees.size - targets.size
        if (targets.isEmpty()) {
            statusView.text = "Koi employee login wala nahi hai. Pehle sign-in karo."
            return
        }
        if (skipped > 0) {
            statusView.text = skipped.toString() +
                " employee login bina chhod diye, baaki ko bhej raha hu."
        }
        enqueue(targets.map { Job(it.id, order, probeOnly = false) })
    }

    private fun enqueue(jobs: List<Job>) {
        if (busy || updateDownloading) {
            statusView.text = "Kaam chal raha hai, pehle woh pura hone do."
            return
        }
        if (signInWebView != null) closeSignIn()
        for (job in jobs) {
            val emp = employeeById(job.employeeId) ?: continue
            queue.add(job)
            setBlock(emp.id, emp.name + " — line me hai...")
        }
        refreshActionStates()
        if (!busy) processNext()
    }

    private fun processNext() {
        val job = queue.poll()
        if (job == null) {
            busy = false
            currentJob = null
            statusView.text = "Sab ho gaya. Jawab neeche hai."
            refreshActionStates()
            return
        }
        val emp = employeeById(job.employeeId)
        if (emp == null) {
            processNext()
            return
        }
        busy = true
        refreshActionStates()
        currentJob = job
        currentToken++
        val token = currentToken
        statusView.text = emp.name + ": shuru ho raha hai..."
        setBlock(emp.id, emp.name + " — shuru ho raha hai...")

        val webView = createWebView(emp, hiddenHolder)
        if (webView == null) {
            emp.status = STATUS_UNKNOWN
            saveEmployees()
            refreshList()
            setBlock(emp.id, emp.name + " — FAIL\nIs phone par alag profile " +
                "nahi ban raha. WebView update karke dekho.")
            processNext()
            return
        }
        gatewayWebView = webView
        webView.addJavascriptInterface(Bridge(emp.id, token), "AndroidBridge")
        var injected = false
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                flushCookies(emp)
                if (!injected && token == currentToken && url.startsWith(GATEWAY_PAGE)) {
                    injected = true
                    injectGateway(emp, job, token)
                }
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame && token == currentToken) {
                    finishCurrent(emp, emp.name + " — FAIL\nPage load nahi hua: " +
                        error.description + " (code " + error.errorCode + ")")
                }
            }
        }
        watchdog?.let { handler.removeCallbacks(it) }
        val wd = Runnable {
            if (token == currentToken) {
                finishCurrent(emp, emp.name + " — FAIL\n4 minute me jawab nahi aaya. " +
                    "Internet check karke dobara bhejo.")
            }
        }
        watchdog = wd
        handler.postDelayed(wd, 4 * 60 * 1000L)
        webView.loadUrl(GATEWAY_PAGE)
    }

    private fun injectGateway(emp: Employee, job: Job, token: Int) {
        val bundle = gatewayBundle ?: try {
            assets.open("gateway.js").bufferedReader().use { it.readText() }
                .also { gatewayBundle = it }
        } catch (e: Exception) {
            finishCurrent(emp, emp.name + " — FAIL\ngateway.js app ke andar nahi mila. " +
                "APK GitHub Actions se download karke install karo.")
            return
        }
        val webView = gatewayWebView ?: return
        statusView.text = emp.name + ": gateway load ho raha hai..."
        val script = ORDER_SCRIPT
            .replace("%ORDER%", JSONObject.quote(job.order))
            .replace("%SESSION%", JSONObject.quote(emp.sessionId ?: ""))
            .replace("%MODE%", JSONObject.quote(if (job.probeOnly) "probe" else "send"))
        webView.evaluateJavascript(bundle) {
            if (token == currentToken) webView.evaluateJavascript(script, null)
        }
    }

    private fun handleResult(employeeId: String, json: String) {
        val emp = employeeById(employeeId) ?: return
        val job = currentJob
        try {
            val obj = JSONObject(json)
            if (obj.optBoolean("ok")) {
                emp.status = STATUS_LOGIN_HAI
                if (obj.optBoolean("probeOnly")) {
                    finishCurrent(emp, emp.name + " — login hai ✓\n" +
                        "Ab order bhej sakte ho.")
                } else {
                    val sid = obj.optString("sessionId")
                    if (sid.isNotEmpty()) emp.sessionId = sid
                    val note = obj.optString("note")
                    finishCurrent(emp, emp.name + " ka jawab:\n\n" +
                        obj.optString("reply") +
                        if (note.isNotEmpty()) "\n\nNote: " + note else "")
                }
            } else {
                val step = obj.optString("step")
                if (step == "probe") emp.status = STATUS_LOGIN_NAHI
                val statusPart = if (obj.has("status") && !obj.isNull("status")) {
                    "\nStatus: " + obj.optString("status")
                } else ""
                finishCurrent(emp, emp.name + " — FAIL\nStep: " + step + statusPart +
                    "\nWajah: " + obj.optString("message") +
                    "\n\nAgar wajah sign-in ki hai, to is employee ko chun kar " +
                    "\"Sign-in karo\" se login pura karo, phir dobara bhejo." +
                    if (job != null && !job.probeOnly) "" else "")
            }
        } catch (e: Exception) {
            finishCurrent(emp, emp.name + " — result samajh nahi aaya:\n" + json)
        }
    }

    private fun finishCurrent(emp: Employee, blockText: String) {
        watchdog?.let { handler.removeCallbacks(it) }
        watchdog = null
        currentToken++ // purane callbacks ab ignore honge
        gatewayWebView?.let {
            hiddenHolder.removeView(it)
            it.destroy()
        }
        gatewayWebView = null
        currentJob = null
        setBlock(emp.id, blockText)
        saveEmployees()
        refreshList()
        processNext()
    }

    private fun setBlock(employeeId: String, text: String) {
        resultBlocks[employeeId] = text
        renderResults()
    }

    private fun renderResults() {
        resultView.text = if (resultBlocks.isEmpty()) {
            "Jawab yaha aayega."
        } else {
            resultBlocks.values.joinToString("\n\n———\n\n")
        }
        resultScroll.post { resultScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun copyResults() {
        val text = resultView.text.toString()
        if (text.isBlank() || text == "Jawab yaha aayega.") {
            statusView.text = "Copy karne ke liye pehle jawab aane do."
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Muse ka jawab", text))
        statusView.text = "Jawab copy ho gaya. Jaha chaho paste kar do."
    }

    // ---------- Automatic update ----------

    @Suppress("DEPRECATION")
    private fun currentVersionCode(): Long {
        return try {
            val info = packageManager.getPackageInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
            else info.versionCode.toLong()
        } catch (e: Exception) {
            0L
        }
    }

    /**
     * Repo ke mobile/version.json se naya version check karta hai.
     * App khulte hi chup-chaap check hota hai (naya mile tabhi bolta
     * hai); button se check karne par har haal me jawab deta hai.
     * Release/APK na mile to saaf error, crash kabhi nahi.
     */
    private fun checkForUpdate(manual: Boolean) {
        if (updateDownloading) {
            if (manual) statusView.text = "Update download ho raha hai, ruko."
            return
        }
        if (manual) statusView.text = "Update check ho raha hai..."
        Thread {
            var connection: HttpURLConnection? = null
            try {
                connection = URL(VERSION_JSON_URL).openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.setRequestProperty("Cache-Control", "no-cache")
                val code = connection.responseCode
                if (code != 200) {
                    runOnUiThread {
                        if (manual) statusView.text =
                            "Update check nahi hua (status " + code + "). " +
                                "Internet check karke dobara try karo."
                    }
                    return@Thread
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val obj = JSONObject(body)
                val latestCode = obj.optLong("versionCode", 0L)
                val latestName = obj.optString("versionName", "")
                val apkUrl = obj.optString("apkUrl", "")
                val note = obj.optString("note", "")
                runOnUiThread {
                    when {
                        latestCode > currentVersionCode() && apkUrl.isNotEmpty() ->
                            showUpdateDialog(latestCode, latestName, apkUrl, note)
                        manual -> statusView.text =
                            "App sabse naya hai. Koi update nahi hai."
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (manual) statusView.text =
                        "Update check nahi hua: " + (e.message ?: "internet ki dikkat") +
                            ". Dobara try karo."
                }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private fun showUpdateDialog(
        latestCode: Long, latestName: String, apkUrl: String, note: String
    ) {
        val message = "Naya version " + latestName + " taiyaar hai." +
            if (note.isNotEmpty()) "\n\n" + note else ""
        AlertDialog.Builder(this)
            .setTitle("Update aaya hai")
            .setMessage(message + "\n\nUpdate karne par login aur employee bache rahenge.")
            .setPositiveButton("Update karo") { _, _ ->
                startUpdateDownload(latestCode, apkUrl)
            }
            .setNegativeButton("Baad me", null)
            .show()
    }

    private fun startUpdateDownload(latestCode: Long, apkUrl: String) {
        if (busy) {
            statusView.text = "Order ja raha hai, pehle woh pura hone do, phir update karo."
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !packageManager.canRequestPackageInstalls()
        ) {
            AlertDialog.Builder(this)
                .setTitle("Install ki ijazat chahiye")
                .setMessage(
                    "Update install karne ke liye is app ko ijazat deni hogi. " +
                        "\"Ijazat do\" dabao, waha is app ke liye " +
                        "\"Allow\" on karo, phir wapas aakar dobara " +
                        "\"Update check karo\" dabao.")
                .setPositiveButton("Ijazat do") { _, _ ->
                    try {
                        startActivity(Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + packageName)))
                    } catch (e: Exception) {
                        statusView.text = "Settings nahi khula. Phone ki Settings me " +
                            "jaakar is app ko install ki ijazat do."
                    }
                }
                .setNegativeButton("Baad me", null)
                .show()
            return
        }
        try {
            val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            if (dir != null) {
                val old = File(dir, "app-update-" + latestCode + ".apk")
                if (old.exists()) old.delete()
            }
            val request = DownloadManager.Request(Uri.parse(apkUrl))
                .setTitle("Muse4AI Mobile update")
                .setDescription("Naya version download ho raha hai")
                .setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(
                    this, Environment.DIRECTORY_DOWNLOADS,
                    "app-update-" + latestCode + ".apk")
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            updateDownloadId = manager.enqueue(request)
            updateDownloading = true
            refreshActionStates()
            statusView.text = "Update download ho raha hai... 0%"
            registerUpdateReceiver()
            pollUpdateProgress(manager)
        } catch (e: Exception) {
            updateDownloading = false
            refreshActionStates()
            statusView.text = "Update download shuru nahi hua: " +
                (e.message ?: "wajah nahi mili") + ". Dobara try karo."
        }
    }

    @Suppress("UnspecifiedRegisterReceiverFlag")
    private fun registerUpdateReceiver() {
        unregisterUpdateReceiver()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                if (id == updateDownloadId) finishUpdateDownload()
            }
        }
        updateReceiver = receiver
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    private fun unregisterUpdateReceiver() {
        updateReceiver?.let {
            try { unregisterReceiver(it) } catch (e: Exception) { }
        }
        updateReceiver = null
    }

    private fun pollUpdateProgress(manager: DownloadManager) {
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (!updateDownloading) return
                try {
                    val cursor = manager.query(
                        DownloadManager.Query().setFilterById(updateDownloadId))
                    if (cursor != null && cursor.moveToFirst()) {
                        val status = cursor.getInt(cursor.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_STATUS))
                        val done = cursor.getLong(cursor.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val total = cursor.getLong(cursor.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        cursor.close()
                        if (status == DownloadManager.STATUS_SUCCESSFUL) {
                            finishUpdateDownload()
                            return
                        }
                        if (status == DownloadManager.STATUS_FAILED) {
                            finishUpdateDownload()
                            return
                        }
                        if (total > 0) {
                            statusView.text = "Update download ho raha hai... " +
                                (done * 100 / total) + "%"
                        }
                    } else {
                        cursor?.close()
                    }
                } catch (e: Exception) {
                    // Progress na mile to bhi download chalta rahega;
                    // complete wala signal install khol dega.
                }
                handler.postDelayed(this, 700)
            }
        }, 700)
    }

    private fun finishUpdateDownload() {
        if (!updateDownloading) return
        updateDownloading = false
        unregisterUpdateReceiver()
        refreshActionStates()
        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri = try {
            manager.getUriForDownloadedFile(updateDownloadId)
        } catch (e: Exception) {
            null
        }
        if (uri == null) {
            statusView.text = "Update download nahi hua. Internet check karke " +
                "\"Update check karo\" dobara dabao."
            return
        }
        statusView.text = "Update download ho gaya. Install wala page khul raha hai."
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            statusView.text = "Install wala page nahi khula: " +
                (e.message ?: "wajah nahi mili") +
                ". Downloads me app-update wali file se install kar lo."
        }
    }

    override fun onDestroy() {
        unregisterUpdateReceiver()
        super.onDestroy()
    }

    override fun onPause() {
        flushCookies(null)
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val webView = signInWebView
        if (signInContainer.visibility == View.VISIBLE && webView != null) {
            if (webView.canGoBack()) webView.goBack() else closeSignIn()
        } else {
            super.onBackPressed()
        }
    }

    companion object {
        private const val PREFS = "employees"
        private const val KEY_EMPLOYEES = "employees_v1"
        private const val KEY_SELECTED = "selected_id"
        private const val KEY_DEFAULT_USED = "default_profile_used"
        private const val STATUS_UNKNOWN = "unknown"
        private const val STATUS_LOGIN_HAI = "login_hai"
        private const val STATUS_LOGIN_NAHI = "login_nahi"
        private const val MUSE_HOME = "https://muse.ai/"
        private const val GATEWAY_PAGE = "https://muse.ai/robots.txt"
        private const val VERSION_JSON_URL =
            "https://raw.githubusercontent.com/indianequipments092-commits/" +
                "muse4ai_for_mobile/main/mobile/version.json"

        // Desktop ke window.__msg API par chalta hai (gatewayPage.ts),
        // bilkul step-1 jaisa. %ORDER%/%SESSION%/%MODE% app bhar deta hai.
        // Session id diya ho to wahi chat aage badhti hai, warna nayi chat.
        private val ORDER_SCRIPT = """
            (function () {
              var orderText = %ORDER%;
              var givenSession = %SESSION%;
              var mode = %MODE%;
              function send(o) { AndroidBridge.onResult(JSON.stringify(o)); }
              function progress(m) { AndroidBridge.onProgress(m); }
              function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
              (async function () {
                try {
                  if (!window.__msg) {
                    send({ ok: false, step: 'inject', message: 'gateway bundle load nahi hua' });
                    return;
                  }
                  progress('Muse se connect ho raha hai...');
                  var probe = await window.__msg.probe();
                  if (!probe.ok) {
                    send({ ok: false, step: 'probe', status: probe.status,
                           message: probe.message || 'sign-in check fail' });
                    return;
                  }
                  if (mode === 'probe') {
                    send({ ok: true, probeOnly: true });
                    return;
                  }
                  progress('Connect ho gaya. Order bhej raha hu...');
                  var sessionId = givenSession || crypto.randomUUID();
                  try { await window.__msg.subscribe(sessionId); } catch (e) {}
                  var sent = await window.__msg.send(
                    sessionId,
                    [{ type: 'text', text: orderText }],
                    'muse4ai-mobile'
                  );
                  var ack = null;
                  for (var i = 0; i < 60; i++) {
                    var a = window.__msg.ack(sent.stream);
                    if (a.done) { ack = a; break; }
                    await sleep(1000);
                  }
                  if (ack && ack.ack && ack.ack.sessionId) sessionId = ack.ack.sessionId;
                  if (ack && ack.status && ack.status !== 200) {
                    send({ ok: false, step: 'send', status: ack.status,
                           message: JSON.stringify(ack.ack) });
                    return;
                  }
                  progress('Order gaya. Jawab ka wait kar raha hu...');
                  var lastText = '';
                  for (var j = 0; j < 60; j++) {
                    await sleep(3000);
                    var h = await window.__msg.history(sessionId, 20);
                    if (h.status === 200 && h.history && h.history.turns &&
                        h.history.turns.length) {
                      var turn = h.history.turns[h.history.turns.length - 1];
                      if (turn.assistant && turn.assistant.text) {
                        lastText = turn.assistant.text;
                        if (turn.assistant.final || turn.status === 'completed') {
                          send({ ok: true, sessionId: sessionId, reply: lastText });
                          return;
                        }
                      }
                    }
                  }
                  if (lastText) {
                    send({ ok: true, sessionId: sessionId, reply: lastText,
                           note: 'jawab aaya par final status time par nahi mila' });
                  } else {
                    send({ ok: false, step: 'wait', sessionId: sessionId,
                           message: '3 minute me jawab nahi aaya' });
                  }
                } catch (e) {
                  send({ ok: false, step: 'exception',
                         message: String((e && e.message) || e) });
                }
              })();
            })();
        """.trimIndent()
    }
}
