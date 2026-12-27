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
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Base64
import android.text.TextUtils
import android.view.Gravity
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
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Design 7 "Minimal Saada" (user ne 10 HTML design me se 7 chuna):
 * saaf halka background, safed card patli border ke saath, ek shaant
 * hara accent rang, bade saaf akshar, vector icon, kam sajawat.
 * Sirf look badla hai — kaam, data keys aur profile waisi hi hain.
 * Step 5: Muse4AI jaisa tab wala UI (Team / Kaam / Approval / Settings),
 * employee card+page, task page. Data keys step-4 wale hi hain, isliye
 * update par employee/login/master/role/note/history sab bache rehte hain.
 * Step 4: approval list + task history + employee note + file.
 * Step 3: employee + master layer.
 *
 * - Master: ek chuna hua signed-in employee boss banta hai. User bada
 *   order deta hai, master sirf JSON plan deta hai (kis worker ko kya
 *   subtask), user plan pakka kare tabhi subtask jate hain, phir sab
 *   jawab master ko wapas jaakar final jawab banta hai. Koi API key
 *   ya bahari AI service nahi — master bhi ek Muse account hi hai.
 *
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
        var status: String = STATUS_UNKNOWN,
        var role: String = "",
        var note: String = ""
    )

    private data class TaskRecord(
        val id: String,
        val timeMs: Long,
        val kind: String,
        val target: String,
        val order: String,
        var status: String,
        var finalText: String = "",
        // Step 5 ke naye field; purani history me ye nahi hain, isliye
        // load karte time default milta hai — purana data nahi udta.
        var empId: String = "",
        var choices: List<String> = emptyList(),
        var code: String = ""
    )

    // tag: direct / probe / approval_check / master_plan / worker / master_final
    private data class Job(
        val employeeId: String, val order: String,
        val probeOnly: Boolean, val tag: String = "direct",
        val fileName: String = "", val fileMime: String = "",
        val fileB64: String = ""
    )

    private val employees = mutableListOf<Employee>()
    private var selectedId: String? = null
    private var masterId: String? = null
    private var defaultProfileUsed = false

    private lateinit var statusView: TextView
    private lateinit var listContainer: LinearLayout
    private lateinit var nameInput: EditText
    private lateinit var orderInput: EditText
    private lateinit var fileLabel: TextView
    private lateinit var approvalContainer: LinearLayout
    private lateinit var historyContainer: LinearLayout
    private lateinit var signInBackButton: Button
    private lateinit var masterLabel: TextView
    private lateinit var planContainer: LinearLayout
    private lateinit var planView: TextView
    private lateinit var fallbackButton: Button
    private lateinit var stopButton: Button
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
    private var signInApprovalMode = false
    private val approvalStates = LinkedHashMap<String, String>()
    private val tasks = mutableListOf<TaskRecord>()
    private var activeTaskId: String? = null
    private var activeTaskOpen = false
    private var taskOkCount = 0
    private var taskFailCount = 0
    private var currentJobCounted = false
    private var pendingFileName = ""
    private var pendingFileMime = ""
    private var pendingFileB64 = ""
    private var pendingSaveText = ""
    // Step 5 tab UI
    private var currentTab = "kaam"
    private val tabPages = LinkedHashMap<String, View>()
    private val tabButtons = LinkedHashMap<String, Button>()
    private lateinit var detailContainer: LinearLayout
    private lateinit var detailTitle: TextView
    private lateinit var detailInfo: TextView
    private lateinit var detailNameInput: EditText
    private lateinit var detailRoleInput: EditText
    private lateinit var detailNoteInput: EditText
    private lateinit var taskContainer: LinearLayout
    private lateinit var taskTitle: TextView
    private lateinit var taskBody: TextView
    private lateinit var taskFollowInput: EditText
    private lateinit var taskChoiceContainer: LinearLayout
    private lateinit var choiceContainer: LinearLayout
    private var openTaskId: String? = null

    private val queue = ArrayDeque<Job>()
    private var busy = false
    private var currentJob: Job? = null
    private var currentToken = 0
    private var gatewayWebView: WebView? = null
    private var gatewayBundle: String? = null
    private val resultBlocks = LinkedHashMap<String, String>()
    // Master flow ki haalat
    private var flowStage = "none" // none / planning / working / finalizing
    private var stopRequested = false
    private var masterOrder = ""
    private var pendingPlan: List<Pair<String, String>>? = null
    private val workerReplies = LinkedHashMap<String, String>()
    private var finalBlock = ""
    private var finalReplyText = ""
    private var lastOutcomeOk = false
    private var lastOutcomeReply = ""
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
        // Minimal Saada: upar-neeche ki patti bhi halki safed.
        window.statusBarColor = Color.rgb(250, 250, 248)
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        loadEmployees()
        loadTasks()
        buildUi()
        refreshList()
        refreshApprovalList()
        refreshHistory()
        showTab("kaam")
        statusView.text = when {
            employees.size == 1 && employees[0].profileName == null ->
                "Pehla employee taiyaar hai — step-1 wala login isi me hai.\n" +
                    "Kaam tab me order likho, ya Team tab me naya employee jodo."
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

    // Design 7 Minimal Saada ke rang: halka background, safed card,
    // patli halki border, ek shaant hara accent. Chamkila kuch nahi.
    private val colBg = Color.rgb(250, 250, 248)
    private val colCard = Color.WHITE
    private val colBorder = Color.rgb(230, 230, 225)
    private val colInk = Color.rgb(26, 26, 24)
    private val colMuted = Color.rgb(107, 107, 102)
    private val colAccent = Color.rgb(47, 125, 107)
    private val colAccentSoft = Color.rgb(234, 243, 240)
    private val colDanger = Color.rgb(176, 64, 54)

    private fun icon(res: Int, tint: Int, sizeDp: Int = 20): Drawable? = try {
        getDrawable(res)?.mutate()?.apply {
            setTint(tint)
            setBounds(0, 0, dp(sizeDp), dp(sizeDp))
        }
    } catch (e: Exception) {
        null
    }

    private fun label(text: String, size: Float = 15f,
                      color: Int = Color.rgb(107, 107, 102)): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            setLineSpacing(0f, 1.3f)
            setPadding(0, dp(4), 0, dp(4))
        }

    // Saada safed input dabba: patli border, andar jagah, bada akshar.
    private fun input(hintText: String = "", single: Boolean = false,
                      minL: Int = 1): EditText =
        EditText(this).apply {
            hint = hintText
            setSingleLine(single)
            minLines = minL
            textSize = 16f
            setTextColor(colInk)
            setHintTextColor(Color.rgb(160, 160, 152))
            setLineSpacing(0f, 1.3f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = cardBackground(colCard, colBorder)
        }

    // Saada button: safed, patli border, bade akshar, bada tap area.
    // primary = accent bhara hua (sabse bada kaam), baaki safed.
    private fun button(text: String, track: Boolean = true,
                       primary: Boolean = false, iconRes: Int = 0,
                       onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 15f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            minHeight = dp(52)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setTextColor(if (primary) Color.WHITE else colInk)
            background = cardBackground(
                if (primary) colAccent else colCard,
                if (primary) colAccent else colBorder)
            stateListAnimator = null
            elevation = 0f
            if (iconRes != 0) {
                setCompoundDrawables(
                    icon(iconRes, if (primary) Color.WHITE else colAccent, 18),
                    null, null, null)
                compoundDrawablePadding = dp(8)
            }
            if (track) actionButtons.add(this)
            setOnClickListener { onClick() }
        }

    // Kaam chal raha ho to action button band, taaki double-tap se
    // wahi order do baar na jaye. Update download ke time bhi band.
    private fun refreshActionStates() {
        val enabled = !busy && !updateDownloading
        for (b in actionButtons) {
            b.isEnabled = enabled
            b.alpha = if (enabled) 1f else 0.45f
        }
        if (::approvalContainer.isInitialized) {
            for (i in 0 until approvalContainer.childCount) {
                val rowView = approvalContainer.getChildAt(i) as? ViewGroup ?: continue
                for (j in 0 until rowView.childCount) {
                    val child = rowView.getChildAt(j)
                    if (child is Button) {
                        child.isEnabled = enabled
                        child.alpha = if (enabled) 1f else 0.45f
                    }
                }
            }
        }
        if (::stopButton.isInitialized) {
            stopButton.isEnabled = busy
            stopButton.alpha = if (busy) 1f else 0.45f
        }
        refreshTabBadges()
    }

    private fun row(vararg buttons: Button): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            for ((i, b) in buttons.withIndex()) {
                val lp = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (i > 0) lp.leftMargin = dp(10)
                lp.topMargin = dp(6)
                lp.bottomMargin = dp(6)
                addView(b, lp)
            }
        }

    // Card jaisa dabba: gol kone, halka rang, saaf kinara.
    private fun cardBackground(fill: Int, stroke: Int,
                               strokeDp: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(fill)
            setStroke(dp(strokeDp), stroke)
        }

    private fun sectionTitle(text: String): TextView =
        label(text, 20f, colInk).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(22), 0, dp(8))
        }

    private fun tabPage(): Pair<ScrollView, LinearLayout> {
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(28))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(inner, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return scroll to inner
    }

    private fun showTab(tab: String) {
        currentTab = tab
        for ((name, page) in tabPages) {
            page.visibility = if (name == tab) View.VISIBLE else View.GONE
        }
        refreshTabBadges()
    }

    // Badge sirf sachhi ginati se: chal raha kaam aur last approval
    // check me ruke lage employee. Andaz wala badge nahi.
    private fun refreshTabBadges() {
        if (tabButtons.isEmpty()) return
        val ruke = approvalStates.values.count { it.contains("ruka") }
        val labels = mapOf(
            "team" to "Team",
            "kaam" to if (busy) "Kaam ●" else "Kaam",
            "approval" to if (ruke > 0) "Approval ($ruke)" else "Approval",
            "settings" to "Settings"
        )
        for ((name, btn) in tabButtons) {
            btn.text = labels[name] ?: name
            val active = name == currentTab
            btn.setTypeface(btn.typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
            btn.setTextColor(if (active) colAccent else colMuted)
            btn.background = cardBackground(
                if (active) colAccentSoft else Color.TRANSPARENT,
                Color.TRANSPARENT)
            btn.compoundDrawables[1]?.setTint(if (active) colAccent else colMuted)
        }
    }

    private fun buildUi() {
        // Step 5: Muse4AI ke sidebar jaisa neeche tab wala UI —
        // Team / Kaam / Approval / Settings, har tab apni screen.
        // Sign-in aur employee/task page upar full-screen khulte hain.
        val root = FrameLayout(this)
        val mainRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colBg)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(2))
        }
        header.addView(label("Muse4AI Mobile", 24f, colInk).apply {
            setTypeface(typeface, Typeface.BOLD)
        })
        statusView = label("")
        header.addView(statusView)
        mainRoot.addView(header)

        val tabContent = FrameLayout(this)
        mainRoot.addView(tabContent, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---- TEAM tab: employee card list + naya employee ----
        val (teamScroll, teamRoot) = tabPage()
        teamRoot.addView(sectionTitle("Team — employee list"))
        teamRoot.addView(label("Card par tap karo to employee ka page khulega: " +
            "sign-in, master, role, note, order — sab wahi."))
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        teamRoot.addView(listContainer)
        teamRoot.addView(sectionTitle("Naya employee jodo"))
        nameInput = input("Naye employee ka naam, jese MH12", single = true)
        teamRoot.addView(nameInput)
        teamRoot.addView(row(button("Employee jodo", primary = true) { addEmployee() }))
        tabContent.addView(teamScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        tabPages["team"] = teamScroll

        // ---- KAAM tab: order composer + plan + jawab + purane kaam ----
        val (kaamScroll, kaamRoot) = tabPage()
        kaamRoot.addView(sectionTitle("Kaam — order do"))
        masterLabel = label("", 16f, colInk)
        kaamRoot.addView(masterLabel)
        orderInput = input("Order likho, jese: aaj ka kaam batao", minL = 3)
        kaamRoot.addView(orderInput)
        fileLabel = label("File: koi file nahi judi hai.")
        kaamRoot.addView(fileLabel)
        kaamRoot.addView(row(
            button("File jodo", iconRes = R.drawable.ic_attach) { pickFile() },
            button("File hatao") { clearPendingFile(manual = true) }
        ))
        kaamRoot.addView(row(
            button("Master ko order do", primary = true,
                iconRes = R.drawable.ic_send) { startMasterOrder() },
            button("Roko", track = false,
                iconRes = R.drawable.ic_stop) { stopFlow() }.also { stopButton = it }
        ))
        kaamRoot.addView(row(
            button("Is employee ko bhejo") { sendToSelected() },
            button("Sabko bhejo") { sendToAll() }
        ))
        kaamRoot.addView(label("Chuna hua employee Team tab ke card se badalta hai."))

        // Plan preview: master ka plan yaha dikhta hai; user pakka kare
        // tabhi subtask jate hain. Parse fail ho to fallback button dikhta hai.
        planContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = cardBackground(colAccentSoft, Color.rgb(196, 220, 211))
            setPadding(dp(16), dp(10), dp(16), dp(14))
        }
        planView = TextView(this).apply {
            textSize = 16f
            setTextColor(colInk)
            setLineSpacing(0f, 1.35f)
            setPadding(0, dp(8), 0, dp(8))
            setTextIsSelectable(true)
        }
        planContainer.addView(planView)
        planContainer.addView(row(
            button("Plan pakka, kaam baanto", primary = true) { confirmPlan() },
            button("Plan radd karo") { cancelPlan() }
        ))
        fallbackButton = button("Sabko wahi order bhejo") { fallbackSendAll() }
        planContainer.addView(fallbackButton)
        kaamRoot.addView(planContainer)

        // Choice aaya ho to option button yaha dikhte hain.
        choiceContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        kaamRoot.addView(choiceContainer)

        kaamRoot.addView(sectionTitle("Jawab"))
        resultView = TextView(this).apply {
            textSize = 16f
            setTextColor(colInk)
            setLineSpacing(0f, 1.35f)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setTextIsSelectable(true)
            text = "Jawab yaha aayega."
            background = cardBackground(colCard, colBorder)
        }
        resultScroll = ScrollView(this).apply {
            addView(resultView)
            setOnTouchListener { v, _ ->
                v.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
        kaamRoot.addView(resultScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(260)))
        kaamRoot.addView(row(
            button("Final jawab copy karo",
                iconRes = R.drawable.ic_copy) { copyFinal() },
            button("Jawab copy karo",
                iconRes = R.drawable.ic_copy) { copyResults() }
        ))
        kaamRoot.addView(row(
            button("Final share karo",
                iconRes = R.drawable.ic_share) { shareFinal() },
            button("Final .txt save karo") { saveFinalTxt() }
        ))
        kaamRoot.addView(sectionTitle("Purane kaam"))
        kaamRoot.addView(label("Tap karke task page kholo: final jawab, " +
            "follow-up aur phir chalana wahi milega."))
        historyContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        kaamRoot.addView(historyContainer)
        tabContent.addView(kaamScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        tabPages["kaam"] = kaamScroll

        // ---- APPROVAL tab ----
        val (approvalScroll, approvalRoot) = tabPage()
        approvalRoot.addView(sectionTitle("Approval — sab employee ek jagah"))
        approvalRoot.addView(label(
            "Allow wala tap tumhara hi rahega, employee ke Muse page par. " +
                "Pakka approval card hai ya nahi, ye page kholne par dikhega."))
        approvalRoot.addView(row(
            button("Approval check karo", primary = true) { queueApprovalCheck() }
        ))
        approvalContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        approvalRoot.addView(approvalContainer)
        tabContent.addView(approvalScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        tabPages["approval"] = approvalScroll

        // ---- SETTINGS tab ----
        val (settingsScroll, settingsRoot) = tabPage()
        settingsRoot.addView(sectionTitle("Settings"))
        settingsRoot.addView(label("Version: " + appVersionName() +
            " (automatic update chalu hai — naya version aane par app khud batayega)"))
        settingsRoot.addView(row(
            button("Update check karo", primary = true) { checkForUpdate(manual = true) }
        ))
        settingsRoot.addView(row(
            button("History saaf karo") { confirmClearHistory() }
                .also { it.setTextColor(colDanger) }
        ))
        settingsRoot.addView(sectionTitle("Kaise istemal karein"))
        settingsRoot.addView(label(
            "1. Team tab me employee jodo, card tap karke uska sign-in karo.\n" +
                "2. Ek employee ko Master (boss) banao.\n" +
                "3. Kaam tab me bada order likh kar \"Master ko order do\" dabao.\n" +
                "4. Master ka plan dekho, sahi lage to \"Plan pakka\" dabao.\n" +
                "5. Final jawab sabse upar aayega; purane kaam neeche milenge.\n" +
                "6. Approval tab me ruka kaam dekho, page khol kar Allow karo."))
        settingsRoot.addView(sectionTitle("App ke baare me"))
        settingsRoot.addView(label(
            "Ye phone par Muse4AI jaisa app hai. Har employee ek alag Muse " +
                "account hai, login alag-alag profile me rehta hai, account mix " +
                "nahi hote. App password kabhi nahi maangta, kabhi store nahi karta. " +
                "Master bhi ek signed-in Muse account hi hai — koi API key nahi."))
        tabContent.addView(settingsScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        tabPages["settings"] = settingsScroll

        // ---- Neeche tab bar: safed, upar patli line, icon + naam ----
        mainRoot.addView(View(this).apply { setBackgroundColor(colBorder) },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        val tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10), dp(8), dp(10), dp(12))
            setBackgroundColor(Color.WHITE)
        }
        for ((name, text, iconRes) in listOf(
            Triple("team", "Team", R.drawable.ic_team),
            Triple("kaam", "Kaam", R.drawable.ic_kaam),
            Triple("approval", "Approval", R.drawable.ic_approval),
            Triple("settings", "Settings", R.drawable.ic_settings))) {
            val b = Button(this).apply {
                this.text = text
                isAllCaps = false
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(4), dp(8), dp(4), dp(6))
                background = cardBackground(Color.TRANSPARENT, Color.TRANSPARENT)
                stateListAnimator = null
                elevation = 0f
                setCompoundDrawables(null, icon(iconRes, colMuted, 22), null, null)
                compoundDrawablePadding = dp(3)
                setOnClickListener { showTab(name) }
            }
            tabButtons[name] = b
            val lp = LinearLayout.LayoutParams(0, dp(62), 1f)
            lp.setMargins(dp(3), 0, dp(3), 0)
            tabBar.addView(b, lp)
        }
        mainRoot.addView(tabBar)
        employeeContainer = mainRoot
        root.addView(mainRoot, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- Employee page (full-screen overlay) ----
        detailContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(16))
            setBackgroundColor(colBg)
            visibility = View.GONE
        }
        val detailScrollInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val detailScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(detailScrollInner, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        detailContainer.addView(detailScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        detailTitle = sectionTitle("Employee")
        detailScrollInner.addView(detailTitle)
        detailInfo = label("")
        detailScrollInner.addView(detailInfo)
        detailScrollInner.addView(row(
            button("Sign-in karo", primary = true) { openSignIn() },
            button("Login check") { queueProbe() }
        ))
        detailScrollInner.addView(row(
            button("Master banao") { makeSelectedMaster() },
            button("Is employee ko order bhejo") {
                showTab("kaam")
                closeEmployeeDetail()
                statusView.text = (selected()?.name ?: "Employee") +
                    " chuna hai. Order likh kar \"Is employee ko bhejo\" dabao."
            }
        ))
        detailScrollInner.addView(label("Role (jese Scriptwriter, khali = role hatao):"))
        detailRoleInput = input(single = true)
        detailScrollInner.addView(detailRoleInput)
        detailScrollInner.addView(row(button("Role lagao") { setRoleSelected() }))
        detailScrollInner.addView(label("Note/yaad (har order ke saath khud judegi):"))
        detailNoteInput = input(minL = 2)
        detailScrollInner.addView(detailNoteInput)
        detailScrollInner.addView(row(button("Note lagao") { setNoteSelected() }))
        detailScrollInner.addView(label("Naam badlo:"))
        detailNameInput = input(single = true)
        detailScrollInner.addView(detailNameInput)
        detailScrollInner.addView(row(
            button("Naam badlo") { renameSelected() },
            button("Nayi chat") { resetChat() }
        ))
        detailScrollInner.addView(row(
            button("Employee hatao") { confirmRemove() }
                .also { it.setTextColor(colDanger) }
        ))
        detailContainer.addView(button("Wapas jao", track = false) {
            closeEmployeeDetail()
        })
        root.addView(detailContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- Task page (full-screen overlay) ----
        taskContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(16))
            setBackgroundColor(colBg)
            visibility = View.GONE
        }
        val taskScrollInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val taskScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(taskScrollInner, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        taskContainer.addView(taskScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        taskTitle = sectionTitle("Kaam")
        taskScrollInner.addView(taskTitle)
        taskBody = TextView(this).apply {
            textSize = 16f
            setTextColor(colInk)
            setLineSpacing(0f, 1.35f)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setTextIsSelectable(true)
            background = cardBackground(colCard, colBorder)
        }
        taskScrollInner.addView(taskBody)
        taskChoiceContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        taskScrollInner.addView(taskChoiceContainer)
        taskScrollInner.addView(label("Follow-up (usi employee/master ko jayega):"))
        taskFollowInput = input("Follow-up likho", minL = 2)
        taskScrollInner.addView(taskFollowInput)
        taskScrollInner.addView(row(
            button("Follow-up bhejo", primary = true,
                iconRes = R.drawable.ic_send) { sendTaskFollowUp() },
            button("Phir chalao") { runTaskAgain() }
        ))
        taskScrollInner.addView(row(
            button("Final jawab copy karo",
                iconRes = R.drawable.ic_copy) { copyTaskFinal() },
            button("Final share karo",
                iconRes = R.drawable.ic_share) { shareTaskFinal() }
        ))
        taskContainer.addView(button("Wapas jao", track = false) {
            closeTaskPage()
        })
        root.addView(taskContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- Sign-in screen (full-screen, waisa hi jaisa pehle) ----
        signInContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(16))
            setBackgroundColor(colBg)
            visibility = View.GONE
        }
        signInTitle = label("Sign-in", 22f, colInk).apply {
            setTypeface(typeface, Typeface.BOLD)
        }
        signInContainer.addView(signInTitle)
        signInStatus = label(
            "Apne Muse account se login karo. Chat wala page aane par " +
                "\"Sign-in ho gaya, wapas jao\" dabao.")
        signInContainer.addView(signInStatus)
        signInBackButton = button("Sign-in ho gaya, wapas jao",
            track = false, primary = true) { closeSignIn() }
        signInContainer.addView(signInBackButton)
        // Sign-in WebView iske baad judta hai aur bachi hui poori
        // screen leta hai (createWebView weight 1 deta hai).
        root.addView(signInContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Gateway wala WebView hamesha chhupa rahega: robots wala lamba
        // text screen par kabhi nahi dikhega.
        hiddenHolder = FrameLayout(this).apply { visibility = View.INVISIBLE }
        root.addView(hiddenHolder, FrameLayout.LayoutParams(dp(2), dp(2)))

        setContentView(root)
        showTab(currentTab)
    }

    private fun appVersionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    // ---------- Employee page ----------

    private fun openEmployeeDetail(emp: Employee) {
        selectedId = emp.id
        saveEmployees()
        refreshList()
        detailTitle.setCompoundDrawables(
            if (emp.id == masterId) icon(R.drawable.ic_star, colAccent, 20) else null,
            null, null, null)
        detailTitle.compoundDrawablePadding = dp(8)
        detailTitle.text = emp.name +
            if (emp.id == masterId) " (Master)" else ""
        detailInfo.text = "Login haal: " + statusText(emp) +
            "\nRole: " + if (emp.role.isEmpty()) "(koi role nahi)" else emp.role +
            "\nNote: " + if (emp.note.isEmpty()) "(koi note nahi)" else emp.note +
            "\nChat: " + if (emp.sessionId.isNullOrEmpty()) "abhi koi chat nahi"
            else "purani chat chal rahi hai"
        detailRoleInput.setText(emp.role)
        detailNoteInput.setText(emp.note)
        detailNameInput.setText(emp.name)
        detailContainer.visibility = View.VISIBLE
    }

    private fun closeEmployeeDetail() {
        if (::detailContainer.isInitialized) detailContainer.visibility = View.GONE
    }

    // ---------- Task page ----------

    private fun openTaskPage(task: TaskRecord) {
        openTaskId = task.id
        val fmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
        taskTitle.text = (if (task.code.isNotEmpty()) task.code + " • " else "") +
            task.kind
        taskBody.text = "Time: " + fmt.format(Date(task.timeMs)) +
            "\nKis ko: " + task.target +
            "\nStatus: " + task.status +
            "\n\nOrder:\n" + task.order +
            "\n\nFinal jawab:\n" +
            if (task.finalText.isBlank()) "(final jawab nahi aaya)" else task.finalText
        taskFollowInput.text.clear()
        renderChoiceButtons(taskChoiceContainer, task.empId, task.choices)
        taskContainer.visibility = View.VISIBLE
    }

    private fun closeTaskPage() {
        if (::taskContainer.isInitialized) taskContainer.visibility = View.GONE
        openTaskId = null
    }

    private fun openTask(): TaskRecord? = tasks.firstOrNull { it.id == openTaskId }

    private fun copyTaskFinal() {
        val task = openTask() ?: return
        if (task.finalText.isBlank()) {
            statusView.text = "Is kaam ka final jawab nahi hai."
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Purana final jawab", task.finalText))
        statusView.text = "Purana final jawab copy ho gaya."
    }

    private fun shareTaskFinal() {
        val task = openTask() ?: return
        if (task.finalText.isBlank()) {
            statusView.text = "Share karne ke liye final jawab nahi hai."
            return
        }
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Muse4AI Mobile final jawab")
                putExtra(Intent.EXTRA_TEXT, task.finalText)
            }
            startActivity(Intent.createChooser(intent, "Final jawab share karo"))
        } catch (e: Exception) {
            statusView.text = "Share wala page nahi khula: " +
                (e.message ?: "wajah nahi mili")
        }
    }

    // Wahi order dobara chalao, usi tareeke se jis se pehle gaya tha.
    private fun runTaskAgain() {
        val task = openTask() ?: return
        if (busy || updateDownloading) {
            statusView.text = "Kaam chal raha hai, pehle woh pura hone do."
            return
        }
        closeTaskPage()
        showTab("kaam")
        orderInput.setText(task.order)
        when (task.kind) {
            "Master order" -> startMasterOrder()
            "Sabko order" -> sendToAll()
            else -> {
                val emp = employeeById(task.empId)
                if (emp != null) {
                    selectedId = emp.id
                    saveEmployees()
                    refreshList()
                }
                sendToSelected()
            }
        }
    }

    private fun sendTaskFollowUp() {
        val task = openTask() ?: return
        val text = taskFollowInput.text.toString().trim()
        if (text.isEmpty()) {
            statusView.text = "Pehle follow-up likho."
            return
        }
        val emp = employeeById(task.empId) ?: selected()
        if (emp == null) {
            statusView.text = "Employee nahi mila. Team tab se employee chuno, " +
                "phir Kaam tab se naya order bhejo."
            return
        }
        if (emp.sessionId.isNullOrEmpty()) {
            statusView.text = emp.name + " ki koi purani chat nahi hai, isliye " +
                "follow-up nahi jayega. Kaam tab se naya order bhejo."
            return
        }
        closeTaskPage()
        showTab("kaam")
        addTask("Follow-up", emp.name, text, emp.id)
        if (!enqueue(listOf(makeJob(emp, text, tag = "direct")))) {
            updateActiveTask("fail — shuru nahi hua", terminal = true)
        }
    }

    // Choice ke option button: tap karne par wohi jawab employee ko
    // usi chat me jata hai.
    private fun renderChoiceButtons(
        container: LinearLayout, empId: String, choices: List<String>
    ) {
        container.removeAllViews()
        if (choices.isEmpty()) return
        container.addView(label("Choice aaya hai — ek option dabao, " +
            "wohi jawab employee ko jayega:", 16f, colInk))
        for (choice in choices) {
            val b = button(choice, track = false) {
                val emp = employeeById(empId) ?: selected()
                if (emp == null) {
                    statusView.text = "Employee nahi mila. Team tab se chuno."
                    return@button
                }
                if (busy || updateDownloading) {
                    statusView.text = "Kaam chal raha hai, pehle woh pura hone do."
                    return@button
                }
                closeTaskPage()
                showTab("kaam")
                choiceContainer.removeAllViews()
                addTask("Follow-up", emp.name, choice, emp.id)
                if (!enqueue(listOf(makeJob(emp, choice, tag = "direct")))) {
                    updateActiveTask("fail — shuru nahi hua", terminal = true)
                }
            }
            val blp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            blp.topMargin = dp(8)
            container.addView(b, blp)
        }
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
            masterId = first.id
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
                    status = o.optString("status", STATUS_UNKNOWN),
                    role = o.optString("role", ""),
                    note = o.optString("note", "")
                ))
            }
        } catch (e: Exception) {
            employees.clear()
        }
        selectedId = prefs.getString(KEY_SELECTED, null)
        if (selected() == null) selectedId = employees.firstOrNull()?.id
        masterId = prefs.getString(KEY_MASTER, null)
        if (employeeById(masterId) == null) {
            masterId = (employees.firstOrNull { it.status == STATUS_LOGIN_HAI }
                ?: employees.firstOrNull())?.id
        }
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
                put("role", emp.role)
                put("note", emp.note)
            })
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_EMPLOYEES, arr.toString())
            .putString(KEY_SELECTED, selectedId)
            .putString(KEY_MASTER, masterId)
            .putBoolean(KEY_DEFAULT_USED, defaultProfileUsed)
            .apply()
    }

    private fun refreshList() {
        if (!::listContainer.isInitialized) return
        listContainer.removeAllViews()
        if (employees.isEmpty()) {
            listContainer.addView(label("Koi employee nahi hai. Neeche naam likh kar jodo."))
        }
        for (emp in employees) {
            val isMaster = emp.id == masterId
            val isSelected = emp.id == selectedId
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(16), dp(18), dp(16))
                background = cardBackground(
                    if (isSelected) colAccentSoft else colCard,
                    if (isMaster) colAccent else colBorder,
                    if (isMaster) 2 else 1)
                isClickable = true
                isFocusable = true
                setOnClickListener { openEmployeeDetail(emp) }
            }
            card.addView(label(
                emp.name +
                    (if (isMaster) "  ·  Master" else "") +
                    if (isSelected) "  (chuna hua)" else "",
                18f, colInk).apply {
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, 0, 0, dp(4))
                if (isMaster) {
                    setCompoundDrawables(icon(R.drawable.ic_star, colAccent, 18),
                        null, null, null)
                    compoundDrawablePadding = dp(8)
                }
            })
            card.addView(label(
                "Login: " + statusText(emp) +
                    "  •  Role: " + if (emp.role.isEmpty()) "koi nahi" else emp.role +
                    "  •  Note: " + if (emp.note.isEmpty()) "nahi hai" else "hai"
            ).apply { setPadding(0, 0, 0, 0) })
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(12)
            listContainer.addView(card, lp)
        }
        if (::masterLabel.isInitialized) {
            val master = employeeById(masterId)
            masterLabel.text = if (master == null) {
                "Master: koi nahi chuna. Team tab me card tap karke " +
                    "\"Master banao\" dabao."
            } else {
                "Master (boss): " + master.name +
                    (if (master.role.isNotEmpty()) " (" + master.role + ")" else "") +
                    " — baaki sab worker hain."
            }
            masterLabel.setCompoundDrawables(
                if (master == null) null else icon(R.drawable.ic_star, colAccent, 18),
                null, null, null)
            masterLabel.compoundDrawablePadding = dp(8)
        }
        refreshActionStates()
    }

    private fun setNoteSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pehle list se employee chuno."
            return
        }
        emp.note = detailNoteInput.text.toString().trim()
        saveEmployees()
        openEmployeeDetail(emp)
        statusView.text = if (emp.note.isEmpty()) emp.name + " ki note hat gayi."
            else emp.name + " ki note lag gayi. Har order ke saath khud judegi."
    }

    // Employee ki note order/subtask ke upar hidayat bankar judti hai.
    private fun withNote(emp: Employee, order: String): String =
        if (emp.note.isBlank()) order
        else "[Employee note/yaad — hamesha dhyaan rakho: " + emp.note + "]\n\n" + order

    private fun makeJob(emp: Employee, order: String, tag: String = "direct",
                        attachFile: Boolean = false): Job =
        Job(emp.id, withNote(emp, order), probeOnly = false, tag = tag,
            fileName = if (attachFile) pendingFileName else "",
            fileMime = if (attachFile) pendingFileMime else "",
            fileB64 = if (attachFile) pendingFileB64 else "")

    // ---------- Approval list ----------

    private fun refreshApprovalList() {
        if (!::approvalContainer.isInitialized) return
        approvalContainer.removeAllViews()
        if (employees.isEmpty()) {
            approvalContainer.addView(label("Koi employee nahi hai."))
            return
        }
        for (emp in employees) {
            val state = approvalStates[emp.id] ?: when (emp.status) {
                STATUS_LOGIN_NAHI -> "login nahi hai — page khol kar sign-in karo"
                STATUS_LOGIN_HAI -> "check nahi hua — \"Approval check karo\" dabao"
                else -> "login check nahi hua"
            }
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(14))
                background = cardBackground(colCard, colBorder)
            }
            rowView.addView(label(emp.name, 17f, colInk).apply {
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, 0, 0, dp(2))
            })
            rowView.addView(label(state))
            val openButton = button("Page kholo, Allow karo",
                track = false, primary = true) {
                openEmployeePage(emp, approvalMode = true)
            }
            openButton.isEnabled = !busy && !updateDownloading
            openButton.alpha = if (openButton.isEnabled) 1f else 0.45f
            val blp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            blp.topMargin = dp(8)
            rowView.addView(openButton, blp)
            val rlp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            rlp.topMargin = dp(12)
            approvalContainer.addView(rowView, rlp)
        }
        refreshTabBadges()
    }

    private fun queueApprovalCheck() {
        if (busy || updateDownloading) {
            statusView.text = "Kaam chal raha hai, pehle woh pura hone do."
            return
        }
        val targets = employees.filter { it.status != STATUS_LOGIN_NAHI }
        if (targets.isEmpty()) {
            statusView.text = "Koi login wala employee nahi hai. Pehle sign-in karo."
            refreshApprovalList()
            return
        }
        for (emp in targets) approvalStates[emp.id] = "check ho raha hai..."
        refreshApprovalList()
        statusView.text = "Sab employee ka approval check ho raha hai..."
        enqueue(targets.map { Job(it.id, "", probeOnly = true, tag = "approval_check") })
    }

    // ---------- Task history ----------

    private fun loadTasks() {
        val raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_TASKS, null) ?: return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                tasks.add(TaskRecord(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    timeMs = o.optLong("time", 0L),
                    kind = o.optString("kind", ""),
                    target = o.optString("target", ""),
                    order = o.optString("order", ""),
                    status = o.optString("status", ""),
                    finalText = o.optString("final", ""),
                    empId = o.optString("empId", ""),
                    choices = run {
                        val ca = o.optJSONArray("choices")
                        val list = mutableListOf<String>()
                        if (ca != null) {
                            for (j in 0 until ca.length()) {
                                val v = ca.optString(j)
                                if (v.isNotEmpty()) list.add(v)
                            }
                        }
                        list
                    },
                    code = o.optString("code", "")
                ))
            }
        } catch (e: Exception) {
            tasks.clear()
        }
        // App band hote time chal raha kaam ab pura nahi mana jayega.
        var changed = false
        for (task in tasks) {
            if (task.status == "chal raha hai") {
                task.status = "ruka (app band ho gaya tha)"
                changed = true
            }
        }
        if (changed) saveTasks()
    }

    private fun saveTasks() {
        val arr = JSONArray()
        for (task in tasks.take(50)) {
            arr.put(JSONObject().apply {
                put("id", task.id)
                put("time", task.timeMs)
                put("kind", task.kind)
                put("target", task.target)
                put("order", task.order)
                put("status", task.status)
                put("final", task.finalText)
                put("empId", task.empId)
                put("choices", JSONArray(task.choices))
                put("code", task.code)
            })
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_TASKS, arr.toString()).apply()
    }

    private fun addTask(kind: String, target: String, order: String,
                        empId: String = "") {
        val now = System.currentTimeMillis()
        val task = TaskRecord(UUID.randomUUID().toString(),
            now, kind, target, order, "chal raha hai",
            empId = empId,
            code = "K-" + String.format(Locale.US, "%04d", (now / 1000) % 10000))
        tasks.add(0, task)
        while (tasks.size > 50) tasks.removeAt(tasks.size - 1)
        activeTaskId = task.id
        activeTaskOpen = true
        taskOkCount = 0
        taskFailCount = 0
        saveTasks()
        refreshHistory()
    }

    private fun updateActiveTask(status: String, finalText: String? = null,
                                 terminal: Boolean = false) {
        val task = tasks.firstOrNull { it.id == activeTaskId } ?: return
        task.status = status
        if (finalText != null) task.finalText = finalText
        if (terminal) activeTaskOpen = false
        saveTasks()
        refreshHistory()
    }

    private fun refreshHistory() {
        if (!::historyContainer.isInitialized) return
        historyContainer.removeAllViews()
        if (tasks.isEmpty()) {
            historyContainer.addView(label("Abhi koi purana kaam nahi hai."))
            return
        }
        val fmt = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
        for (task in tasks) {
            val shortOrder = task.order.replace("\n", " ").take(60)
            val title = (if (task.code.isNotEmpty()) task.code + " • " else "") +
                fmt.format(Date(task.timeMs)) + " • " + task.kind +
                " • " + task.target + " • " + task.status + "\n" + shortOrder
            val b = button(title, track = false) { openTaskPage(task) }
            b.maxLines = 3
            b.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            b.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            b.setLineSpacing(0f, 1.3f)
            val hlp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            hlp.topMargin = dp(10)
            historyContainer.addView(b, hlp)
        }
    }

    private fun confirmClearHistory() {
        if (tasks.isEmpty()) {
            statusView.text = "History pehle se khali hai."
            return
        }
        AlertDialog.Builder(this)
            .setTitle("History saaf kar dein?")
            .setMessage("Sab purane kaam aur unke final jawab phone se hat jayenge.")
            .setPositiveButton("Haan, saaf karo") { _, _ ->
                tasks.clear()
                activeTaskId = null
                activeTaskOpen = false
                saveTasks()
                refreshHistory()
                statusView.text = "History saaf ho gayi."
            }
            .setNegativeButton("Nahi", null)
            .show()
    }

    private fun makeSelectedMaster() {
        val emp = selected() ?: run {
            statusView.text = "Pehle list se employee chuno."
            return
        }
        masterId = emp.id
        saveEmployees()
        refreshList()
        if (::detailContainer.isInitialized &&
            detailContainer.visibility == View.VISIBLE) openEmployeeDetail(emp)
        statusView.text = emp.name + " ab Master (boss) hai. " +
            if (emp.status == STATUS_LOGIN_HAI) "Order likh kar \"Master ko order do\" dabao."
            else "Pehle uska sign-in pura karo, phir Kaam tab se master ko order do."
    }

    private fun setRoleSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pehle list se employee chuno."
            return
        }
        emp.role = detailRoleInput.text.toString().trim()
        saveEmployees()
        refreshList()
        openEmployeeDetail(emp)
        statusView.text = if (emp.role.isEmpty()) emp.name + " ka role hat gaya."
            else emp.name + " ka role lag gaya: " + emp.role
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
        refreshApprovalList()
        openEmployeeDetail(emp)
        statusView.text = emp.name + " jud gaya. Ab \"Sign-in karo\" dabao aur " +
            "uske apne Muse account se login karo."
    }

    private fun renameSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pehle list se employee chuno."
            return
        }
        val name = detailNameInput.text.toString().trim()
        if (name.isEmpty()) {
            statusView.text = "Naya naam dabbe me likho, phir \"Naam badlo\" dabao."
            return
        }
        if (employees.any { it.id != emp.id && it.name.equals(name, ignoreCase = true) }) {
            statusView.text = "Is naam ka employee pehle se hai. Dusra naam do."
            return
        }
        emp.name = name
        saveEmployees()
        refreshList()
        openEmployeeDetail(emp)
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
        closeEmployeeDetail()
        resultBlocks.remove(emp.id)
        renderResults()
        if (selectedId == emp.id) selectedId = employees.firstOrNull()?.id
        if (masterId == emp.id) {
            masterId = (employees.firstOrNull { it.status == STATUS_LOGIN_HAI }
                ?: employees.firstOrNull())?.id
        }
        saveEmployees()
        refreshList()
        refreshApprovalList()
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
        openEmployeePage(emp, approvalMode = false)
    }

    private fun openEmployeePage(emp: Employee, approvalMode: Boolean) {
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
        signInApprovalMode = approvalMode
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
        signInTitle.text = emp.name + if (approvalMode) " ka Muse page" else " ka sign-in"
        signInStatus.text = if (approvalMode) {
            "Approval card dikhe to yahi Allow karo. Ho jaye to " +
                "\"Wapas jao\" dabao — approval list dobara check hogi."
        } else {
            "Uske apne Muse account se login karo. " +
                "Chat wala page aane par \"Sign-in ho gaya, wapas jao\" dabao."
        }
        signInBackButton.text = if (approvalMode) "Wapas jao"
            else "Sign-in ho gaya, wapas jao"
        closeEmployeeDetail()
        closeTaskPage()
        employeeContainer.visibility = View.GONE
        signInContainer.visibility = View.VISIBLE
        webView.loadUrl(MUSE_HOME)
    }

    private fun closeSignIn(destroyOnly: Boolean = false) {
        val emp = employeeById(signInEmployeeId)
        val wasApproval = signInApprovalMode
        signInApprovalMode = false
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
            if (wasApproval) {
                statusView.text = emp.name + " ke page se wapas aa gaye. " +
                    "Approval list dobara check ho rahi hai..."
                queueApprovalCheck()
            } else {
                statusView.text = emp.name + " ka sign-in band. Team tab me card tap karke \"Login check\" dabakar " +
                    "pakka kar lo, phir order bhejo."
            }
        }
    }

    // ---------- Order bhejna (chhupa hua gateway WebView) ----------

    private fun queueProbe() {
        val emp = selected() ?: run {
            statusView.text = "Pehle list se employee chuno."
            return
        }
        closeEmployeeDetail()
        showTab("kaam")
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
        addTask("Direct order", emp.name, order, emp.id)
        if (enqueue(listOf(makeJob(emp, order, attachFile = true)))) {
            clearPendingFile()
        } else {
            updateActiveTask("fail — shuru nahi hua", terminal = true)
        }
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
        addTask("Sabko order", targets.joinToString(", ") { it.name }, order)
        if (enqueue(targets.map { makeJob(it, order, attachFile = true) })) {
            clearPendingFile()
        } else {
            updateActiveTask("fail — shuru nahi hua", terminal = true)
        }
    }

    private fun enqueue(jobs: List<Job>): Boolean {
        if (busy || updateDownloading) {
            statusView.text = "Kaam chal raha hai, pehle woh pura hone do."
            return false
        }
        if (signInWebView != null) closeSignIn()
        stopRequested = false
        for (job in jobs) {
            val emp = employeeById(job.employeeId) ?: continue
            queue.add(job)
            if (job.tag != "master_plan" && job.tag != "master_final" &&
                job.tag != "approval_check") {
                setBlock(emp.id, emp.name + " — line me hai...")
            }
        }
        if (queue.isEmpty()) return false
        refreshActionStates()
        processNext()
        return true
    }

    // "Roko": line me khade kaam ruk jayenge. Jo order bhej diya gaya
    // hai woh wapas nahi hoga — uska jawab aakar hi flow rukega.
    private fun stopFlow() {
        if (!busy) {
            statusView.text = "Abhi kuch chal nahi raha hai."
            return
        }
        stopRequested = true
        queue.clear()
        statusView.text = "Rok diya. Jo order bhej diya gaya tha woh wapas " +
            "nahi hoga; uska jawab aate hi sab ruk jayega."
    }

    private fun processNext() {
        val job = queue.poll()
        if (job == null) {
            busy = false
            currentJob = null
            refreshActionStates()
            onQueueDrained()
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
        currentJobCounted = false
        currentToken++
        val token = currentToken
        statusView.text = emp.name + ": shuru ho raha hai..."
        if (job.tag != "approval_check") {
            setBlock(emp.id, emp.name + " — shuru ho raha hai...")
        }

        val webView = createWebView(emp, hiddenHolder)
        if (webView == null) {
            emp.status = STATUS_UNKNOWN
            saveEmployees()
            refreshList()
            if (job.tag == "approval_check") {
                approvalStates[emp.id] = "check fail — alag profile nahi ban raha"
                refreshApprovalList()
            } else {
                setBlock(emp.id, emp.name + " — FAIL\nIs phone par alag profile " +
                    "nahi ban raha. WebView update karke dekho.")
            }
            if (activeTaskOpen && job.tag != "approval_check" && !job.probeOnly) {
                taskFailCount++
            }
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
        val mode = when {
            job.tag == "approval_check" -> "approval"
            job.probeOnly -> "probe"
            else -> "send"
        }
        val script = ORDER_SCRIPT
            .replace("%ORDER%", JSONObject.quote(job.order))
            .replace("%SESSION%", JSONObject.quote(emp.sessionId ?: ""))
            .replace("%MODE%", JSONObject.quote(mode))
            .replace("%FILE_NAME%", JSONObject.quote(job.fileName))
            .replace("%FILE_MIME%", JSONObject.quote(job.fileMime))
            .replace("%FILE_B64%", JSONObject.quote(job.fileB64))
        webView.evaluateJavascript(bundle) {
            if (token == currentToken) webView.evaluateJavascript(script, null)
        }
    }

    private fun handleResult(employeeId: String, json: String) {
        val emp = employeeById(employeeId) ?: return
        val job = currentJob
        lastOutcomeOk = false
        lastOutcomeReply = ""
        try {
            val obj = JSONObject(json)
            if (obj.optBoolean("ok")) {
                emp.status = STATUS_LOGIN_HAI
                if (obj.optBoolean("approvalCheck")) {
                    approvalStates[emp.id] = approvalStateText(obj)
                    refreshApprovalList()
                    finishCurrent(emp, "")
                } else if (obj.optBoolean("probeOnly")) {
                    finishCurrent(emp, emp.name + " — login hai ✓\n" +
                        "Ab order bhej sakte ho.")
                } else {
                    val sid = obj.optString("sessionId")
                    if (sid.isNotEmpty()) emp.sessionId = sid
                    var note = obj.optString("note")
                    val choicesArr = obj.optJSONArray("choices")
                    if (choicesArr != null && choicesArr.length() > 0) {
                        val opts = mutableListOf<String>()
                        for (i in 0 until choicesArr.length()) {
                            val v = choicesArr.optString(i)
                            if (v.isNotEmpty()) opts.add(v)
                        }
                        if (opts.isNotEmpty()) {
                            note = (if (note.isNotEmpty()) note + "\n" else "") +
                                "Choice/approval ruka lagta hai: " +
                                opts.joinToString(" / ") +
                                " — Approval list se page khol kar dekho."
                            approvalStates[emp.id] =
                                "choice/approval ruka lagta hai: " +
                                opts.joinToString(" / ")
                            refreshApprovalList()
                            if (::choiceContainer.isInitialized) {
                                renderChoiceButtons(choiceContainer, emp.id, opts)
                            }
                            tasks.firstOrNull { it.id == activeTaskId }?.let { t ->
                                t.choices = opts
                                if (t.empId.isEmpty()) t.empId = emp.id
                                saveTasks()
                            }
                        }
                    }
                    lastOutcomeOk = true
                    if (activeTaskOpen && job?.tag != "approval_check") {
                        taskOkCount++
                        currentJobCounted = true
                    }
                    lastOutcomeReply = obj.optString("reply")
                    if (job?.tag == "worker") workerReplies[emp.id] = lastOutcomeReply
                    val block = when (job?.tag) {
                        "master_plan" -> emp.name + " (Master)" +
                            " (Master) plan bana raha tha — plan neeche preview me hai."
                        "master_final" -> emp.name + " (Master)" +
                            " (Master) final jawab jod raha tha — final jawab sabse upar hai."
                        else -> emp.name + " ka jawab:\n\n" + lastOutcomeReply +
                            if (note.isNotEmpty()) "\n\nNote: " + note else ""
                    }
                    finishCurrent(emp, block)
                }
            } else {
                val step = obj.optString("step")
                if (step == "probe") emp.status = STATUS_LOGIN_NAHI
                if (job?.tag == "approval_check") {
                    approvalStates[emp.id] = if (step == "probe") {
                        "login nahi hai — page khol kar sign-in karo"
                    } else {
                        "check fail (step: " + step + ") — page khol kar dekho"
                    }
                    refreshApprovalList()
                    finishCurrent(emp, "")
                    return
                }
                if (activeTaskOpen && job != null && !job.probeOnly) {
                    taskFailCount++
                    currentJobCounted = true
                }
                if (job?.tag == "worker") {
                    workerReplies[emp.id] = "FAIL (step: " + step + ") — " +
                        obj.optString("message")
                }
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
            if (job?.tag == "approval_check") {
                approvalStates[emp.id] = "check fail — result samajh nahi aaya"
                refreshApprovalList()
                finishCurrent(emp, "")
                return
            }
            if (activeTaskOpen && job != null && !job.probeOnly) {
                taskFailCount++
                currentJobCounted = true
            }
            if (job?.tag == "worker") workerReplies[emp.id] = "FAIL — result samajh nahi aaya"
            finishCurrent(emp, emp.name + " — result samajh nahi aaya:\n" + json)
        }
    }


    // Gateway ke sachhe signal se haalat: choice widget, session/turn
    // status, final jawab. Pakka approval card ka signal gateway me
    // nahi hai, isliye text me saaf likha hai ki page par dikhega.
    private fun approvalStateText(obj: JSONObject): String {
        val choicesArr = obj.optJSONArray("choices")
        if (choicesArr != null && choicesArr.length() > 0) {
            val opts = mutableListOf<String>()
            for (i in 0 until choicesArr.length()) {
                val v = choicesArr.optString(i)
                if (v.isNotEmpty()) opts.add(v)
            }
            if (opts.isNotEmpty()) {
                return "choice/approval ruka lagta hai: " + opts.joinToString(" / ") +
                    " — page khol kar Allow/jawab do"
            }
        }
        val sessionStatus = obj.optString("sessionStatus")
        val turnStatus = obj.optString("turnStatus")
        val running = setOf("running", "in_progress", "queued", "pending",
            "started", "working")
        if (sessionStatus in running || turnStatus in running) {
            return "kaam chal raha hai ya approval par ruka ho sakta hai — " +
                "pakka page kholne par dikhega"
        }
        if (!obj.optBoolean("hasSession")) {
            return "abhi koi chat nahi hai — ruka hua kuch nahi dikha"
        }
        if (obj.optBoolean("assistantFinal") || turnStatus == "completed" ||
            sessionStatus == "completed") {
            return "ruka hua kuch nahi dikha — aakhri jawab pura hai"
        }
        return "haalat pakki nahi — page khol kar dekho"
    }

    private fun finishCurrent(emp: Employee, blockText: String) {
        val finishedJob = currentJob
        if (activeTaskOpen && finishedJob != null && !finishedJob.probeOnly &&
            finishedJob.tag != "approval_check" && !currentJobCounted &&
            blockText.contains("FAIL")) {
            taskFailCount++
            currentJobCounted = true
        }
        watchdog?.let { handler.removeCallbacks(it) }
        watchdog = null
        currentToken++ // purane callbacks ab ignore honge
        gatewayWebView?.let {
            hiddenHolder.removeView(it)
            it.destroy()
        }
        gatewayWebView = null
        currentJob = null
        if (finishedJob?.tag != "approval_check") setBlock(emp.id, blockText)
        saveEmployees()
        refreshList()
        processNext()
    }

    private fun setBlock(employeeId: String, text: String) {
        resultBlocks[employeeId] = text
        renderResults()
    }

    private fun renderResults() {
        val parts = mutableListOf<String>()
        if (finalBlock.isNotEmpty()) parts.add(finalBlock)
        parts.addAll(resultBlocks.values)
        resultView.text = if (parts.isEmpty()) {
            "Jawab yaha aayega."
        } else {
            parts.joinToString("\n\n———\n\n")
        }
        resultScroll.post { resultScroll.fullScroll(View.FOCUS_DOWN) }
    }


    // ---------- Master flow ----------

    private fun workersOf(master: Employee): List<Employee> =
        employees.filter { it.id != master.id && it.status != STATUS_LOGIN_NAHI }

    private fun startMasterOrder() {
        val order = orderInput.text.toString().trim()
        if (order.isEmpty()) {
            statusView.text = "Pehle bada order likho, phir \"Master ko order do\" dabao."
            return
        }
        val master = employeeById(masterId) ?: run {
            statusView.text = "Pehle kisi employee ko Master banao."
            return
        }
        if (master.status == STATUS_LOGIN_NAHI) {
            statusView.text = "Master " + master.name + " ka login nahi hai. " +
                "Use chun kar sign-in pura karo, phir order do."
            return
        }
        val workers = workersOf(master)
        if (workers.isEmpty()) {
            statusView.text = "Master ke alawa koi login wala worker nahi hai. " +
                "Dusra employee jod kar uska sign-in karo, tab master kaam baantega."
            return
        }
        masterOrder = order
        pendingPlan = null
        planContainer.visibility = View.GONE
        finalBlock = ""
        finalReplyText = ""
        workerReplies.clear()
        resultBlocks.clear()
        renderResults()
        val workerList = workers.joinToString("\n") {
            "- " + it.name + if (it.role.isNotEmpty()) " (" + it.role + ")" else ""
        }
        val prompt = "Tum master (boss) ho. Neeche user ka bada order hai aur " +
            "tumhare workers ki list hai. Kaam ko workers me baanto.\n\n" +
            "USER KA ORDER:\n" + order + "\n\nWORKERS:\n" + workerList + "\n\n" +
            "Sirf JSON do, uske alawa koi text, koi samjhaya hua hissa nahi. " +
            "Format bilkul ye ho:\n" +
            "{\"tasks\":[{\"employee\":\"WorkerKaNaam\",\"task\":\"usko diya gaya chhota saaf kaam\"}]}\n" +
            "Niyam: employee ka naam upar wali list se bilkul waisa hi likho; " +
            "har worker ko zyada se zyada ek task do; jisko kaam na mile use " +
            "list me mat dalo; task chhota, saaf aur apne aap me pura ho; " +
            "task usi bhasha me likho jis me order hai."
        flowStage = "planning"
        statusView.text = "Master " + master.name + " plan bana raha hai..."
        addTask("Master order", master.name + " (Master)", order, master.id)
        if (enqueue(listOf(makeJob(master, prompt, tag = "master_plan",
                attachFile = true)))) {
            clearPendingFile()
        } else {
            flowStage = "none"
            updateActiveTask("fail — shuru nahi hua", terminal = true)
        }
    }

    // Master ke jawab se plan nikalo: JSON code block ho ya raw, dono chalega.
    private fun parsePlan(reply: String, master: Employee): List<Pair<String, String>>? {
        val workers = workersOf(master)
        val candidates = mutableListOf<String>()
        val objStart = reply.indexOf('{')
        val objEnd = reply.lastIndexOf('}')
        if (objStart >= 0 && objEnd > objStart) candidates.add(reply.substring(objStart, objEnd + 1))
        val arrStart = reply.indexOf('[')
        val arrEnd = reply.lastIndexOf(']')
        if (arrStart >= 0 && arrEnd > arrStart) candidates.add(reply.substring(arrStart, arrEnd + 1))
        for (candidate in candidates) {
            try {
                val arr: JSONArray = if (candidate.trimStart().startsWith("[")) {
                    JSONArray(candidate)
                } else {
                    JSONObject(candidate).optJSONArray("tasks") ?: continue
                }
                val plan = mutableListOf<Pair<String, String>>()
                val used = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("employee").trim()
                    val task = o.optString("task").trim()
                    if (name.isEmpty() || task.isEmpty()) continue
                    val worker = workers.firstOrNull {
                        it.name.equals(name, ignoreCase = true)
                    } ?: continue
                    if (!used.add(worker.id)) continue
                    plan.add(worker.id to task)
                }
                if (plan.isNotEmpty()) return plan
            } catch (e: Exception) {
                // Agla candidate try karo.
            }
        }
        return null
    }

    private fun showPlanPreview(plan: List<Pair<String, String>>) {
        pendingPlan = plan
        val sb = StringBuilder("Master ka plan — kis ko kya kaam milega:\n")
        for ((empId, task) in plan) {
            val emp = employeeById(empId) ?: continue
            sb.append("\n• ").append(emp.name)
            if (emp.role.isNotEmpty()) sb.append(" (").append(emp.role).append(")")
            sb.append(":\n").append(task).append("\n")
        }
        sb.append("\nPlan sahi lage to \"Plan pakka, kaam baanto\" dabao. " +
            "Bina pakka kiye koi kaam nahi jayega.")
        planView.text = sb.toString()
        fallbackButton.visibility = View.GONE
        planContainer.visibility = View.VISIBLE
        statusView.text = "Plan taiyaar hai. Dekh kar pakka karo ya radd karo."
    }

    private fun showPlanFailed(master: Employee, rawReply: String) {
        pendingPlan = null
        planView.text = "Master " + master.name + " ka plan samajh nahi aaya " +
            "(sahi JSON nahi mila), isliye koi kaam nahi baanta gaya.\n\n" +
            "Master ne ye bheja tha:\n\n" + rawReply +
            "\n\nChaho to \"Sabko wahi order bhejo\" dabao — wahi bada order " +
            "sab workers ko jayega aur final jawab master jodega. Ya order " +
            "badal kar dobara \"Master ko order do\" dabao."
        fallbackButton.visibility = View.VISIBLE
        planContainer.visibility = View.VISIBLE
        updateActiveTask("plan samajh nahi aaya — fallback ka intezaar", rawReply)
        statusView.text = "Plan samajh nahi aaya. Neeche wala fallback use karo ya dobara try karo."
    }

    private fun confirmPlan() {
        val plan = pendingPlan ?: run {
            statusView.text = "Pakka karne ke liye koi plan nahi hai."
            return
        }
        pendingPlan = null
        planContainer.visibility = View.GONE
        workerReplies.clear()
        flowStage = "working"
        statusView.text = "Plan pakka. Kaam baanta ja raha hai..."
        val jobs = plan.mapNotNull { (empId, task) ->
            employeeById(empId)?.let { makeJob(it, task, tag = "worker") }
        }
        updateActiveTask("chal raha hai — kaam baanta gaya")
        if (!enqueue(jobs)) {
            flowStage = "none"
            updateActiveTask("fail — kaam nahi gaya", terminal = true)
        }
    }

    private fun cancelPlan() {
        pendingPlan = null
        planContainer.visibility = View.GONE
        flowStage = "none"
        updateActiveTask("ruka — plan radd kiya", "Plan radd ho gaya. Koi kaam nahi bheja gaya.",
            terminal = true)
        statusView.text = "Plan radd ho gaya. Koi kaam nahi bheja gaya."
    }

    private fun fallbackSendAll() {
        val master = employeeById(masterId) ?: return
        val workers = workersOf(master)
        if (workers.isEmpty() || masterOrder.isEmpty()) {
            statusView.text = "Worker ya order nahi mila. Dobara \"Master ko order do\" dabao."
            return
        }
        planContainer.visibility = View.GONE
        workerReplies.clear()
        flowStage = "working"
        statusView.text = "Wahi order sab workers ko bheja ja raha hai..."
        val jobs = workers.map { makeJob(it, masterOrder, tag = "worker",
            attachFile = true) }
        updateActiveTask("chal raha hai — wahi order sab workers ko gaya")
        if (enqueue(jobs)) {
            clearPendingFile()
        } else {
            flowStage = "none"
            updateActiveTask("fail — kaam nahi gaya", terminal = true)
        }
    }

    private fun sendFinalToMaster() {
        val master = employeeById(masterId) ?: run {
            flowStage = "none"
            statusView.text = "Master nahi mila, final jawab nahi juda. Worker jawab neeche hai."
            return
        }
        val sb = StringBuilder()
        sb.append("Tum master (boss) ho. User ka asal order ye tha:\n\n")
        sb.append(masterOrder).append("\n\nWorkers ke jawab:\n")
        for ((empId, reply) in workerReplies) {
            val emp = employeeById(empId)
            sb.append("\n--- ").append(emp?.name ?: "Worker")
            if (emp != null && emp.role.isNotEmpty()) {
                sb.append(" (").append(emp.role).append(")")
            }
            sb.append(" ---\n").append(reply).append("\n")
        }
        sb.append("\nAb final jawab ek saath saaf jod kar do, usi bhasha me " +
            "jis me order tha. Jo worker fail hua ho uska kaam khud pura " +
            "karne ki koshish karo ya saaf batao ki woh hissa nahi hua. " +
            "Aakhir me chhota sa hisaab bhi do: kisne kya kiya.")
        flowStage = "finalizing"
        statusView.text = "Sab jawab aa gaye. Master " + master.name +
            " final jawab jod raha hai..."
        if (!enqueue(listOf(makeJob(master, sb.toString(), tag = "master_final")))) {
            flowStage = "none"
            updateActiveTask("fail — final jawab nahi juda",
                workerReplies.values.joinToString("\n\n"), terminal = true)
        }
    }

    // Queue khali hone par master flow ka agla kadam.
    private fun onQueueDrained() {
        when (flowStage) {
            "planning" -> {
                flowStage = "none"
                val master = employeeById(masterId)
                if (stopRequested) {
                    updateActiveTask("ruka — tumne roka", terminal = true)
                    statusView.text = "Rok diya gaya. Plan aage nahi badhega."
                    return
                }
                if (master == null) {
                    updateActiveTask("fail — master nahi mila", terminal = true)
                    statusView.text = "Master nahi mila. Dobara try karo."
                    return
                }
                if (!lastOutcomeOk) {
                    updateActiveTask("fail — master se plan nahi aaya", terminal = true)
                    statusView.text = "Master se plan nahi aaya. Upar wala error " +
                        "dekho, sign-in/internet theek karke dobara \"Master ko order do\" dabao."
                    return
                }
                val plan = parsePlan(lastOutcomeReply, master)
                if (plan == null) showPlanFailed(master, lastOutcomeReply)
                else {
                    updateActiveTask("plan taiyaar — pakka karne ka intezaar")
                    showPlanPreview(plan)
                }
            }
            "working" -> {
                if (stopRequested) {
                    flowStage = "none"
                    updateActiveTask("ruka — tumne roka",
                        workerReplies.entries.joinToString("\n\n") { (id, reply) ->
                            (employeeById(id)?.name ?: "Worker") + " ka jawab:\n" + reply
                        }, terminal = true)
                    statusView.text = "Rok diya gaya. Jo jawab aa chuke hain woh " +
                        "neeche hain; final jawab nahi joda gaya."
                    return
                }
                if (workerReplies.isEmpty()) {
                    flowStage = "none"
                    updateActiveTask("fail — koi worker jawab nahi aaya", terminal = true)
                    statusView.text = "Koi worker jawab nahi aaya. Dobara try karo."
                    return
                }
                sendFinalToMaster()
            }
            "finalizing" -> {
                flowStage = "none"
                if (stopRequested) {
                    updateActiveTask("ruka — tumne roka",
                        workerReplies.values.joinToString("\n\n"), terminal = true)
                    statusView.text = "Rok diya gaya. Worker jawab neeche hain."
                    return
                }
                if (lastOutcomeOk) {
                    finalReplyText = lastOutcomeReply
                    updateActiveTask(
                        if (taskFailCount > 0) "pura — kuch hissa fail hua" else "pura",
                        lastOutcomeReply, terminal = true)
                    finalBlock = "MASTER KA FINAL JAWAB:\n\n" + lastOutcomeReply
                    renderResults()
                    statusView.text = "Ho gaya! Final jawab sabse upar hai, " +
                        "neeche har worker ka jawab naam ke saath hai."
                } else {
                    finalBlock = "MASTER KA FINAL JAWAB nahi juda (master se " +
                        "jawab nahi aaya). Neeche har worker ka jawab hai — " +
                        "\"Jawab copy karo\" se sab copy kar lo."
                    renderResults()
                    updateActiveTask("fail — final jawab nahi juda",
                        workerReplies.entries.joinToString("\n\n") { (id, reply) ->
                            (employeeById(id)?.name ?: "Worker") + " ka jawab:\n" + reply
                        }, terminal = true)
                    statusView.text = "Final jawab nahi juda, par worker jawab neeche hai."
                }
            }
            else -> {
                val activeKind = tasks.firstOrNull { it.id == activeTaskId }?.kind
                if (activeTaskOpen && (activeKind == "Direct order" ||
                        activeKind == "Sabko order")) {
                    val finalText = resultBlocks.values.joinToString("\n\n———\n\n")
                    when {
                        stopRequested -> updateActiveTask("ruka — tumne roka",
                            finalText, terminal = true)
                        taskOkCount > 0 && taskFailCount > 0 ->
                            updateActiveTask("pura — kuch hissa fail hua",
                                finalText, terminal = true)
                        taskOkCount > 0 -> updateActiveTask("pura", finalText,
                            terminal = true)
                        else -> updateActiveTask("fail", finalText, terminal = true)
                    }
                }
                statusView.text = if (stopRequested) {
                    "Rok diya gaya. Jo jawab aa chuka hai woh neeche hai."
                } else {
                    "Sab ho gaya. Jawab neeche hai."
                }
            }
        }
    }

    private fun copyFinal() {
        if (finalReplyText.isBlank()) {
            statusView.text = "Final jawab abhi nahi aaya. Pehle master ko order do."
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Master ka final jawab", finalReplyText))
        statusView.text = "Final jawab copy ho gaya. Jaha chaho paste kar do."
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


    // ---------- File jodna / final share-save ----------

    private fun pickFile() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                    "text/*", "application/json", "application/pdf",
                    "image/png", "image/jpeg", "image/webp", "image/gif"))
            }
            startActivityForResult(intent, REQ_PICK_FILE)
        } catch (e: Exception) {
            statusView.text = "File chunne wala page nahi khula: " +
                (e.message ?: "wajah nahi mili")
        }
    }

    private fun clearPendingFile(manual: Boolean = false) {
        pendingFileName = ""
        pendingFileMime = ""
        pendingFileB64 = ""
        if (::fileLabel.isInitialized) {
            fileLabel.text = "File: koi file nahi judi hai."
        }
        if (manual) statusView.text = "Judi hui file hat gayi."
    }

    private fun finalTextForExport(): String {
        if (finalReplyText.isNotBlank()) return finalReplyText
        val text = resultView.text.toString()
        return if (text.isBlank() || text == "Jawab yaha aayega.") "" else text
    }

    private fun shareFinal() {
        val text = finalTextForExport()
        if (text.isBlank()) {
            statusView.text = "Share karne ke liye pehle jawab aane do."
            return
        }
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Muse4AI Mobile final jawab")
                putExtra(Intent.EXTRA_TEXT, text)
            }
            startActivity(Intent.createChooser(intent, "Final jawab share karo"))
        } catch (e: Exception) {
            statusView.text = "Share wala page nahi khula: " +
                (e.message ?: "wajah nahi mili")
        }
    }

    private fun saveFinalTxt() {
        val text = finalTextForExport()
        if (text.isBlank()) {
            statusView.text = "Save karne ke liye pehle jawab aane do."
            return
        }
        pendingSaveText = text
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/plain"
                putExtra(Intent.EXTRA_TITLE, "muse4ai-final-jawab.txt")
            }
            startActivityForResult(intent, REQ_SAVE_TXT)
        } catch (e: Exception) {
            statusView.text = "Save wala page nahi khula: " +
                (e.message ?: "wajah nahi mili")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQ_PICK_FILE -> readPickedFile(uri)
            REQ_SAVE_TXT -> {
                try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(pendingSaveText.toByteArray(Charsets.UTF_8))
                    } ?: throw Exception("file nahi khuli")
                    statusView.text = "Final jawab .txt file me save ho gaya."
                } catch (e: Exception) {
                    statusView.text = "File save nahi hui: " +
                        (e.message ?: "wajah nahi mili")
                }
            }
        }
    }

    private fun readPickedFile(uri: Uri) {
        try {
            var name = "file"
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = cursor.getString(idx) ?: name
                }
            }
            var mime = contentResolver.getType(uri) ?: ""
            if (mime.isEmpty()) {
                mime = when (name.substringAfterLast('.', "").lowercase()) {
                    "txt" -> "text/plain"
                    "md" -> "text/markdown"
                    "csv" -> "text/csv"
                    "json" -> "application/json"
                    "pdf" -> "application/pdf"
                    "png" -> "image/png"
                    "jpg", "jpeg" -> "image/jpeg"
                    "webp" -> "image/webp"
                    "gif" -> "image/gif"
                    else -> ""
                }
            }
            val supported = mime.startsWith("text/") ||
                mime == "application/json" || mime == "application/pdf" ||
                mime in setOf("image/png", "image/jpeg", "image/webp", "image/gif")
            if (!supported) {
                statusView.text = "Ye file type nahi chalega (" +
                    (if (mime.isEmpty()) "type pata nahi" else mime) +
                    "). .txt, .md, .csv, .json, .pdf ya image chuno."
                return
            }
            val bytes = contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(MAX_FILE_BYTES + 1)
                var total = 0
                while (total < buffer.size) {
                    val read = input.read(buffer, total, buffer.size - total)
                    if (read < 0) break
                    total += read
                }
                buffer.copyOf(total)
            } ?: throw Exception("file nahi khuli")
            if (bytes.size > MAX_FILE_BYTES) {
                statusView.text = "File bahut badi hai. 1 MB se chhoti file chuno."
                return
            }
            if (bytes.isEmpty()) {
                statusView.text = "File khali hai. Dusri file chuno."
                return
            }
            pendingFileName = name.take(120)
            pendingFileMime = mime
            pendingFileB64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            fileLabel.text = "File judi hai: " + pendingFileName +
                " (" + (bytes.size / 1024) + " KB) — agle order ke saath jayegi."
            statusView.text = "File jud gayi. Ab order likh kar bhejo."
        } catch (e: Exception) {
            statusView.text = "File nahi padhi gayi: " +
                (e.message ?: "wajah nahi mili") + ". Dusri file chuno."
        }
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
        } else if (::taskContainer.isInitialized &&
            taskContainer.visibility == View.VISIBLE) {
            closeTaskPage()
        } else if (::detailContainer.isInitialized &&
            detailContainer.visibility == View.VISIBLE) {
            closeEmployeeDetail()
        } else {
            super.onBackPressed()
        }
    }

    companion object {
        private const val PREFS = "employees"
        private const val KEY_EMPLOYEES = "employees_v1"
        private const val KEY_SELECTED = "selected_id"
        private const val KEY_MASTER = "master_id"
        private const val KEY_DEFAULT_USED = "default_profile_used"
        private const val KEY_TASKS = "tasks_v1"
        private const val REQ_PICK_FILE = 4101
        private const val REQ_SAVE_TXT = 4102
        private const val MAX_FILE_BYTES = 1024 * 1024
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
              var fileName = %FILE_NAME%;
              var fileMime = %FILE_MIME%;
              var fileB64 = %FILE_B64%;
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
                  if (mode === 'approval') {
                    if (!givenSession) {
                      send({ ok: true, approvalCheck: true, hasSession: false,
                             sessionStatus: '', turnStatus: '',
                             assistantFinal: false, choices: [] });
                      return;
                    }
                    var sessionStatus = '';
                    try {
                      var sl = await window.__msg.sessions(50);
                      if (sl.status === 200 && sl.sessions) {
                        for (var si = 0; si < sl.sessions.length; si++) {
                          if (sl.sessions[si].id === givenSession) {
                            sessionStatus = sl.sessions[si].status || '';
                            break;
                          }
                        }
                      }
                    } catch (e) {}
                    var turnStatus = '';
                    var assistantFinal = false;
                    var choices = [];
                    var h0 = await window.__msg.history(givenSession, 20);
                    if (h0.status === 200 && h0.history && h0.history.turns &&
                        h0.history.turns.length) {
                      var t0 = h0.history.turns[h0.history.turns.length - 1];
                      turnStatus = t0.status || '';
                      assistantFinal = !!(t0.assistant && t0.assistant.final);
                      if (t0.choices) {
                        t0.choices.forEach(function (c) {
                          (c.options || []).forEach(function (o) { choices.push(o); });
                        });
                      }
                    }
                    send({ ok: true, approvalCheck: true, hasSession: true,
                           sessionStatus: sessionStatus, turnStatus: turnStatus,
                           assistantFinal: assistantFinal, choices: choices });
                    return;
                  }
                  progress('Connect ho gaya. Order bhej raha hu...');
                  var sessionId = givenSession || crypto.randomUUID();
                  try { await window.__msg.subscribe(sessionId); } catch (e) {}
                  var items = [{ type: 'text', text: orderText }];
                  if (fileB64) {
                    items.push({
                      type: fileMime.indexOf('image/') === 0 ? 'image' : 'file',
                      mime_type: fileMime,
                      data_base64: fileB64,
                      filename: fileName || 'file'
                    });
                  }
                  var sent = await window.__msg.send(
                    sessionId,
                    items,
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
                          var ch = [];
                          if (turn.choices) {
                            turn.choices.forEach(function (c) {
                              (c.options || []).forEach(function (o) { ch.push(o); });
                            });
                          }
                          send({ ok: true, sessionId: sessionId, reply: lastText,
                                 choices: ch });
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
