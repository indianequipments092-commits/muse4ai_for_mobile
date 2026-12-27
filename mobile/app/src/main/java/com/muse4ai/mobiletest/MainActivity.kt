package com.muse4ai.mobiletest

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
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
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Step 6 (0.9-sab): type (Chat/Image/Video), batch, library, asal Muse
 * profile file (Identity/Soul/Memory/Skills), backup ZIP, handle/avatar,
 * pause/resume, ginati, notification, onboarding, icon/naam "Muse Team".
 * UI saaf rakha hai: har screen ek main kaam, baaki band hisso/sub-tab me.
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
        var note: String = "",
        // Step 6 naye field; purane data me nahi hain, load par default.
        var handle: String = "",
        var paused: Boolean = false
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
        var code: String = "",
        // Step 6 naye field; purani history me default milta hai.
        var orderType: String = "Chat",
        var favorite: Boolean = false,
        var filesText: String = ""
    )

    // tag: direct / probe / approval_check / master_plan / worker /
    // master_final / batch / profile_read / profile_write / profile_list
    private data class Job(
        val employeeId: String, val order: String,
        val probeOnly: Boolean, val tag: String = "direct",
        val fileName: String = "", val fileMime: String = "",
        val fileB64: String = "",
        val profilePath: String = "", val profileContent: String = ""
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
    // Step 6 state
    private var selectedOrderType = "Chat"
    private val orderTypeButtons = LinkedHashMap<String, Button>()
    private var libraryFilter = "Sab"
    private val libraryButtons = LinkedHashMap<String, Button>()
    private lateinit var librarySearchInput: EditText
    private lateinit var orderSection: LinearLayout
    private lateinit var batchSection: LinearLayout
    private lateinit var librarySection: LinearLayout
    private val kaamSubButtons = LinkedHashMap<String, Button>()
    private var kaamSubTab = "order"
    private lateinit var batchInput: EditText
    private lateinit var batchCheckLabel: TextView
    private lateinit var batchLabel: TextView
    private lateinit var batchFailedLabel: TextView
    private lateinit var batchPauseButton: Button
    private lateinit var batchRetryButton: Button
    private var batchTarget = "selected"
    private val batchTargetButtons = LinkedHashMap<String, Button>()
    private var batchRunning = false
    private var batchPaused = false
    private var batchLines = mutableListOf<String>()
    private var batchIndex = 0
    private var batchDoneCount = 0
    private var batchOkCount = 0
    private var batchSkippedPaused = 0
    private val batchFailedLines = mutableListOf<String>()
    private var masterOrderType = "Chat"
    private lateinit var detailAvatar: TextView
    private lateinit var detailHandleInput: EditText
    private lateinit var detailPauseButton: Button
    private lateinit var detailProfileStatus: TextView
    private lateinit var detailProfileInput: EditText
    private lateinit var detailProfilePathLabel: TextView
    private lateinit var detailSkillInput: EditText
    private lateinit var detailSkillsContainer: LinearLayout
    private var detailProfilePath = "IDENTITY.md"
    private val profileFileButtons = LinkedHashMap<String, Button>()
    private var pendingBackupBytes: ByteArray? = null
    private lateinit var notifToggleButton: Button
    private lateinit var onboardingContainer: LinearLayout
    private lateinit var onboardingTitle: TextView
    private lateinit var onboardingBody: TextView
    private lateinit var onboardingNextButton: Button
    private var onboardingStep = 0
    private var suppressDrainStatus = false
    private lateinit var setupGuideContainer: LinearLayout
    private lateinit var detailMainButton: Button
    private lateinit var detailCheckButton: Button
    private var signInOpenMode = false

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
        createNotificationChannel()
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
                "\nDhyaan do: is phone par dusra account alag nahi rakha ja " +
                "sakta, isliye dusra employee nahi judega. Phone ka browser " +
                "hissa (Android System WebView) update karke dekho."
        }
        checkForUpdate(manual = false)
        maybeShowOnboarding()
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


    // ---------- Step 6 saaf UI helper ----------

    // Band-khulne wala hissa: title tap = andar dikhe/chhupe.
    // Roz na dabne wali cheezein yahi chhupi rehti hain.
    private fun collapsible(parent: LinearLayout, title: String): LinearLayout {
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(4), dp(2), dp(4), dp(10))
        }
        val head = button("▸  " + title, track = false) {
            val open = inner.visibility != View.VISIBLE
            inner.visibility = if (open) View.VISIBLE else View.GONE
        }
        head.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        head.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        head.setTextColor(colAccent)
        // Title ka nishan khulne par badle: dusra listener nahi, wahi
        // button apna text khud badalta hai.
        head.setOnClickListener {
            val open = inner.visibility != View.VISIBLE
            inner.visibility = if (open) View.VISIBLE else View.GONE
            head.text = (if (open) "▾  " else "▸  ") + title
        }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(14)
        parent.addView(head, lp)
        parent.addView(inner)
        return inner
    }

    // Chhota segmented chunav (Type, sub-tab, filter, batch target).
    private fun segmented(
        options: List<Pair<String, String>>,
        buttons: LinkedHashMap<String, Button>,
        current: () -> String,
        onSelect: (String) -> Unit
    ): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.clear()
        for ((i, opt) in options.withIndex()) {
            val b = button(opt.second, track = false) {
                onSelect(opt.first)
                refreshSegmented(buttons, current())
            }
            b.textSize = 14f
            b.minHeight = dp(46)
            buttons[opt.first] = b
            val lp = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (i > 0) lp.leftMargin = dp(8)
            lp.topMargin = dp(6)
            lp.bottomMargin = dp(6)
            box.addView(b, lp)
        }
        refreshSegmented(buttons, current())
        return box
    }

    private fun refreshSegmented(buttons: LinkedHashMap<String, Button>, current: String) {
        for ((value, b) in buttons) {
            val active = value == current
            b.setTypeface(b.typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
            b.setTextColor(if (active) Color.WHITE else colInk)
            b.background = cardBackground(
                if (active) colAccent else colCard,
                if (active) colAccent else colBorder)
        }
    }

    // Rang wala gol avatar: naam ka pehla akshar, rang employee ki id
    // se pakka banta hai (naam badalne par bhi wahi rang).
    private fun avatarView(emp: Employee, sizeDp: Int = 48): TextView {
        val palette = listOf(
            Color.rgb(47, 125, 107), Color.rgb(64, 110, 140),
            Color.rgb(150, 100, 60), Color.rgb(110, 90, 150),
            Color.rgb(160, 80, 90), Color.rgb(90, 130, 70),
            Color.rgb(70, 100, 110), Color.rgb(140, 110, 50))
        val idx = (emp.id.hashCode() and Int.MAX_VALUE) % palette.size
        val letter = emp.name.trim().firstOrNull()?.uppercase() ?: "?"
        return TextView(this).apply {
            text = letter
            textSize = if (sizeDp > 50) 24f else 19f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette[idx])
            }
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
    }

    private fun handleText(emp: Employee): String =
        if (emp.handle.isEmpty()) "" else "@" + emp.handle

    // Type ki hidayat order ke aage judti hai. Chat = koi prefix nahi.
    private fun typePrefix(type: String): String = when (type) {
        "Image" -> "[Order type: Image] Image banao. Neeche diye order ke " +
            "hisab se ek image banao aur file bhej do. Sirf text me " +
            "samjhakar mat chhodo, asal image file banao.\n\nOrder: "
        "Video" -> "[Order type: Video] Video banao. Neeche diye order ke " +
            "hisab se ek video banao aur file bhej do. Sirf text me " +
            "samjhakar mat chhodo, asal video file banao.\n\nOrder: "
        else -> ""
    }

    private fun setOrderType(type: String) {
        selectedOrderType = if (type in listOf("Chat", "Image", "Video")) type else "Chat"
        refreshSegmented(orderTypeButtons, selectedOrderType)
        if (::batchLabel.isInitialized) refreshBatchUi()
    }

    // Aaj ke kaam ginati history se (empId ya target naam match).
    // Ye app ki ginati hai, Muse ka quota nahi.
    private fun taskMatchesEmployee(task: TaskRecord, emp: Employee): Boolean {
        if (task.empId.isNotEmpty() && task.empId == emp.id) return true
        val parts = task.target.split(",").map { it.trim() }
        return parts.any { it == emp.name || it.startsWith(emp.name + " (") }
    }

    private fun todayCount(emp: Employee): Int {
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        val today = fmt.format(Date())
        return tasks.count {
            taskMatchesEmployee(it, emp) && fmt.format(Date(it.timeMs)) == today
        }
    }

    private fun lastTaskText(emp: Employee): String {
        val last = tasks.filter { taskMatchesEmployee(it, emp) }
            .maxByOrNull { it.timeMs } ?: return "abhi koi kaam nahi"
        val fmt = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
        return fmt.format(Date(last.timeMs))
    }

    private fun statsText(emp: Employee): String =
        "Aaj ke kaam: " + todayCount(emp) +
            "  •  Aakhri kaam: " + lastTaskText(emp) +
            "\nYe app ki ginati hai, Muse ka quota nahi."

    // ---------- Notification ----------

    private fun notifOn(): Boolean =
        getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_NOTIF_ON, true)

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            manager.createNotificationChannel(NotificationChannel(
                NOTIF_CHANNEL, "Kaam ki khabar",
                NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Kaam pura, fail, ruka ya approval ruka lage to khabar"
            })
        } catch (e: Exception) {
            // Channel na bane to app bina notification chalega.
        }
    }

    private fun hasNotifPermission(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    // Pehli baar Hinglish samjha kar ijazat maango. Mana kare to app
    // waisa hi chalega, sirf notification nahi aayegi.
    private fun askNotifPermission(force: Boolean = false) {
        if (Build.VERSION.SDK_INT < 33 || hasNotifPermission()) return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (!force && prefs.getBoolean(KEY_NOTIF_ASKED, false)) return
        prefs.edit().putBoolean(KEY_NOTIF_ASKED, true).apply()
        AlertDialog.Builder(this)
            .setTitle("Notification ki ijazat dein?")
            .setMessage("Kaam pura, fail ya ruka ho, ya approval ruka lage, " +
                "to phone par khabar aa jayegi — app khula rakhna nahi padega. " +
                "Mana kar do to bhi app waisa hi chalega, sirf khabar nahi aayegi.")
            .setPositiveButton("Ijazat do") { _, _ ->
                try {
                    requestPermissions(
                        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                        REQ_NOTIF)
                } catch (e: Exception) {
                    statusView.text = "Ijazat wala page nahi khula. Phone ki " +
                        "Settings me is app ki notification on kar sakte ho."
                }
            }
            .setNegativeButton("Abhi nahi", null)
            .show()
    }

    private fun notifyUser(title: String, body: String) {
        if (!notifOn()) return
        if (!hasNotifPermission()) {
            askNotifPermission()
            return
        }
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = PendingIntent.getActivity(
                this, 7001, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, NOTIF_CHANNEL)
            } else {
                Notification.Builder(this)
            }
            val notification = builder
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            val manager = getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            manager.notify((System.currentTimeMillis() % 100000).toInt(), notification)
        } catch (e: Exception) {
            // Notification fail ho to kaam par asar nahi.
        }
    }

    private fun refreshNotifToggle() {
        if (::notifToggleButton.isInitialized) {
            notifToggleButton.text =
                if (notifOn()) "Notification: ON (band karo)" else "Notification: OFF (chalu karo)"
        }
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
        // Saaf UI: har screen ek main kaam, ek bada main button.
        // Baaki cheezein chhoti, neeche ya band hisse me.
        val root = FrameLayout(this)
        val mainRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colBg)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(2))
        }
        header.addView(label("Muse Team", 26f, colInk).apply {
            setTypeface(typeface, Typeface.BOLD)
        })
        statusView = label("")
        header.addView(statusView)
        mainRoot.addView(header)

        val tabContent = FrameLayout(this)
        mainRoot.addView(tabContent, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---- TEAM tab: sirf card list + naya employee ----
        val (teamScroll, teamRoot) = tabPage()
        teamRoot.addView(sectionTitle("Team"))
        teamRoot.addView(label("Employee par tap karo, uska page khulega."))
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        teamRoot.addView(listContainer)
        teamRoot.addView(sectionTitle("Naya employee"))
        nameInput = input("Naam likho, jese MH12", single = true)
        teamRoot.addView(nameInput)
        teamRoot.addView(row(button("Employee jodo", primary = true) { addEmployee() }))
        tabContent.addView(teamScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        tabPages["team"] = teamScroll

        // ---- KAAM tab: Order | Batch | Library sub-tab ----
        val (kaamScroll, kaamRoot) = tabPage()
        kaamRoot.addView(sectionTitle("Kaam"))
        kaamRoot.addView(segmented(
            listOf("order" to "Order", "batch" to "Batch", "library" to "Library"),
            kaamSubButtons, { kaamSubTab }) { showKaamSub(it) })

        // Order hissa: setup guide (setup adhoora ho to) + bada dabba
        // + ek bada main button. Baaki sab chhota/band hisse me.
        orderSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setupGuideContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground(colAccentSoft, Color.rgb(196, 220, 211))
            setPadding(dp(16), dp(10), dp(16), dp(14))
            visibility = View.GONE
        }
        orderSection.addView(setupGuideContainer)
        masterLabel = label("", 16f, colInk)
        orderSection.addView(masterLabel)
        orderInput = input("Order likho, jese: aaj ka kaam batao", minL = 3)
        orderInput.textSize = 17f
        orderSection.addView(orderInput)
        orderSection.addView(label("Type chuno:"))
        orderSection.addView(segmented(
            listOf("Chat" to "Chat", "Image" to "Image", "Video" to "Video"),
            orderTypeButtons, { selectedOrderType }) { setOrderType(it) })
        val masterButton = button("Master ko order do", primary = true,
            iconRes = R.drawable.ic_send) { startMasterOrder() }
        masterButton.textSize = 17f
        masterButton.minHeight = dp(60)
        orderSection.addView(row(masterButton))
        orderSection.addView(row(
            button("Is employee ko bhejo") { sendToSelected() },
            button("Sabko bhejo") { sendToAll() }
        ))
        val aurOption = collapsible(orderSection, "Aur option")
        aurOption.addView(label("Chuna hua employee Team tab ke card se badalta hai."))
        fileLabel = label("File: koi file nahi judi hai. (2 MB tak jud sakti hai)")
        aurOption.addView(fileLabel)
        aurOption.addView(row(
            button("File jodo", iconRes = R.drawable.ic_attach) { pickFile() },
            button("File hatao") { clearPendingFile(manual = true) }
        ))
        aurOption.addView(row(
            button("Roko", track = false,
                iconRes = R.drawable.ic_stop) { stopFlow() }.also { stopButton = it }
        ))

        // Plan preview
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
        val planOkButton = button("Plan pakka, kaam baanto", primary = true) { confirmPlan() }
        planOkButton.textSize = 17f
        planOkButton.minHeight = dp(60)
        planContainer.addView(row(planOkButton))
        planContainer.addView(row(button("Plan radd karo") { cancelPlan() }))
        fallbackButton = button("Sabko wahi order bhejo") { fallbackSendAll() }
        planContainer.addView(fallbackButton)
        orderSection.addView(planContainer)

        choiceContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        orderSection.addView(choiceContainer)

        orderSection.addView(sectionTitle("Jawab"))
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
        orderSection.addView(resultScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(260)))
        orderSection.addView(row(
            button("Final copy", iconRes = R.drawable.ic_copy) { copyFinal() },
            button("Jawab copy", iconRes = R.drawable.ic_copy) { copyResults() },
            button("Share", iconRes = R.drawable.ic_share) { shareFinal() }
        ))
        val jawabAur = collapsible(orderSection, "Jawab ke aur option")
        jawabAur.addView(row(button("Final .txt save karo") { saveFinalTxt() }))
        kaamRoot.addView(orderSection)

        // Batch hissa
        batchSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        batchSection.addView(label(
            "Batch matlab: bahut saare order ek list me, ek-ek karke khud chalte hain."))
        batchSection.addView(label(
            "Har line me ek order likho. Zyada se zyada 100 order, " +
                "har order 2000 akshar tak. Upar Order hisse me chuna type (Chat/Image/Video) lagega."))
        batchInput = input("Har line me ek order", minL = 5)
        batchSection.addView(batchInput)
        batchSection.addView(row(
            button("List wali file chuno (.txt/.csv)") { pickBatchFile() },
            button("List check karo") { checkBatchList(showOnly = true) }
        ))
        batchCheckLabel = label("")
        batchSection.addView(batchCheckLabel)
        batchSection.addView(label("Order kis ko jayein?"))
        batchSection.addView(segmented(
            listOf("selected" to "Chuna employee",
                "master" to "Master (seedha, plan bina)",
                "all" to "Sabko"),
            batchTargetButtons, { batchTarget }) { batchTarget = it })
        val batchStartButton = button("Batch shuru karo", primary = true,
            iconRes = R.drawable.ic_send) { startBatch() }
        batchStartButton.textSize = 17f
        batchStartButton.minHeight = dp(60)
        batchSection.addView(row(batchStartButton))
        batchPauseButton = button("Batch roko (pause)", track = false) { toggleBatchPause() }
        batchSection.addView(row(
            batchPauseButton,
            button("Batch band karo", track = false,
                iconRes = R.drawable.ic_stop) { stopBatchFromUi() }
        ))
        batchLabel = label("Batch abhi chalu nahi hai.")
        batchSection.addView(batchLabel)
        batchFailedLabel = label("")
        batchSection.addView(batchFailedLabel)
        batchRetryButton = button("Fail wale phir chalao", track = false) { retryFailedBatch() }
        batchRetryButton.visibility = View.GONE
        batchSection.addView(row(batchRetryButton))
        kaamRoot.addView(batchSection)

        // Library hissa
        librarySection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        librarySection.addView(label(
            "Library matlab: purane sab kaam ek jagah. Star wale upar rahenge."))
        librarySearchInput = input("Purana kaam khojo", single = true)
        librarySearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { refreshHistory() }
        })
        librarySection.addView(librarySearchInput)
        librarySection.addView(segmented(
            listOf("Sab" to "Sab", "Chat" to "Chat",
                "Image" to "Image", "Video" to "Video"),
            libraryButtons, { libraryFilter }) {
            libraryFilter = it
            refreshHistory()
        })
        historyContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        librarySection.addView(historyContainer)
        kaamRoot.addView(librarySection)

        tabContent.addView(kaamScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        tabPages["kaam"] = kaamScroll

        // ---- APPROVAL tab ----
        val (approvalScroll, approvalRoot) = tabPage()
        approvalRoot.addView(sectionTitle("Approval"))
        approvalRoot.addView(label(
            "Koi kaam Allow par ruka ho to yaha dikhega. Allow hamesha " +
                "employee ke Muse page par tum khud dabaaoge."))
        val approvalButton = button("Approval check karo", primary = true) {
            queueApprovalCheck()
        }
        approvalButton.textSize = 17f
        approvalButton.minHeight = dp(60)
        approvalRoot.addView(row(approvalButton))
        approvalContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        approvalRoot.addView(approvalContainer)
        tabContent.addView(approvalScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        tabPages["approval"] = approvalScroll

        // ---- SETTINGS tab: chhoti saaf list ----
        val (settingsScroll, settingsRoot) = tabPage()
        settingsRoot.addView(sectionTitle("Settings"))
        settingsRoot.addView(label("Version: " + appVersionName() +
            " — naya version aane par app khud batayega."))
        settingsRoot.addView(row(
            button("Update check karo", primary = true) { checkForUpdate(manual = true) }
        ))
        notifToggleButton = button("", track = false) { toggleNotifications() }
        settingsRoot.addView(row(notifToggleButton))
        refreshNotifToggle()
        settingsRoot.addView(row(
            button("Notification ki ijazat do", track = false) { askNotifPermission(force = true) }
        ))
        val guide = collapsible(settingsRoot, "Guide — app kaise chalaye")
        guide.addView(label(GUIDE_TEXT, 15f, colInk))
        val settingsAur = collapsible(settingsRoot, "Aur")
        settingsAur.addView(row(
            button("History saaf karo") { confirmClearHistory() }
                .also { it.setTextColor(colDanger) }
        ))
        settingsAur.addView(label(
            "Har employee ek alag Muse account hai. Login alag-alag rehta hai, " +
                "account mix nahi hote. App password kabhi nahi maangta, " +
                "kabhi save nahi karta. Master bhi ek login wala employee hi hai."))
        tabContent.addView(settingsScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        tabPages["settings"] = settingsScroll

        // ---- Neeche tab bar ----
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

        // ---- Employee page ----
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
        val detailHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        detailAvatar = TextView(this)
        detailHead.addView(detailAvatar)
        detailTitle = sectionTitle("Employee")
        detailTitle.setPadding(dp(14), dp(10), 0, dp(2))
        detailHead.addView(detailTitle)
        detailScrollInner.addView(detailHead)
        detailInfo = label("")
        detailScrollInner.addView(detailInfo)
        // Ek bada main button: login nahi to Sign-in, login hai to Open.
        detailMainButton = button("Sign-in karo", primary = true) { detailMainAction() }
        detailMainButton.textSize = 17f
        detailMainButton.minHeight = dp(60)
        detailScrollInner.addView(row(detailMainButton))
        detailCheckButton = button("Login check karo") { queueProbe() }
        detailScrollInner.addView(row(
            button("Is employee ko order bhejo") {
                showTab("kaam")
                showKaamSub("order")
                closeEmployeeDetail()
                statusView.text = (selected()?.name ?: "Employee") +
                    " chuna hai. Order likh kar \"Is employee ko bhejo\" dabao."
            },
            detailCheckButton
        ))

        val pehchan = collapsible(detailScrollInner, "Pehchan (role, handle, note)")
        pehchan.addView(label("Role (jese Scriptwriter, khali = role hatao):"))
        detailRoleInput = input(single = true)
        pehchan.addView(detailRoleInput)
        pehchan.addView(row(button("Role lagao") { setRoleSelected() }))
        pehchan.addView(label("Handle (jese mh12, @ khud lagega, khali = hatao):"))
        detailHandleInput = input(single = true)
        pehchan.addView(detailHandleInput)
        pehchan.addView(row(button("Handle lagao") { setHandleSelected() }))
        pehchan.addView(label("Note/yaad (har order ke saath khud judegi):"))
        detailNoteInput = input(minL = 2)
        pehchan.addView(detailNoteInput)
        pehchan.addView(row(button("Note lagao") { setNoteSelected() }))
        pehchan.addView(label("Naam badlo:"))
        detailNameInput = input(single = true)
        pehchan.addView(detailNameInput)
        pehchan.addView(row(
            button("Naam badlo") { renameSelected() },
            button("Master banao") { makeSelectedMaster() }
        ))

        val profileSection = collapsible(detailScrollInner, "Muse profile file")
        profileSection.addView(label(
            "Ye asal Muse profile file hai — wahi jo Muse apne baare me " +
                "padhta hai. Badlav seedha Muse par save hoga."))
        profileSection.addView(segmented(
            listOf("IDENTITY.md" to "Identity", "SOUL.md" to "Soul",
                "MEMORY.md" to "Memory"),
            profileFileButtons, { detailProfilePath }) {
            detailProfilePath = it
            refreshProfilePathLabel()
        })
        detailProfilePathLabel = label("")
        profileSection.addView(detailProfilePathLabel)
        detailProfileInput = input("File ka text yaha aayega", minL = 6)
        profileSection.addView(detailProfileInput)
        profileSection.addView(row(
            button("Muse se padho") { profileRead() },
            button("Muse par save karo") { profileWrite() }
        ))
        profileSection.addView(label("Skills (Muse ki seekhi hui khaas baatein):"))
        profileSection.addView(row(
            button("Skills list Muse se lao") { profileListSkills() }
        ))
        detailSkillsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        profileSection.addView(detailSkillsContainer)
        detailSkillInput = input("Skill ka naam", single = true)
        profileSection.addView(detailSkillInput)
        profileSection.addView(row(
            button("Skill padho") { skillRead() },
            button("Skill save karo") { skillWrite() }
        ))
        detailProfileStatus = label("")
        profileSection.addView(detailProfileStatus)

        val backupSection = collapsible(detailScrollInner, "Backup")
        backupSection.addView(label(
            "Backup me naam, handle, role, note, ruka-hua haal aur is " +
                "employee ke purane kaam jayenge. Login, password ya " +
                "sign-in bilkul nahi jayega."))
        backupSection.addView(row(
            button("Backup banao (ZIP save karo)") { startBackupSave() }
        ))
        backupSection.addView(row(
            button("Backup se wapas lao") { pickBackupFile() }
        ))
        backupSection.addView(label(
            "Backup se naya employee bane to uska sign-in dobara karna hoga."))

        val detailAur = collapsible(detailScrollInner, "Aur")
        detailAur.addView(row(
            button("Dobara sign-in karo") { openSignIn() },
            button("Login check karo") { queueProbe() }
        ))
        detailAur.addView(row(button("Nayi chat shuru karo") { resetChat() }))

        val khatra = collapsible(detailScrollInner, "Khatra (roko / hatao)")
        detailPauseButton = button("Employee roko (pause)") { togglePauseSelected() }
        khatra.addView(row(detailPauseButton))
        khatra.addView(label(
            "Ruka hua employee ko order nahi jayega. Sabko/batch/master " +
                "me woh chhod diya jayega."))
        khatra.addView(row(
            button("Employee hatao") { confirmRemove() }
                .also { it.setTextColor(colDanger) }
        ))
        detailContainer.addView(button("Wapas jao", track = false) {
            closeEmployeeDetail()
        })
        root.addView(detailContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- Task page ----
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
        taskScrollInner.addView(label("Follow-up (usi employee ko jayega):"))
        taskFollowInput = input("Follow-up likho", minL = 2)
        taskScrollInner.addView(taskFollowInput)
        taskScrollInner.addView(row(
            button("Follow-up bhejo", primary = true,
                iconRes = R.drawable.ic_send) { sendTaskFollowUp() },
            button("Phir chalao") { runTaskAgain() }
        ))
        taskScrollInner.addView(row(
            button("Final copy karo", iconRes = R.drawable.ic_copy) { copyTaskFinal() },
            button("Final share karo", iconRes = R.drawable.ic_share) { shareTaskFinal() }
        ))
        taskContainer.addView(button("Wapas jao", track = false) {
            closeTaskPage()
        })
        root.addView(taskContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- Sign-in / Open screen ----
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
        root.addView(signInContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- Pehli baar ki chhoti hidayat ----
        onboardingContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(36), dp(24), dp(24))
            setBackgroundColor(colBg)
            visibility = View.GONE
        }
        onboardingTitle = label("", 26f, colInk).apply {
            setTypeface(typeface, Typeface.BOLD)
        }
        onboardingContainer.addView(onboardingTitle)
        onboardingBody = label("", 17f, colInk)
        onboardingContainer.addView(onboardingBody)
        onboardingNextButton = button("Aage", track = false, primary = true) {
            nextOnboarding()
        }
        onboardingNextButton.textSize = 17f
        onboardingNextButton.minHeight = dp(60)
        onboardingContainer.addView(row(onboardingNextButton))
        onboardingContainer.addView(row(
            button("Chhodo, seedha app kholo", track = false) { finishOnboarding() }
        ))
        root.addView(onboardingContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        hiddenHolder = FrameLayout(this).apply { visibility = View.INVISIBLE }
        root.addView(hiddenHolder, FrameLayout.LayoutParams(dp(2), dp(2)))

        setContentView(root)
        showKaamSub("order")
        showTab(currentTab)
        refreshSetupGuide()
    }

    private fun showKaamSub(sub: String) {
        kaamSubTab = sub
        if (::orderSection.isInitialized) {
            orderSection.visibility = if (sub == "order") View.VISIBLE else View.GONE
            batchSection.visibility = if (sub == "batch") View.VISIBLE else View.GONE
            librarySection.visibility = if (sub == "library") View.VISIBLE else View.GONE
        }
        refreshSegmented(kaamSubButtons, kaamSubTab)
        if (sub == "library") refreshHistory()
        if (sub == "batch") refreshBatchUi()
    }

    // Setup guide: jo ho gaya tick, agla step bada button, baaki halka.
    // Setup pura ho jaye to guide gayab — seedha order wala screen.
    private fun refreshSetupGuide() {
        if (!::setupGuideContainer.isInitialized) return
        val master = employeeById(masterId)
        val anyLogin = employees.any { it.status == STATUS_LOGIN_HAI }
        val masterReady = master != null && master.status == STATUS_LOGIN_HAI &&
            !master.paused && workersOf(master).isNotEmpty()
        if (employees.isNotEmpty() && anyLogin && masterReady) {
            setupGuideContainer.visibility = View.GONE
            return
        }
        setupGuideContainer.visibility = View.VISIBLE
        setupGuideContainer.removeAllViews()
        setupGuideContainer.addView(label("Shuru karne ke step:", 17f, colInk).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(2))
        })
        fun stepLine(done: Boolean, text: String) {
            setupGuideContainer.addView(label(
                (if (done) "✓ ho gaya — " else "○ baki — ") + text,
                15f, if (done) colAccent else colInk).apply {
                setPadding(0, dp(1), 0, dp(1))
            })
        }
        stepLine(employees.isNotEmpty(), "1) Employee jodo")
        stepLine(anyLogin, "2) Sign-in karo")
        stepLine(masterReady, "3) Master chuno (boss) aur ek worker rakho")
        stepLine(false, "4) Order do")
        val nextText: String
        val nextAction: () -> Unit
        when {
            employees.isEmpty() -> {
                nextText = "Pehla employee jodo"
                nextAction = {
                    showTab("team")
                    nameInput.requestFocus()
                }
            }
            !anyLogin -> {
                val emp = selected() ?: employees.first()
                nextText = emp.name + " ka sign-in karo"
                nextAction = {
                    selectedId = emp.id
                    saveEmployees()
                    openSignIn()
                }
            }
            master == null || master.status != STATUS_LOGIN_HAI -> {
                val emp = employees.firstOrNull { it.status == STATUS_LOGIN_HAI }
                if (emp != null) {
                    nextText = emp.name + " ko Master banao"
                    nextAction = {
                        masterId = emp.id
                        selectedId = emp.id
                        saveEmployees()
                        refreshList()
                        statusView.text = emp.name + " Master ban gaya."
                    }
                } else {
                    nextText = "Sign-in karo"
                    nextAction = { showTab("team") }
                }
            }
            master.paused -> {
                nextText = "Master " + master.name + " ruka hai — page kholo"
                nextAction = { openEmployeeDetail(master) }
            }
            employees.size < 2 -> {
                nextText = "Dusra employee jodo (worker)"
                nextAction = {
                    showTab("team")
                    nameInput.requestFocus()
                    statusView.text = "Worker ka naam likh kar \"Employee jodo\" dabao, " +
                        "phir uska sign-in karo. Tab Master kaam baant payega."
                }
            }
            else -> {
                val worker = employees.firstOrNull {
                    it.id != master.id && it.status != STATUS_LOGIN_HAI
                }
                val pausedWorker = employees.firstOrNull {
                    it.id != master.id && it.paused
                }
                when {
                    worker != null -> {
                        nextText = worker.name + " (worker) ka sign-in karo"
                        nextAction = {
                            selectedId = worker.id
                            saveEmployees()
                            openSignIn()
                        }
                    }
                    pausedWorker != null -> {
                        nextText = pausedWorker.name + " ruka hai — page kholo"
                        nextAction = { openEmployeeDetail(pausedWorker) }
                    }
                    else -> {
                        nextText = "Team dekho"
                        nextAction = { showTab("team") }
                    }
                }
            }
        }
        val nextButton = button(nextText, track = false, primary = true) { nextAction() }
        nextButton.textSize = 17f
        nextButton.minHeight = dp(58)
        setupGuideContainer.addView(row(nextButton))
    }

    // ---------- Onboarding (pehli baar, chhota) ----------

    private fun maybeShowOnboarding() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ONBOARDING_DONE, false)) return
        onboardingStep = 0
        showOnboardingStep()
        onboardingContainer.visibility = View.VISIBLE
    }

    private fun showOnboardingStep() {
        val steps = listOf(
            "Muse Team me swagat hai" to
                "Yaha tum apni Muse team ko order doge. Ek employee matlab " +
                "ek Muse account. Pehle employee jodo, phir uska sign-in karo.",
            "Master boss hoga" to
                "Ek employee ko Master (boss) banao. Bada order Master ko do — " +
                "woh kaam baant kar final jawab jod dega.",
            "Order dena aasan hai" to
                "Kaam tab me order likho, type chuno (Chat/Image/Video), " +
                "\"Master ko order do\" dabao. Plan dekho, pakka karo, " +
                "final jawab sabse upar milega.",
            "Bas, shuru karo" to
                "Upar step-guide batayegi agla step kya hai. Jo ho jayega " +
                "woh tick ho jayega. Chalo, pehle step par chalte hain."
        )
        val step = steps[onboardingStep.coerceIn(0, steps.size - 1)]
        onboardingTitle.text = step.first
        onboardingBody.text = step.second +
            "\n\n(" + (onboardingStep + 1) + " / " + steps.size + ")"
        onboardingNextButton.text =
            if (onboardingStep >= steps.size - 1) "Shuru karo" else "Aage"
    }

    private fun nextOnboarding() {
        if (onboardingStep >= 3) {
            finishOnboarding()
            return
        }
        onboardingStep++
        showOnboardingStep()
    }

    private fun finishOnboarding() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_ONBOARDING_DONE, true).apply()
        onboardingContainer.visibility = View.GONE
        showTab("kaam")
        showKaamSub("order")
        refreshSetupGuide()
        statusView.text = "Upar wale step-guide se agla step dabao."
    }

    private fun toggleNotifications() {
        val now = !notifOn()
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_NOTIF_ON, now).apply()
        refreshNotifToggle()
        statusView.text = if (now) {
            askNotifPermission(force = true)
            "Notification chalu hai."
        } else {
            "Notification band hai. Kaam waisa hi chalega."
        }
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
        // Avatar dobara banao taaki rang/akshar sahi rahe.
        val head = detailAvatar.parent as? LinearLayout
        if (head != null) {
            val idx = head.indexOfChild(detailAvatar)
            head.removeView(detailAvatar)
            detailAvatar = avatarView(emp, 56)
            head.addView(detailAvatar, idx)
        }
        detailTitle.setCompoundDrawables(
            if (emp.id == masterId) icon(R.drawable.ic_star, colAccent, 20) else null,
            null, null, null)
        detailTitle.compoundDrawablePadding = dp(8)
        detailTitle.text = emp.name +
            if (emp.id == masterId) " (Master)" else ""
        val handleLine = if (emp.handle.isEmpty()) "" else handleText(emp) + "\n"
        detailInfo.text = handleLine +
            "Login: " + statusText(emp) +
            (if (emp.paused) "\nRuka hua hai — order nahi jayega." else "") +
            "\n" + statsText(emp)
        // Niyam: login hai to Sign-in button nahi, Open button.
        // Login nahi to bada Sign-in. Haal pakka nahi to Open +
        // Login check saath me.
        when (emp.status) {
            STATUS_LOGIN_HAI -> {
                detailMainButton.text = "Open karo"
                detailCheckButton.visibility = View.GONE
            }
            STATUS_LOGIN_NAHI -> {
                detailMainButton.text = "Sign-in karo"
                detailCheckButton.visibility = View.GONE
            }
            else -> {
                detailMainButton.text = "Open karo"
                detailCheckButton.visibility = View.VISIBLE
            }
        }
        detailPauseButton.text =
            if (emp.paused) "Employee phir chalu karo" else "Employee roko (pause)"
        detailRoleInput.setText(emp.role)
        detailHandleInput.setText(emp.handle)
        detailNoteInput.setText(emp.note)
        detailNameInput.setText(emp.name)
        refreshProfilePathLabel()
        detailContainer.visibility = View.VISIBLE
    }

    private fun detailMainAction() {
        val emp = selected() ?: run {
            statusView.text = "Pehle employee chuno."
            return
        }
        if (emp.status == STATUS_LOGIN_NAHI) openSignIn()
        else openEmployeePage(emp, approvalMode = false, openMode = true)
    }

    private fun refreshProfilePathLabel() {
        if (::detailProfilePathLabel.isInitialized) {
            detailProfilePathLabel.text = "Abhi wali file: " + detailProfilePath
            refreshSegmented(profileFileButtons, detailProfilePath)
        }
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
            "\nType: " + task.orderType +
            "\nKis ko: " + task.target +
            "\nStatus: " + task.status +
            "\n\nOrder:\n" + task.order +
            "\n\nFinal jawab:\n" +
            (if (task.finalText.isBlank()) "(final jawab nahi aaya)" else task.finalText) +
            if (task.filesText.isBlank()) "" else "\n\n" + task.filesText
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
                putExtra(Intent.EXTRA_SUBJECT, "Muse Team final jawab")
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
        showKaamSub("order")
        orderInput.setText(task.order)
        setOrderType(task.orderType)
        when (task.kind) {
            "Master order" -> startMasterOrder()
            "Sabko order" -> sendToAll()
            "Batch order" -> {
                if (task.empId.isEmpty()) sendToAll()
                else {
                    val emp = employeeById(task.empId)
                    if (emp != null) {
                        selectedId = emp.id
                        saveEmployees()
                        refreshList()
                    }
                    sendToSelected()
                }
            }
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
        if (emp.paused) {
            statusView.text = emp.name + " ruka hua hai. Pehle employee page " +
                "se use phir chalu karo, tab follow-up jayega."
            return
        }
        if (emp.sessionId.isNullOrEmpty()) {
            statusView.text = emp.name + " ki koi purani chat nahi hai, isliye " +
                "follow-up nahi jayega. Kaam tab se naya order bhejo."
            return
        }
        closeTaskPage()
        showTab("kaam")
        showKaamSub("order")
        addTask("Follow-up", emp.name, text, emp.id, task.orderType)
        if (!enqueue(listOf(makeJob(emp, text, tag = "direct",
                orderType = task.orderType)))) {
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
                if (emp.paused) {
                    statusView.text = emp.name + " ruka hua hai. Pehle use " +
                        "phir chalu karo, tab jawab jayega."
                    return@button
                }
                closeTaskPage()
                showTab("kaam")
                showKaamSub("order")
                choiceContainer.removeAllViews()
                addTask("Follow-up", emp.name, choice, emp.id, "Chat")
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
        else -> "login haal pakka nahi — Login check dabao"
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
                    note = o.optString("note", ""),
                    handle = o.optString("handle", ""),
                    paused = o.optBoolean("paused", false)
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
                put("handle", emp.handle)
                put("paused", emp.paused)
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
            listContainer.addView(label(
                "Abhi koi employee nahi hai. Neeche naam likh kar " +
                    "\"Employee jodo\" dabao — wahi pehla step hai.", 16f, colInk))
        }
        for (emp in employees) {
            val isMaster = emp.id == masterId
            val isSelected = emp.id == selectedId
            // Card par sirf avatar, naam, master nishan, login haal.
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                background = cardBackground(
                    if (isSelected) colAccentSoft else colCard,
                    if (isMaster) colAccent else colBorder,
                    if (isMaster) 2 else 1)
                isClickable = true
                isFocusable = true
                setOnClickListener { openEmployeeDetail(emp) }
            }
            card.addView(avatarView(emp, 48))
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, 0, 0)
            }
            texts.addView(label(
                emp.name + if (isSelected) "  (chuna hua)" else "",
                18f, colInk).apply {
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, 0, 0, dp(2))
                if (isMaster) {
                    setCompoundDrawables(icon(R.drawable.ic_star, colAccent, 18),
                        null, null, null)
                    compoundDrawablePadding = dp(8)
                }
            })
            texts.addView(label(
                (if (isMaster) "Master  •  " else "") +
                    "Login: " + statusText(emp) +
                    if (emp.paused) "  •  Ruka hua" else ""
            ).apply { setPadding(0, 0, 0, 0) })
            card.addView(texts)
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(12)
            listContainer.addView(card, lp)
        }
        if (::masterLabel.isInitialized) {
            val master = employeeById(masterId)
            masterLabel.text = when {
                master == null ->
                    "Master nahi chuna hai. Team tab me employee khol kar " +
                        "\"Master banao\" dabao (Pehchan hisse me hai)."
                master.paused ->
                    "Master " + master.name + " ruka hua hai. Team tab me " +
                        "uska page khol kar phir chalu karo."
                master.status == STATUS_LOGIN_NAHI ->
                    "Master " + master.name + " ka login nahi hai. Team tab " +
                        "me uska page khol kar sign-in karo."
                master.status != STATUS_LOGIN_HAI ->
                    "Master: " + master.name + " — login haal pakka nahi. " +
                        "Team tab me page khol kar Login check dabao."
                else ->
                    "Master (boss): " + master.name +
                        (if (master.role.isNotEmpty()) " (" + master.role + ")" else "") +
                        " — order likho, Master kaam baantega."
            }
            masterLabel.setCompoundDrawables(
                if (master == null) null else icon(R.drawable.ic_star, colAccent, 18),
                null, null, null)
            masterLabel.compoundDrawablePadding = dp(8)
        }
        refreshSetupGuide()
        refreshActionStates()
    }

    private fun setHandleSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pehle employee chuno."
            return
        }
        var handle = detailHandleInput.text.toString().trim()
        if (handle.startsWith("@")) handle = handle.substring(1).trim()
        if (handle.isNotEmpty()) {
            val okChars = handle.all {
                it.isLetterOrDigit() || it == '_' || it == '.' || it == '-'
            }
            if (!okChars || handle.length > 30) {
                statusView.text = "Handle me sirf akshar, number, _ . - chalega, " +
                    "30 akshar tak. Jese mh12."
                return
            }
            if (employees.any {
                    it.id != emp.id && it.handle.equals(handle, ignoreCase = true)
                }) {
                statusView.text = "Ye handle kisi aur employee ka hai. Dusra rakho."
                return
            }
        }
        emp.handle = handle
        saveEmployees()
        openEmployeeDetail(emp)
        statusView.text = if (handle.isEmpty()) emp.name + " ka handle hat gaya."
            else emp.name + " ka handle lag gaya: @" + handle
    }

    private fun togglePauseSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pehle employee chuno."
            return
        }
        emp.paused = !emp.paused
        saveEmployees()
        refreshList()
        openEmployeeDetail(emp)
        statusView.text = if (emp.paused) {
            emp.name + " ruk gaya. Ab use order nahi jayega; sabko/batch/" +
                "master me woh chhod diya jayega."
        } else {
            emp.name + " phir chalu ho gaya. Ab order ja sakta hai."
        }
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
                        attachFile: Boolean = false,
                        orderType: String = "Chat"): Job =
        Job(emp.id, withNote(emp, typePrefix(orderType) + order),
            probeOnly = false, tag = tag,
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
                else -> "login haal pakka nahi — check dabao ya page kholo"
            }
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(14))
                background = cardBackground(colCard, colBorder)
            }
            val headRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            headRow.addView(avatarView(emp, 40))
            headRow.addView(label(
                emp.name + if (emp.paused) "  •  Ruka hua" else "",
                17f, colInk).apply {
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(12), 0, 0, dp(2))
            })
            rowView.addView(headRow)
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
                    code = o.optString("code", ""),
                    orderType = o.optString("orderType", "Chat"),
                    favorite = o.optBoolean("favorite", false),
                    filesText = o.optString("filesText", "")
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
        while (tasks.size > 200) tasks.removeAt(tasks.size - 1)
        if (changed) saveTasks()
    }

    private fun saveTasks() {
        val arr = JSONArray()
        for (task in tasks.take(200)) {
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
                put("orderType", task.orderType)
                put("favorite", task.favorite)
                put("filesText", task.filesText)
            })
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_TASKS, arr.toString()).apply()
    }

    private fun addTask(kind: String, target: String, order: String,
                        empId: String = "", orderType: String = "Chat") {
        val now = System.currentTimeMillis()
        val task = TaskRecord(UUID.randomUUID().toString(),
            now, kind, target, order, "chal raha hai",
            empId = empId,
            code = "K-" + String.format(Locale.US, "%04d", (now / 1000) % 10000),
            orderType = orderType)
        tasks.add(0, task)
        while (tasks.size > 200) tasks.removeAt(tasks.size - 1)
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

    // Library: khojo, type filter, star wale upar, hatao confirm se.
    private fun refreshHistory() {
        if (!::historyContainer.isInitialized) return
        historyContainer.removeAllViews()
        val query = if (::librarySearchInput.isInitialized) {
            librarySearchInput.text.toString().trim().lowercase()
        } else ""
        val shown = tasks.filter { task ->
            (libraryFilter == "Sab" || task.orderType == libraryFilter) &&
                (query.isEmpty() ||
                    task.order.lowercase().contains(query) ||
                    task.target.lowercase().contains(query) ||
                    task.kind.lowercase().contains(query) ||
                    task.code.lowercase().contains(query) ||
                    task.finalText.lowercase().contains(query))
        }.sortedByDescending { it.favorite }
        if (shown.isEmpty()) {
            historyContainer.addView(label(
                if (tasks.isEmpty()) "Abhi koi purana kaam nahi hai. " +
                    "Order hisse me pehla order do."
                else "Is khoj/filter me koi kaam nahi mila."))
            return
        }
        val fmt = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
        for (task in shown) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(10), dp(16), dp(12))
                background = cardBackground(colCard, colBorder)
                isClickable = true
                isFocusable = true
                setOnClickListener { openTaskPage(task) }
            }
            val shortOrder = task.order.replace("\n", " ").take(70)
            card.addView(label(
                (if (task.code.isNotEmpty()) task.code + " • " else "") +
                    task.orderType + " • " + task.status + " • " +
                    fmt.format(Date(task.timeMs)),
                14f, colMuted).apply { setPadding(0, 0, 0, dp(2)) })
            card.addView(label(shortOrder, 16f, colInk).apply {
                setPadding(0, 0, 0, dp(2))
            })
            card.addView(label("Kis ko: " + task.target + " • " + task.kind)
                .apply { setPadding(0, 0, 0, dp(4)) })
            val starButton = button(
                if (task.favorite) "★ Star laga hai" else "☆ Star lagao",
                track = false, iconRes = R.drawable.ic_star) {
                task.favorite = !task.favorite
                saveTasks()
                refreshHistory()
            }
            starButton.textSize = 14f
            starButton.minHeight = dp(46)
            val trashButton = button("Hatao", track = false) {
                confirmDeleteTask(task)
            }
            trashButton.textSize = 14f
            trashButton.minHeight = dp(46)
            trashButton.setTextColor(colDanger)
            card.addView(row(starButton, trashButton))
            val hlp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            hlp.topMargin = dp(10)
            historyContainer.addView(card, hlp)
        }
    }

    private fun confirmDeleteTask(task: TaskRecord) {
        if (task.id == activeTaskId && activeTaskOpen) {
            statusView.text = "Ye kaam abhi chal raha hai, pehle pura hone do."
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Ye kaam hata dein?")
            .setMessage("Purana kaam aur uska final jawab library se hat jayega.")
            .setPositiveButton("Haan, hatao") { _, _ ->
                tasks.remove(task)
                saveTasks()
                refreshHistory()
                statusView.text = "Kaam library se hat gaya."
            }
            .setNegativeButton("Nahi", null)
            .show()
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

    // Naya employee banao (alag account ke saath). Na bane to null
    // aur wajah status me. Login haal "login nahi" se shuru hota hai,
    // taaki page par bada Sign-in button dikhe.
    private fun createEmployee(name: String): Employee? {
        if (!defaultProfileUsed) {
            defaultProfileUsed = true
            return Employee(UUID.randomUUID().toString(), name, null,
                status = STATUS_LOGIN_NAHI)
        }
        if (!multiProfileSupported) {
            AlertDialog.Builder(this)
                .setTitle("Dusra employee nahi judega")
                .setMessage(
                    "Is phone par dusra account alag rakhna mumkin nahi hai. " +
                        "Account mix karne ke bajaye app yahi ruk raha hai. " +
                        "Play Store se Android System WebView update karke " +
                        "phir try karo.")
                .setPositiveButton("Samajh gaya", null)
                .show()
            return null
        }
        val profileName = "emp_" + UUID.randomUUID().toString().replace("-", "")
        try {
            ProfileStore.getInstance().getOrCreateProfile(profileName)
        } catch (e: Exception) {
            statusView.text = "Alag account nahi bana. Dobara try karo."
            return null
        }
        return Employee(UUID.randomUUID().toString(), name, profileName,
            status = STATUS_LOGIN_NAHI)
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
        val emp = createEmployee(name) ?: return
        employees.add(emp)
        selectedId = emp.id
        nameInput.text.clear()
        saveEmployees()
        refreshList()
        refreshApprovalList()
        openEmployeeDetail(emp)
        statusView.text = emp.name + " jud gaya. Ab bada \"Sign-in karo\" " +
            "dabao aur uske apne Muse account se login karo."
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
            "\n\nUska sign-in bhi phone se hat jayega."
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

    private fun openEmployeePage(emp: Employee, approvalMode: Boolean,
                                 openMode: Boolean = false) {
        if (busy) {
            statusView.text = "Order ja raha hai, pehle woh pura hone do."
            return
        }
        closeSignIn(destroyOnly = true)
        val webView = createWebView(emp, signInContainer)
        if (webView == null) {
            statusView.text = emp.name + " ka alag account is phone par nahi " +
                "ban raha. Phone ka browser hissa update karke dekho."
            return
        }
        signInWebView = webView
        signInEmployeeId = emp.id
        signInApprovalMode = approvalMode
        signInOpenMode = openMode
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
        signInTitle.text = emp.name +
            if (approvalMode || openMode) " ka Muse page" else " ka sign-in"
        signInStatus.text = when {
            approvalMode ->
                "Approval card dikhe to yahi Allow karo. Ho jaye to " +
                    "\"Wapas jao\" dabao — approval list dobara check hogi."
            openMode ->
                "Ye " + emp.name + " ka Muse page hai, uske apne account me. " +
                    "Dekh lo, phir \"Wapas jao\" dabao — login haal khud " +
                    "check ho jayega."
            else ->
                "Uske apne Muse account se login karo. " +
                    "Chat wala page aane par \"Sign-in ho gaya, wapas jao\" dabao."
        }
        signInBackButton.text = if (approvalMode || openMode) "Wapas jao"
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
        signInOpenMode = false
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
                // Wapas aate hi login haal khud check — user ko dobara
                // button nahi dabana padega.
                statusView.text = emp.name + " ke page se wapas aa gaye. " +
                    "Login haal check ho raha hai..."
                selectedId = emp.id
                openEmployeeDetail(emp)
                queueProbeFor(emp)
            }
        }
    }

    // ---------- Order bhejna (chhupa hua gateway WebView) ----------

    private fun queueProbe() {
        val emp = selected() ?: run {
            statusView.text = "Pehle employee chuno."
            return
        }
        queueProbeFor(emp)
    }

    private fun queueProbeFor(emp: Employee) {
        if (busy || updateDownloading) {
            statusView.text = "Kaam chal raha hai, pehle woh pura hone do."
            return
        }
        statusView.text = emp.name + " ka login check ho raha hai..."
        enqueue(listOf(Job(emp.id, "", probeOnly = true, tag = "login_check")))
    }

    private fun sendToSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pehle Team tab se employee chuno."
            return
        }
        if (emp.paused) {
            statusView.text = emp.name + " ruka hua hai, order nahi jayega. " +
                "Team tab me uska page khol kar phir chalu karo."
            return
        }
        if (emp.status == STATUS_LOGIN_NAHI) {
            statusView.text = emp.name + " ka login nahi hai. Team tab me " +
                "uska page khol kar sign-in karo."
            return
        }
        val order = orderInput.text.toString().trim()
        if (order.isEmpty()) {
            statusView.text = "Pehle order likho."
            return
        }
        addTask("Direct order", emp.name, order, emp.id, selectedOrderType)
        if (enqueue(listOf(makeJob(emp, order, attachFile = true,
                orderType = selectedOrderType)))) {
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
        val targets = employees.filter {
            it.status != STATUS_LOGIN_NAHI && !it.paused
        }
        val skippedLogin = employees.count { it.status == STATUS_LOGIN_NAHI }
        val skippedPaused = employees.count {
            it.paused && it.status != STATUS_LOGIN_NAHI
        }
        if (targets.isEmpty()) {
            statusView.text = "Koi employee taiyaar nahi hai (login hai aur " +
                "ruka na ho). Pehle sign-in karo ya ruka employee chalu karo."
            return
        }
        if (skippedLogin > 0 || skippedPaused > 0) {
            statusView.text = "Chhod diye: " + skippedLogin +
                " login bina, " + skippedPaused + " ruke hue. Baaki " +
                targets.size + " ko bhej raha hu."
        }
        addTask("Sabko order", targets.joinToString(", ") { it.name },
            order, "", selectedOrderType)
        if (enqueue(targets.map {
                makeJob(it, order, attachFile = true, orderType = selectedOrderType)
            })) {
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
                job.tag != "approval_check" && job.tag != "login_check" &&
                !job.tag.startsWith("profile_")) {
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
            if (batchRunning) {
                // Batch pause par khada hai: poora batch band karo.
                batchRunning = false
                batchPaused = false
                statusView.text = "Batch band ho gaya. " + batchDoneCount +
                    "/" + batchLines.size + " order hue the."
                notifyUser("Batch ruka", batchDoneCount.toString() + "/" +
                    batchLines.size + " order hue, baaki band.")
                refreshBatchUi()
                return
            }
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
        statusView.text = if (batchRunning) {
            "Batch " + (batchDoneCount + 1) + "/" + batchLines.size +
                " — " + emp.name + " ko order ja raha hai..."
        } else {
            emp.name + ": shuru ho raha hai..."
        }
        if (job.tag != "approval_check" && job.tag != "login_check" &&
            !job.tag.startsWith("profile_")) {
            setBlock(emp.id, emp.name + " — shuru ho raha hai...")
        }

        val webView = createWebView(emp, hiddenHolder)
        if (webView == null) {
            emp.status = STATUS_UNKNOWN
            saveEmployees()
            refreshList()
            if (job.tag == "approval_check") {
                approvalStates[emp.id] = "check nahi hua — alag account nahi ban raha"
                refreshApprovalList()
            } else {
                setBlock(emp.id, emp.name + " — nahi hua\nIs phone par alag " +
                    "account nahi ban raha. Phone ka browser hissa update karo.")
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
                    finishCurrent(emp, emp.name + " — nahi hua\nPage load nahi hua: " +
                        error.description + " (code " + error.errorCode + ")")
                }
            }
        }
        watchdog?.let { handler.removeCallbacks(it) }
        val wd = Runnable {
            if (token == currentToken) {
                finishCurrent(emp, emp.name + " — nahi hua\n4 minute me jawab nahi aaya. " +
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
            finishCurrent(emp, emp.name + " — nahi hua\nApp ka ek hissa " +
                "nahi mila. App ka naya version install karke dekho.")
            return
        }
        val webView = gatewayWebView ?: return
        statusView.text = emp.name + ": Muse se jud raha hai..."
        val mode = when {
            job.tag == "approval_check" -> "approval"
            job.tag == "profile_read" -> "profile_read"
            job.tag == "profile_write" -> "profile_write"
            job.tag == "profile_list" -> "profile_list"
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
            .replace("%PROFILE_PATH%", JSONObject.quote(job.profilePath))
            .replace("%PROFILE_CONTENT%", JSONObject.quote(job.profileContent))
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
                    if (approvalStates[emp.id]?.contains("ruka") == true) {
                        notifyUser("Approval ruka lagta hai",
                            emp.name + " ka kaam ruka hai. App me Approval " +
                                "tab se page khol kar Allow karo.")
                    }
                    finishCurrent(emp, "")
                } else if (obj.optBoolean("profile")) {
                    handleProfileResult(emp, obj)
                    suppressDrainStatus = true
                    finishCurrent(emp, "")
                } else if (obj.optBoolean("probeOnly")) {
                    statusView.text = emp.name + " — login hai ✓ Ab order " +
                        "bhej sakte ho, ya Open karo dabao."
                    suppressDrainStatus = true
                    finishCurrent(emp, "")
                    if (::detailContainer.isInitialized &&
                        detailContainer.visibility == View.VISIBLE &&
                        selectedId == emp.id) openEmployeeDetail(emp)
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
                            notifyUser("Approval/choice ruka hai",
                                emp.name + " ne option diye hain: " +
                                    opts.joinToString(" / ") +
                                    ". App me jawab do ya page khol kar Allow karo.")
                        }
                    }
                    lastOutcomeOk = true
                    if (activeTaskOpen && job?.tag != "approval_check") {
                        taskOkCount++
                        currentJobCounted = true
                    }
                    lastOutcomeReply = obj.optString("reply")
                    val filesText = filesTextFrom(obj)
                    if (filesText.isNotEmpty()) {
                        tasks.firstOrNull { it.id == activeTaskId }?.let { t ->
                            t.filesText = if (t.filesText.isEmpty()) filesText
                                else t.filesText + "\n" + filesText
                            saveTasks()
                        }
                        if (lastOutcomeReply.isBlank()) {
                            lastOutcomeReply = "(text jawab khali hai, " +
                                "par file aayi hai — neeche dekho)"
                        }
                    }
                    if (job?.tag == "worker") {
                        workerReplies[emp.id] = lastOutcomeReply +
                            if (filesText.isEmpty()) "" else "\n\n" + filesText
                    }
                    val block = when (job?.tag) {
                        "master_plan" -> emp.name +
                            " (Master) plan bana raha tha — plan neeche hai."
                        "master_final" -> emp.name +
                            " (Master) final jawab jod raha tha — final jawab sabse upar hai." +
                            if (filesText.isEmpty()) "" else "\n\n" + filesText
                        else -> emp.name + " ka jawab:\n\n" + lastOutcomeReply +
                            (if (filesText.isEmpty()) "" else "\n\n" + filesText) +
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
                        "check nahi hua — page khol kar dekho"
                    }
                    refreshApprovalList()
                    finishCurrent(emp, "")
                    return
                }
                if (job != null && job.tag.startsWith("profile_")) {
                    val msg = if (step == "probe") {
                        emp.name + " ka login nahi hai. Pehle sign-in karo, " +
                            "phir profile file padho/save karo."
                    } else {
                        "Profile file ka kaam nahi hua: " +
                            obj.optString("message")
                    }
                    if (::detailProfileStatus.isInitialized) {
                        detailProfileStatus.text = msg
                    }
                    statusView.text = msg
                    suppressDrainStatus = true
                    finishCurrent(emp, "")
                    if (::detailContainer.isInitialized &&
                        detailContainer.visibility == View.VISIBLE &&
                        selectedId == emp.id) openEmployeeDetail(emp)
                    return
                }
                if (job?.tag == "login_check") {
                    statusView.text = if (step == "probe") {
                        emp.name + " ka login nahi hai. Bada \"Sign-in karo\" dabao."
                    } else {
                        emp.name + " ka login check nahi hua: " +
                            obj.optString("message")
                    }
                    suppressDrainStatus = true
                    finishCurrent(emp, "")
                    if (::detailContainer.isInitialized &&
                        detailContainer.visibility == View.VISIBLE &&
                        selectedId == emp.id) openEmployeeDetail(emp)
                    return
                }
                if (activeTaskOpen && job != null && !job.probeOnly) {
                    taskFailCount++
                    currentJobCounted = true
                }
                if (job?.tag == "worker") {
                    workerReplies[emp.id] = "Nahi hua — " +
                        obj.optString("message")
                }
                finishCurrent(emp, emp.name + " — nahi hua\nWajah: " +
                    obj.optString("message") +
                    "\n\nAgla step: login ki dikkat ho to Team tab me " +
                    "employee khol kar sign-in karo, phir dobara bhejo.")
            }
        } catch (e: Exception) {
            if (job?.tag == "approval_check") {
                approvalStates[emp.id] = "check nahi hua — page khol kar dekho"
                refreshApprovalList()
                finishCurrent(emp, "")
                return
            }
            if (job != null && (job.tag.startsWith("profile_") ||
                    job.tag == "login_check")) {
                statusView.text = "Jawab samajh nahi aaya. Dobara try karo."
                suppressDrainStatus = true
                finishCurrent(emp, "")
                return
            }
            if (activeTaskOpen && job != null && !job.probeOnly) {
                taskFailCount++
                currentJobCounted = true
            }
            if (job?.tag == "worker") workerReplies[emp.id] = "Nahi hua — jawab samajh nahi aaya"
            finishCurrent(emp, emp.name + " — jawab samajh nahi aaya. Dobara bhejo.")
        }
    }


    // Gateway ke sachhe signal se haalat: choice widget, session/turn
    // status, final jawab. Pakka approval card ka signal gateway me
    // nahi hai, isliye text me saaf likha hai ki page par dikhega.
    // Jawab ke saath aayi files ki list. Preview app me nahi hai —
    // file Muse page par milegi, ye saaf likha jata hai.
    private fun filesTextFrom(obj: JSONObject): String {
        val arr = obj.optJSONArray("files") ?: return ""
        if (arr.length() == 0) return ""
        val sb = StringBuilder("Files aayi hain:\n")
        for (i in 0 until arr.length()) {
            val f = arr.optJSONObject(i) ?: continue
            val name = f.optString("name")
            val path = f.optString("path")
            val mime = f.optString("mime")
            val byteLen = f.optLong("byteLen", 0L)
            sb.append("- ")
            sb.append(if (name.isNotEmpty()) name else path)
            if (path.isNotEmpty() && path != name) sb.append(" (").append(path).append(")")
            if (mime.isNotEmpty()) sb.append(" • ").append(mime)
            if (byteLen > 0) sb.append(" • ").append(byteLen / 1024).append(" KB")
            sb.append("\n")
        }
        sb.append("Preview app me nahi dikhega. File dekhne ke liye " +
            "employee ka Muse page kholo (Team tab → employee → Open karo).")
        return sb.toString()
    }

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
            blockText.contains("nahi hua")) {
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
        if (finishedJob?.tag != "approval_check" && blockText.isNotEmpty()) {
            setBlock(emp.id, blockText)
        }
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
        employees.filter {
            it.id != master.id && it.status != STATUS_LOGIN_NAHI && !it.paused
        }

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
        if (master.paused) {
            statusView.text = "Master " + master.name + " ruka hua hai, " +
                "order nahi jayega. Team tab me uska page khol kar phir " +
                "chalu karo."
            return
        }
        if (master.status == STATUS_LOGIN_NAHI) {
            statusView.text = "Master " + master.name + " ka login nahi hai. " +
                "Team tab me uska page khol kar sign-in karo, phir order do."
            return
        }
        val workers = workersOf(master)
        if (workers.isEmpty()) {
            statusView.text = "Master ke alawa koi taiyaar worker nahi hai " +
                "(login hai aur ruka na ho). Dusra employee jod kar sign-in " +
                "karo, ya ruka worker chalu karo."
            return
        }
        masterOrder = order
        masterOrderType = selectedOrderType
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
        val typeLine = when (masterOrderType) {
            "Image" -> "ORDER TYPE: Image hai. Har task is prakar likho ki " +
                "worker asal image banakar file bheje, sirf text na de.\n\n"
            "Video" -> "ORDER TYPE: Video hai. Har task is prakar likho ki " +
                "worker asal video banakar file bheje, sirf text na de.\n\n"
            else -> "ORDER TYPE: Chat hai.\n\n"
        }
        val prompt = "Tum master (boss) ho. Neeche user ka bada order hai aur " +
            "tumhare workers ki list hai. Kaam ko workers me baanto.\n\n" +
            typeLine +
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
        addTask("Master order", master.name + " (Master)", order, master.id,
            masterOrderType)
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
        // Ruke worker bhi plan me dikh sakte hain; pakka karne par
        // woh skip honge aur ginati bata di jayegi.
        val workers = employees.filter {
            it.id != master.id && it.status != STATUS_LOGIN_NAHI
        }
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
            if (emp.paused) sb.append(" — RUKA HUA, pakka karne par skip hoga")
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
            "isliye koi kaam nahi baanta gaya.\n\n" +
            "Master ne ye bheja tha:\n\n" + rawReply +
            "\n\nChaho to \"Sabko wahi order bhejo\" dabao — wahi bada order " +
            "sab workers ko jayega aur final jawab master jodega. Ya order " +
            "badal kar dobara \"Master ko order do\" dabao."
        fallbackButton.visibility = View.VISIBLE
        planContainer.visibility = View.VISIBLE
        updateActiveTask("plan samajh nahi aaya — tumhare chunav ka intezaar", rawReply)
        statusView.text = "Plan samajh nahi aaya. Neeche wala button dabao ya dobara try karo."
    }

    private fun confirmPlan() {
        val plan = pendingPlan ?: run {
            statusView.text = "Pakka karne ke liye koi plan nahi hai."
            return
        }
        pendingPlan = null
        planContainer.visibility = View.GONE
        workerReplies.clear()
        val pausedInPlan = plan.count { employeeById(it.first)?.paused == true }
        val jobs = plan.mapNotNull { (empId, task) ->
            val emp = employeeById(empId)
            if (emp == null || emp.paused) null
            else makeJob(emp, task, tag = "worker", orderType = masterOrderType)
        }
        if (jobs.isEmpty()) {
            flowStage = "none"
            updateActiveTask("fail — plan ke sab worker ruke hue the",
                terminal = true)
            statusView.text = "Plan ke sab worker ruke hue hain, kaam nahi " +
                "gaya. Pehle unhe chalu karo, phir dobara order do."
            notifyUser("Kaam nahi gaya", "Plan ke sab worker ruke hue the.")
            return
        }
        flowStage = "working"
        statusView.text = "Plan pakka. Kaam baanta ja raha hai..." +
            if (pausedInPlan > 0) " (" + pausedInPlan +
                " ruka worker skip ho gaya)" else ""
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
        notifyUser("Kaam ruka", "Plan radd ho gaya, koi kaam nahi bheja gaya.")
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
        val pausedWorkers = employees.count {
            it.id != master.id && it.paused && it.status != STATUS_LOGIN_NAHI
        }
        statusView.text = "Wahi order sab workers ko bheja ja raha hai..." +
            if (pausedWorkers > 0) " (" + pausedWorkers +
                " ruka worker skip ho gaya)" else ""
        val jobs = workers.map { makeJob(it, masterOrder, tag = "worker",
            attachFile = true, orderType = masterOrderType) }
        updateActiveTask("chal raha hai — wahi order sab workers ko gaya")
        if (enqueue(jobs)) {
            clearPendingFile()
        } else {
            flowStage = "none"
            updateActiveTask("fail — kaam nahi gaya", terminal = true)
        }
    }

    private fun sendFinalToMaster() {
        val masterCheck = employeeById(masterId)
        if (masterCheck != null && masterCheck.paused) {
            flowStage = "none"
            updateActiveTask("ruka — master ruka hua hai",
                workerReplies.entries.joinToString("\n\n") { (id, reply) ->
                    (employeeById(id)?.name ?: "Worker") + " ka jawab:\n" + reply
                }, terminal = true)
            statusView.text = "Master " + masterCheck.name + " ruka hua hai, " +
                "final jawab nahi juda. Worker jawab neeche hai."
            notifyUser("Kaam ruka", "Master ruka hua hai, final jawab nahi juda.")
            return
        }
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
        if (batchRunning && flowStage == "none") {
            onBatchOrderDone()
            return
        }
        when (flowStage) {
            "planning" -> {
                flowStage = "none"
                val master = employeeById(masterId)
                if (stopRequested) {
                    updateActiveTask("ruka — tumne roka", terminal = true)
                    statusView.text = "Rok diya gaya. Plan aage nahi badhega."
                    notifyUser("Kaam ruka", "Master ka plan rok diya gaya.")
                    return
                }
                if (master == null) {
                    updateActiveTask("fail — master nahi mila", terminal = true)
                    statusView.text = "Master nahi mila. Dobara try karo."
                    notifyUser("Kaam fail", "Master nahi mila.")
                    return
                }
                if (!lastOutcomeOk) {
                    updateActiveTask("fail — master se plan nahi aaya", terminal = true)
                    statusView.text = "Master se plan nahi aaya. Upar wali wajah " +
                        "dekho, sign-in/internet theek karke dobara \"Master ko order do\" dabao."
                    notifyUser("Kaam fail", "Master se plan nahi aaya.")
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
                    notifyUser("Kaam ruka", "Worker wala kaam rok diya gaya.")
                    return
                }
                if (workerReplies.isEmpty()) {
                    flowStage = "none"
                    updateActiveTask("fail — koi worker jawab nahi aaya", terminal = true)
                    statusView.text = "Koi worker jawab nahi aaya. Dobara try karo."
                    notifyUser("Kaam fail", "Koi worker jawab nahi aaya.")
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
                    notifyUser("Kaam ruka", "Final jawab judne se pehle rok diya gaya.")
                    return
                }
                if (lastOutcomeOk) {
                    finalReplyText = lastOutcomeReply
                    val filesNote = tasks.firstOrNull { it.id == activeTaskId }
                        ?.filesText ?: ""
                    updateActiveTask(
                        if (taskFailCount > 0) "pura — kuch hissa fail hua" else "pura",
                        lastOutcomeReply, terminal = true)
                    finalBlock = "MASTER KA FINAL JAWAB:\n\n" + lastOutcomeReply +
                        if (filesNote.isEmpty()) "" else "\n\n" + filesNote
                    renderResults()
                    statusView.text = "Ho gaya! Final jawab sabse upar hai, " +
                        "neeche har worker ka jawab naam ke saath hai."
                    notifyUser("Kaam pura ho gaya",
                        "Master ka final jawab taiyaar hai. App me Kaam tab dekho.")
                } else {
                    finalBlock = "MASTER KA FINAL JAWAB nahi juda (master se " +
                        "jawab nahi aaya). Neeche har worker ka jawab hai — " +
                        "\"Jawab copy\" se sab copy kar lo."
                    renderResults()
                    updateActiveTask("fail — final jawab nahi juda",
                        workerReplies.entries.joinToString("\n\n") { (id, reply) ->
                            (employeeById(id)?.name ?: "Worker") + " ka jawab:\n" + reply
                        }, terminal = true)
                    statusView.text = "Final jawab nahi juda, par worker jawab neeche hai."
                    notifyUser("Kaam fail", "Final jawab nahi juda, worker jawab app me hai.")
                }
            }
            else -> {
                val activeKind = tasks.firstOrNull { it.id == activeTaskId }?.kind
                if (activeTaskOpen && (activeKind == "Direct order" ||
                        activeKind == "Sabko order" || activeKind == "Follow-up")) {
                    val finalText = resultBlocks.values.joinToString("\n\n———\n\n")
                    when {
                        stopRequested -> {
                            updateActiveTask("ruka — tumne roka",
                                finalText, terminal = true)
                            notifyUser("Kaam ruka", "Order rok diya gaya.")
                        }
                        taskOkCount > 0 && taskFailCount > 0 -> {
                            updateActiveTask("pura — kuch hissa fail hua",
                                finalText, terminal = true)
                            notifyUser("Kaam pura, kuch fail",
                                "Kuch jawab aaye, kuch nahi. App me dekho.")
                        }
                        taskOkCount > 0 -> {
                            updateActiveTask("pura", finalText, terminal = true)
                            notifyUser("Kaam pura ho gaya",
                                "Jawab taiyaar hai. App me Kaam tab dekho.")
                        }
                        else -> {
                            updateActiveTask("fail", finalText, terminal = true)
                            notifyUser("Kaam fail",
                                "Jawab nahi aaya. App me wajah dekho.")
                        }
                    }
                }
                if (suppressDrainStatus) {
                    suppressDrainStatus = false
                } else {
                    statusView.text = if (stopRequested) {
                        "Rok diya gaya. Jo jawab aa chuka hai woh neeche hai."
                    } else {
                        "Sab ho gaya. Jawab neeche hai."
                    }
                }
            }
        }
        refreshSetupGuide()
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


    // ---------- Batch ----------

    private fun batchLinesRaw(): List<String> =
        batchInput.text.toString().split("\n")

    // Sahi/galat ginati: khaali line galat, 2000 akshar se lambi galat,
    // 100 se zyada sahi order bhi galat (limit).
    private fun checkBatchList(showOnly: Boolean): Pair<List<String>, Int> {
        val valid = mutableListOf<String>()
        var invalid = 0
        var emptyCount = 0
        var longCount = 0
        var overCount = 0
        for (raw in batchLinesRaw()) {
            val line = raw.trim()
            when {
                line.isEmpty() -> { invalid++; emptyCount++ }
                line.length > 2000 -> { invalid++; longCount++ }
                valid.size >= 100 -> { invalid++; overCount++ }
                else -> valid.add(line)
            }
        }
        if (::batchCheckLabel.isInitialized) {
            batchCheckLabel.text = "List check: " + valid.size + " sahi order, " +
                invalid + " galat line" +
                if (invalid > 0) " (khaali " + emptyCount + ", bahut lambi " +
                    longCount + ", 100 se zyada " + overCount + ")" else "" +
                ". Zyada se zyada 100 order chalenge."
        }
        if (showOnly) {
            statusView.text = if (valid.isEmpty()) {
                "Koi sahi order nahi hai. Har line me ek order likho."
            } else {
                valid.size.toString() + " sahi order taiyaar hain. " +
                    "\"Batch shuru karo\" dabao."
            }
        }
        return valid to invalid
    }

    private fun pickBatchFile() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                    "text/plain", "text/csv", "text/*"))
            }
            startActivityForResult(intent, REQ_PICK_BATCH)
        } catch (e: Exception) {
            statusView.text = "File chunne wala page nahi khula. Dobara try karo."
        }
    }

    private fun readBatchFile(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(512 * 1024 + 1)
                var total = 0
                while (total < buffer.size) {
                    val read = input.read(buffer, total, buffer.size - total)
                    if (read < 0) break
                    total += read
                }
                buffer.copyOf(total)
            } ?: throw Exception("file nahi khuli")
            if (bytes.size > 512 * 1024) {
                statusView.text = "List wali file bahut badi hai. Chhoti file chuno."
                return
            }
            var text = String(bytes, Charsets.UTF_8)
            // CSV ho to har line jaisi hai waisi ek order mani jayegi.
            if (text.startsWith("\uFEFF")) text = text.substring(1)
            batchInput.setText(text)
            checkBatchList(showOnly = false)
            statusView.text = "List dabbe me aa gayi. Check karke " +
                "\"Batch shuru karo\" dabao."
        } catch (e: Exception) {
            statusView.text = "List wali file nahi padhi gayi. Dusri file chuno."
        }
    }

    private fun startBatch() {
        if (batchRunning) {
            statusView.text = "Ek batch pehle se chal raha hai. Pehle woh " +
                "pura ya band karo."
            return
        }
        if (busy || updateDownloading) {
            statusView.text = "Kaam chal raha hai, pehle woh pura hone do."
            return
        }
        val (valid, invalid) = checkBatchList(showOnly = false)
        if (valid.isEmpty()) {
            statusView.text = "Koi sahi order nahi hai. Har line me ek order likho."
            return
        }
        if (invalid > 0) {
            AlertDialog.Builder(this)
                .setTitle("Galat line chhod dein?")
                .setMessage(invalid.toString() + " galat line chhod kar " +
                    valid.size + " sahi order chalau?")
                .setPositiveButton("Haan, chalao") { _, _ -> beginBatch(valid) }
                .setNegativeButton("Nahi, theek karta hu", null)
                .show()
            return
        }
        beginBatch(valid)
    }

    private fun beginBatch(lines: List<String>) {
        if (batchRunning || busy) return
        batchLines = lines.toMutableList()
        batchIndex = 0
        batchDoneCount = 0
        batchOkCount = 0
        batchSkippedPaused = 0
        batchFailedLines.clear()
        batchRunning = true
        batchPaused = false
        stopRequested = false
        refreshBatchUi()
        statusView.text = "Batch shuru: kul " + batchLines.size + " order."
        runNextBatchOrder()
    }

    private fun runNextBatchOrder() {
        if (!batchRunning) return
        if (batchPaused) {
            refreshBatchUi()
            statusView.text = "Batch ruka hai (pause). " + batchDoneCount +
                "/" + batchLines.size + " hue. \"Batch phir chalao\" dabao."
            return
        }
        if (batchIndex >= batchLines.size) {
            finishBatch(stopped = false)
            return
        }
        val order = batchLines[batchIndex]
        val targets: List<Employee>
        val targetName: String
        val empIdForTask: String
        when (batchTarget) {
            "master" -> {
                val master = employeeById(masterId)
                if (master == null || master.paused ||
                    master.status == STATUS_LOGIN_NAHI) {
                    if (master != null && master.paused) batchSkippedPaused++
                    failBatchOrderWithoutSending(order,
                        if (master == null) "Master nahi chuna hai"
                        else if (master.paused) "Master ruka hua hai"
                        else "Master ka login nahi hai")
                    return
                }
                targets = listOf(master)
                targetName = master.name + " (Master, seedha)"
                empIdForTask = master.id
            }
            "all" -> {
                targets = employees.filter {
                    it.status != STATUS_LOGIN_NAHI && !it.paused
                }
                batchSkippedPaused += employees.count {
                    it.paused && it.status != STATUS_LOGIN_NAHI
                }
                if (targets.isEmpty()) {
                    failBatchOrderWithoutSending(order,
                        "Koi taiyaar employee nahi hai")
                    return
                }
                targetName = targets.joinToString(", ") { it.name }
                empIdForTask = ""
            }
            else -> {
                val emp = selected()
                if (emp == null || emp.paused ||
                    emp.status == STATUS_LOGIN_NAHI) {
                    if (emp != null && emp.paused) batchSkippedPaused++
                    failBatchOrderWithoutSending(order,
                        if (emp == null) "Employee nahi chuna hai"
                        else if (emp.paused) emp.name + " ruka hua hai"
                        else emp.name + " ka login nahi hai")
                    return
                }
                targets = listOf(emp)
                targetName = emp.name
                empIdForTask = emp.id
            }
        }
        addTask("Batch order", targetName, order, empIdForTask, selectedOrderType)
        refreshBatchUi()
        val jobs = targets.map {
            makeJob(it, order, tag = "batch", orderType = selectedOrderType)
        }
        if (!enqueue(jobs)) {
            updateActiveTask("fail — shuru nahi hua", terminal = true)
            batchFailedLines.add(order)
            batchDoneCount++
            batchIndex++
            refreshBatchUi()
            handler.post { runNextBatchOrder() }
        }
    }

    private fun failBatchOrderWithoutSending(order: String, why: String) {
        addTask("Batch order", "—", order, "", selectedOrderType)
        updateActiveTask("fail — " + why, why + ". Order nahi gaya.",
            terminal = true)
        batchFailedLines.add(order)
        batchDoneCount++
        batchIndex++
        refreshBatchUi()
        handler.post { runNextBatchOrder() }
    }

    private fun onBatchOrderDone() {
        val finalText = resultBlocks.values.joinToString("\n\n———\n\n")
        val order = if (batchIndex < batchLines.size) batchLines[batchIndex] else ""
        when {
            stopRequested -> {
                updateActiveTask("ruka — tumne roka", finalText, terminal = true)
                batchDoneCount++
                batchIndex++
                finishBatch(stopped = true)
                return
            }
            taskOkCount > 0 && taskFailCount > 0 -> {
                updateActiveTask("pura — kuch hissa fail hua", finalText,
                    terminal = true)
                batchOkCount++
                if (order.isNotEmpty()) batchFailedLines.add(order)
            }
            taskOkCount > 0 -> {
                updateActiveTask("pura", finalText, terminal = true)
                batchOkCount++
            }
            else -> {
                updateActiveTask("fail", finalText, terminal = true)
                if (order.isNotEmpty()) batchFailedLines.add(order)
            }
        }
        batchDoneCount++
        batchIndex++
        refreshBatchUi()
        if (batchPaused) {
            statusView.text = "Batch ruka hai (pause). " + batchDoneCount +
                "/" + batchLines.size + " hue. \"Batch phir chalao\" dabao."
            refreshBatchUi()
            return
        }
        handler.post { runNextBatchOrder() }
    }

    private fun finishBatch(stopped: Boolean) {
        batchRunning = false
        batchPaused = false
        val total = batchLines.size
        val failCount = batchFailedLines.size
        statusView.text = if (stopped) {
            "Batch band ho gaya. " + batchDoneCount + "/" + total +
                " order hue, " + failCount + " fail, " +
                batchSkippedPaused + " ruke employee skip hue."
        } else {
            "Batch pura ho gaya: " + batchOkCount + "/" + total +
                " sahi, " + failCount + " fail, " +
                batchSkippedPaused + " ruke employee skip hue."
        }
        notifyUser(
            if (stopped) "Batch ruka" else "Batch pura ho gaya",
            batchOkCount.toString() + "/" + total + " sahi, " +
                failCount + " fail.")
        refreshBatchUi()
    }

    private fun toggleBatchPause() {
        if (!batchRunning) {
            statusView.text = "Batch chalu nahi hai."
            return
        }
        batchPaused = !batchPaused
        refreshBatchUi()
        if (batchPaused) {
            statusView.text = "Batch ruk jayega — chal raha order pura hoga, " +
                "baaki line me ruk jayenge."
        } else {
            statusView.text = "Batch phir chal raha hai."
            if (!busy) runNextBatchOrder()
        }
    }

    private fun stopBatchFromUi() {
        if (!batchRunning && !busy) {
            statusView.text = "Batch chalu nahi hai."
            return
        }
        stopFlow()
    }

    private fun retryFailedBatch() {
        if (batchRunning || busy) {
            statusView.text = "Kaam chal raha hai, pehle woh pura hone do."
            return
        }
        if (batchFailedLines.isEmpty()) {
            statusView.text = "Fail wala koi order nahi hai."
            return
        }
        val lines = batchFailedLines.toList()
        batchInput.setText(lines.joinToString("\n"))
        beginBatch(lines)
    }

    private fun refreshBatchUi() {
        if (!::batchLabel.isInitialized) return
        batchLabel.text = when {
            batchRunning && batchPaused ->
                "Batch ruka hai (pause): " + batchDoneCount + "/" +
                    batchLines.size + " hue. Type: " + selectedOrderType
            batchRunning ->
                "Batch chal raha hai: " + batchDoneCount + "/" +
                    batchLines.size + " hue. Type: " + selectedOrderType
            batchLines.isNotEmpty() ->
                "Pichhla batch: " + batchDoneCount + "/" + batchLines.size +
                    " hue, " + batchOkCount + " sahi."
            else -> "Batch abhi chalu nahi hai. Type: " + selectedOrderType +
                " (Order hisse se badlo)"
        }
        if (::batchPauseButton.isInitialized) {
            batchPauseButton.text =
                if (batchPaused) "Batch phir chalao" else "Batch roko (pause)"
            batchPauseButton.isEnabled = batchRunning
            batchPauseButton.alpha = if (batchRunning) 1f else 0.45f
        }
        if (::batchFailedLabel.isInitialized) {
            batchFailedLabel.text = if (batchFailedLines.isEmpty()) ""
                else "Fail wale order (" + batchFailedLines.size + "):\n" +
                    batchFailedLines.joinToString("\n") { "• " + it.take(80) }
        }
        if (::batchRetryButton.isInitialized) {
            batchRetryButton.visibility =
                if (!batchRunning && batchFailedLines.isNotEmpty()) View.VISIBLE
                else View.GONE
        }
    }

    // ---------- Muse profile file (asal) ----------

    private fun profileEmployeeOrError(): Employee? {
        val emp = selected() ?: run {
            statusView.text = "Pehle employee chuno."
            return null
        }
        if (busy || updateDownloading) {
            statusView.text = "Kaam chal raha hai, pehle woh pura hone do."
            return null
        }
        if (emp.status == STATUS_LOGIN_NAHI) {
            val msg = emp.name + " ka login nahi hai. Pehle sign-in karo, " +
                "phir profile file padho/save karo."
            statusView.text = msg
            if (::detailProfileStatus.isInitialized) detailProfileStatus.text = msg
            return null
        }
        return emp
    }

    private fun profileRead() {
        val emp = profileEmployeeOrError() ?: return
        detailProfileStatus.text = detailProfilePath + " Muse se padh raha hu..."
        enqueue(listOf(Job(emp.id, "", probeOnly = false, tag = "profile_read",
            profilePath = detailProfilePath)))
    }

    private fun profileWrite() {
        val emp = profileEmployeeOrError() ?: return
        val content = detailProfileInput.text.toString()
        if (content.toByteArray(Charsets.UTF_8).size > 200 * 1024) {
            val msg = "Text bahut bada hai (200 KB se zyada). Chhota karke save karo."
            statusView.text = msg
            detailProfileStatus.text = msg
            return
        }
        detailProfileStatus.text = detailProfilePath + " Muse par save ho raha hai..."
        enqueue(listOf(Job(emp.id, "", probeOnly = false, tag = "profile_write",
            profilePath = detailProfilePath, profileContent = content)))
    }

    private fun profileListSkills() {
        val emp = profileEmployeeOrError() ?: return
        detailProfileStatus.text = "Skills list Muse se la raha hu..."
        enqueue(listOf(Job(emp.id, "", probeOnly = false, tag = "profile_list",
            profilePath = "workspace/custom-skills")))
    }

    private fun skillPathOrError(): String? {
        val name = detailSkillInput.text.toString().trim()
        val ok = name.isNotEmpty() && name != "." && name != ".." &&
            name.all { it.isLetterOrDigit() || it == '_' || it == '.' || it == '-' }
        if (!ok) {
            val msg = "Skill ka sahi naam likho (akshar, number, _ . -), jese my-skill."
            statusView.text = msg
            detailProfileStatus.text = msg
            return null
        }
        return "workspace/custom-skills/" + name + "/SKILL.md"
    }

    private fun skillRead() {
        val emp = profileEmployeeOrError() ?: return
        val path = skillPathOrError() ?: return
        detailProfilePath = path
        refreshProfilePathLabel()
        detailProfileStatus.text = path + " Muse se padh raha hu..."
        enqueue(listOf(Job(emp.id, "", probeOnly = false, tag = "profile_read",
            profilePath = path)))
    }

    private fun skillWrite() {
        val emp = profileEmployeeOrError() ?: return
        val path = skillPathOrError() ?: return
        detailProfilePath = path
        refreshProfilePathLabel()
        profileWrite()
    }

    private fun handleProfileResult(emp: Employee, obj: JSONObject) {
        val mode = obj.optString("profileMode")
        val path = obj.optString("path")
        when (mode) {
            "profile_read" -> {
                val content = obj.optString("content")
                if (::detailProfileInput.isInitialized) {
                    detailProfileInput.setText(content)
                }
                val msg = path + " padh liya (" +
                    content.toByteArray(Charsets.UTF_8).size + " byte). " +
                    "Badal kar \"Muse par save karo\" dabao."
                detailProfileStatus.text = msg
                statusView.text = emp.name + " ki " + path + " padh li."
            }
            "profile_write" -> {
                val verified = obj.optBoolean("verified")
                val msg = if (verified) {
                    path + " Muse par save ho gaya aur wapas padh kar " +
                        "pakka bhi kar liya ✓"
                } else {
                    path + " save bheja, par wapas padh kar pakka nahi hua. " +
                        "\"Muse se padho\" dabakar dekho."
                }
                detailProfileStatus.text = msg
                statusView.text = msg
            }
            "profile_list" -> {
                val names = mutableListOf<String>()
                val arr = obj.optJSONArray("entries")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val name = arr.optString(i)
                        if (name.isNotEmpty()) names.add(name)
                    }
                }
                if (::detailSkillsContainer.isInitialized) {
                    detailSkillsContainer.removeAllViews()
                    if (names.isEmpty()) {
                        detailSkillsContainer.addView(label(
                            "Koi skill nahi mili. Neeche naam likh kar nayi " +
                                "skill save kar sakte ho."))
                    }
                    for (name in names) {
                        val b = button(name, track = false) {
                            detailSkillInput.setText(name)
                            detailProfileStatus.text = name +
                                " chuna. \"Skill padho\" dabao."
                        }
                        b.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                        b.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                        val blp = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT)
                        blp.topMargin = dp(6)
                        detailSkillsContainer.addView(b, blp)
                    }
                }
                val msg = "Skills list aa gayi: " + names.size + " skill."
                detailProfileStatus.text = msg
                statusView.text = emp.name + " ki " + msg
            }
        }
    }

    // ---------- Backup ZIP ----------

    private fun backupJsonFor(emp: Employee): JSONObject {
        val history = JSONArray()
        for (task in tasks.filter { taskMatchesEmployee(it, emp) }) {
            history.put(JSONObject().apply {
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
                put("orderType", task.orderType)
                put("favorite", task.favorite)
                put("filesText", task.filesText)
            })
        }
        return JSONObject().apply {
            put("app", "Muse Team")
            put("backupVersion", 1)
            put("employee", JSONObject().apply {
                put("name", emp.name)
                put("handle", emp.handle)
                put("role", emp.role)
                put("note", emp.note)
                put("paused", emp.paused)
            })
            put("history", history)
        }
    }

    private fun startBackupSave() {
        val emp = selected() ?: run {
            statusView.text = "Pehle employee chuno."
            return
        }
        try {
            val jsonText = backupJsonFor(emp).toString(2)
            val baos = ByteArrayOutputStream()
            ZipOutputStream(baos).use { zip ->
                zip.putNextEntry(ZipEntry("backup.json"))
                zip.write(jsonText.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("README.txt"))
                zip.write(("Muse Team backup: " + emp.name + "\n" +
                    "Isme login, password ya sign-in nahi hai.\n" +
                    "Wapas lane par naya employee bane to sign-in dobara " +
                    "karna hoga.\n").toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            pendingBackupBytes = baos.toByteArray()
            val safeName = emp.name.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/zip"
                putExtra(Intent.EXTRA_TITLE, safeName + "-backup.zip")
            }
            startActivityForResult(intent, REQ_SAVE_BACKUP)
        } catch (e: Exception) {
            statusView.text = "Backup nahi bana. Dobara try karo."
        }
    }

    private fun pickBackupFile() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                    "application/zip", "application/json", "text/plain"))
            }
            startActivityForResult(intent, REQ_PICK_BACKUP)
        } catch (e: Exception) {
            statusView.text = "File chunne wala page nahi khula. Dobara try karo."
        }
    }

    private fun readBackupFile(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(5 * 1024 * 1024 + 1)
                var total = 0
                while (total < buffer.size) {
                    val read = input.read(buffer, total, buffer.size - total)
                    if (read < 0) break
                    total += read
                }
                buffer.copyOf(total)
            } ?: throw Exception("file nahi khuli")
            if (bytes.size > 5 * 1024 * 1024) {
                statusView.text = "Backup file bahut badi hai."
                return
            }
            var jsonText: String? = null
            if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() &&
                bytes[1] == 'K'.code.toByte()) {
                ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (entry.name.endsWith(".json")) {
                            jsonText = String(zip.readBytes(), Charsets.UTF_8)
                            break
                        }
                        entry = zip.nextEntry
                    }
                }
            } else {
                jsonText = String(bytes, Charsets.UTF_8)
            }
            val text = jsonText
            if (text == null) {
                statusView.text = "Backup me data nahi mila. Sahi ZIP/JSON chuno."
                return
            }
            val obj = JSONObject(text)
            val empObj = obj.optJSONObject("employee")
            val name = empObj?.optString("name")?.trim() ?: ""
            if (empObj == null || name.isEmpty()) {
                statusView.text = "Ye sahi backup file nahi lagti."
                return
            }
            val existing = employees.firstOrNull {
                it.name.equals(name, ignoreCase = true)
            }
            if (existing != null) {
                AlertDialog.Builder(this)
                    .setTitle(name + " pehle se hai")
                    .setMessage("Backup wala data kya karu? Purane par likhne " +
                        "se uska handle/role/note badal jayega aur purane kaam " +
                        "jud jayenge. Login waisa hi rahega.")
                    .setPositiveButton("Purane par likho") { _, _ ->
                        applyBackup(obj, existing, newName = null)
                    }
                    .setNegativeButton("Naya naam se jodo") { _, _ ->
                        var candidate = name + " (backup)"
                        var n = 2
                        while (employees.any {
                                it.name.equals(candidate, ignoreCase = true)
                            }) {
                            candidate = name + " (backup " + n + ")"
                            n++
                        }
                        applyBackup(obj, null, newName = candidate)
                    }
                    .setNeutralButton("Radd karo", null)
                    .show()
            } else {
                applyBackup(obj, null, newName = name)
            }
        } catch (e: Exception) {
            statusView.text = "Backup nahi padha gaya. Sahi ZIP/JSON file chuno."
        }
    }

    private fun applyBackup(obj: JSONObject, existing: Employee?, newName: String?) {
        val empObj = obj.optJSONObject("employee") ?: return
        val emp: Employee
        if (existing != null) {
            emp = existing
        } else {
            emp = createEmployee(newName ?: empObj.optString("name")) ?: return
            employees.add(emp)
        }
        emp.handle = empObj.optString("handle", emp.handle)
        emp.role = empObj.optString("role", emp.role)
        emp.note = empObj.optString("note", emp.note)
        emp.paused = empObj.optBoolean("paused", emp.paused)
        // Handle duplicate ho jaye to khali kar do, galat pehchan na bane.
        if (emp.handle.isNotEmpty() && employees.any {
                it.id != emp.id && it.handle.equals(emp.handle, ignoreCase = true)
            }) {
            emp.handle = ""
        }
        val history = obj.optJSONArray("history")
        var added = 0
        if (history != null) {
            for (i in 0 until history.length()) {
                val o = history.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (id.isNotEmpty() && tasks.any { it.id == id }) continue
                val choices = mutableListOf<String>()
                val ca = o.optJSONArray("choices")
                if (ca != null) {
                    for (j in 0 until ca.length()) {
                        val v = ca.optString(j)
                        if (v.isNotEmpty()) choices.add(v)
                    }
                }
                tasks.add(TaskRecord(
                    id = if (id.isEmpty()) UUID.randomUUID().toString() else id,
                    timeMs = o.optLong("time", 0L),
                    kind = o.optString("kind", ""),
                    target = o.optString("target", ""),
                    order = o.optString("order", ""),
                    status = o.optString("status", ""),
                    finalText = o.optString("final", ""),
                    empId = emp.id,
                    choices = choices,
                    code = o.optString("code", ""),
                    orderType = o.optString("orderType", "Chat"),
                    favorite = o.optBoolean("favorite", false),
                    filesText = o.optString("filesText", "")))
                added++
            }
        }
        tasks.sortByDescending { it.timeMs }
        while (tasks.size > 200) tasks.removeAt(tasks.size - 1)
        selectedId = emp.id
        saveEmployees()
        saveTasks()
        refreshList()
        refreshApprovalList()
        refreshHistory()
        openEmployeeDetail(emp)
        statusView.text = if (existing != null) {
            emp.name + " par backup lag gaya. " + added +
                " purane kaam jude. Login waisa hi hai."
        } else {
            emp.name + " backup se jud gaya. " + added +
                " purane kaam jude. Ab uska sign-in dobara karna hoga — " +
                "bada \"Sign-in karo\" dabao."
        }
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
            fileLabel.text = "File: koi file nahi judi hai. (2 MB tak jud sakti hai)"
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
                putExtra(Intent.EXTRA_SUBJECT, "Muse Team final jawab")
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
            REQ_PICK_BATCH -> readBatchFile(uri)
            REQ_PICK_BACKUP -> readBackupFile(uri)
            REQ_SAVE_BACKUP -> {
                try {
                    val data = pendingBackupBytes
                        ?: throw Exception("backup taiyaar nahi hai")
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(data)
                    } ?: throw Exception("file nahi khuli")
                    pendingBackupBytes = null
                    statusView.text = "Backup ZIP save ho gaya. Isme login " +
                        "ya password nahi hai."
                } catch (e: Exception) {
                    statusView.text = "Backup save nahi hua. Dobara try karo."
                }
            }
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
                statusView.text = "File bahut badi hai. 2 MB se chhoti file chuno."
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
                .setTitle("Muse Team update")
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
        private const val REQ_PICK_BATCH = 4103
        private const val REQ_SAVE_BACKUP = 4104
        private const val REQ_PICK_BACKUP = 4105
        private const val REQ_NOTIF = 4106
        private const val KEY_NOTIF_ON = "notif_on"
        private const val KEY_NOTIF_ASKED = "notif_asked"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val NOTIF_CHANNEL = "kaam_khabar"
        private const val MAX_FILE_BYTES = 2 * 1024 * 1024
        private const val STATUS_UNKNOWN = "unknown"
        private const val STATUS_LOGIN_HAI = "login_hai"
        private const val STATUS_LOGIN_NAHI = "login_nahi"
        private const val MUSE_HOME = "https://muse.ai/"
        private const val GATEWAY_PAGE = "https://muse.ai/robots.txt"
        private const val VERSION_JSON_URL =
            "https://raw.githubusercontent.com/indianequipments092-commits/" +
                "muse4ai_for_mobile/main/mobile/version.json"


        private const val GUIDE_TEXT =
            "TEAM TAB\n" +
            "Employee matlab ek Muse account. Card tap karo to uska page " +
            "khulega. Login hai to \"Open karo\" button aayega, login nahi " +
            "to bada \"Sign-in karo\" aayega.\n\n" +
            "KAAM TAB — ORDER\n" +
            "Order likho, type chuno (Chat/Image/Video), \"Master ko order " +
            "do\" dabao. Master plan banayega, tum pakka karo, phir final " +
            "jawab sabse upar aayega. Ek employee ko ya sabko bhi bhej " +
            "sakte ho. File jodna \"Aur option\" me hai (2 MB tak).\n\n" +
            "KAAM TAB — BATCH\n" +
            "Bahut saare order ek list me do, har line me ek order, zyada " +
            "se zyada 100. List check karo, kis ko jayein chuno, shuru " +
            "karo. Beech me pause aur band bhi hota hai. Fail wale phir " +
            "chala sakte ho.\n\n" +
            "KAAM TAB — LIBRARY\n" +
            "Purane sab kaam yaha hain. Khojo, type se chhano, star lagao " +
            "(star wale upar), tap karke final jawab dekho, follow-up do " +
            "ya wahi kaam phir chalao.\n\n" +
            "APPROVAL TAB\n" +
            "Koi kaam Allow par ruka ho to yaha dikhega. Page khol kar " +
            "Allow tum khud dabaaoge — app khud Allow nahi kar sakta.\n\n" +
            "EMPLOYEE PAGE\n" +
            "Pehchan hisse me role, handle (@naam) aur note hai. Muse " +
            "profile file hisse me asal Identity/Soul/Memory aur Skills " +
            "padh-badal sakte ho. Backup hisse me ZIP backup banta hai " +
            "aur wapas aata hai — login/password backup me kabhi nahi " +
            "jata. Khatra hisse me employee roko (pause) ya hatao hai. " +
            "Ruka employee ko order nahi jata.\n\n" +
            "IMAGE/VIDEO FILE\n" +
            "Image/Video order par file banti hai. File ka naam jawab me " +
            "dikhega; preview app me nahi hai, file employee ke Muse " +
            "page par milegi (Open karo).\n\n" +
            "NOTIFICATION\n" +
            "Kaam pura, fail, ruka ya approval ruka lage to khabar aati " +
            "hai. Settings me band/chalu kar sakte ho.\n\n" +
            "GINATI\n" +
            "Employee page par aaj ke kaam ginati app ki hai, Muse ka " +
            "quota nahi."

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
              var profilePath = %PROFILE_PATH%;
              var profileContent = %PROFILE_CONTENT%;
              function send(o) { AndroidBridge.onResult(JSON.stringify(o)); }
              function progress(m) { AndroidBridge.onProgress(m); }
              function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
              function turnFiles(turn) {
                var out = [];
                var files = (turn && turn.files) || [];
                for (var i = 0; i < files.length; i++) {
                  var f = files[i] || {};
                  out.push({
                    path: String(f.path || ''),
                    mime: String(f.mime || ''),
                    byteLen: Number(f.byteLen || 0),
                    name: String(f.name || '')
                  });
                }
                return out;
              }
              function bytesToText(bytes) {
                return new TextDecoder('utf-8').decode(new Uint8Array(bytes));
              }
              function textToB64(text) {
                var bytes = new TextEncoder().encode(text);
                var bin = '';
                for (var i = 0; i < bytes.length; i += 0x8000) {
                  bin += String.fromCharCode.apply(
                    null, bytes.subarray(i, i + 0x8000));
                }
                return { b64: btoa(bin), byteLen: bytes.length };
              }
              async function readProfileFile(path) {
                var maxBytes = 200 * 1024;
                var start = await window.__msg.pfsReadStart(path, maxBytes, 30000);
                if (!start || !start.fid) {
                  var st = start ? start.status : null;
                  if (st === 404) {
                    throw new Error('file nahi mili: ' + path +
                      ' (shayad abhi bani nahi hai)');
                  }
                  throw new Error('file nahi khuli: ' + path +
                    (st ? ' (status ' + st + ')' : ''));
                }
                if (start.length && start.length > maxBytes) {
                  try { window.__msg.fileDone(start.fid); } catch (e) {}
                  throw new Error('file bahut badi hai (200 KB se zyada): ' + path);
                }
                var bytes = [];
                for (var i = 0; i < 50; i++) {
                  var piece = await window.__msg.fileNext(start.fid, 30000);
                  if (piece && piece.b64) {
                    var bin = atob(piece.b64);
                    for (var j = 0; j < bin.length; j++) {
                      bytes.push(bin.charCodeAt(j));
                    }
                    if (bytes.length > maxBytes) {
                      try { window.__msg.fileDone(start.fid); } catch (e) {}
                      throw new Error('file bahut badi hai (200 KB se zyada): ' + path);
                    }
                  }
                  if (!piece || piece.done) break;
                  if (piece.reset) {
                    throw new Error('file padhte time ruk gayi: ' + path);
                  }
                }
                try { window.__msg.fileDone(start.fid); } catch (e) {}
                return bytesToText(bytes);
              }
              (async function () {
                try {
                  if (!window.__msg) {
                    send({ ok: false, step: 'inject', message: 'Muse se judne wala hissa load nahi hua' });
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
                  if (mode === 'profile_read') {
                    progress('Profile file padh raha hu...');
                    var content = await readProfileFile(profilePath);
                    send({ ok: true, profile: true, profileMode: 'profile_read',
                           path: profilePath, content: content });
                    return;
                  }
                  if (mode === 'profile_write') {
                    progress('Profile file save ho rahi hai...');
                    var enc = textToB64(profileContent);
                    if (enc.byteLen > 200 * 1024) {
                      send({ ok: false, step: 'profile',
                             message: 'text bahut bada hai (200 KB se zyada)' });
                      return;
                    }
                    var makeParent = profilePath.indexOf('workspace/custom-skills/') === 0;
                    var wr = await window.__msg.pfs('write', {
                      path: profilePath, b64: enc.b64,
                      append: false, makeParent: makeParent
                    });
                    if (!wr || !wr.ok) {
                      send({ ok: false, step: 'profile',
                             message: 'save nahi hua: ' +
                               ((wr && wr.message) || (wr && wr.code) || 'wajah nahi mili') });
                      return;
                    }
                    var verified = false;
                    try {
                      var back = await readProfileFile(profilePath);
                      verified = (back === profileContent);
                    } catch (e) { verified = false; }
                    send({ ok: true, profile: true, profileMode: 'profile_write',
                           path: profilePath, verified: verified });
                    return;
                  }
                  if (mode === 'profile_list') {
                    progress('Skills list la raha hu...');
                    var lr = await window.__msg.pfs('list', { path: profilePath });
                    if (!lr || !lr.ok) {
                      if (lr && lr.code === 'not_found') {
                        send({ ok: true, profile: true, profileMode: 'profile_list',
                               path: profilePath, entries: [] });
                        return;
                      }
                      send({ ok: false, step: 'profile',
                             message: 'skills list nahi aayi: ' +
                               ((lr && lr.message) || (lr && lr.code) || 'wajah nahi mili') });
                      return;
                    }
                    var names = [];
                    (lr.entries || []).forEach(function (e) {
                      if (e && e.name) names.push(String(e.name));
                    });
                    names.sort();
                    send({ ok: true, profile: true, profileMode: 'profile_list',
                           path: profilePath, entries: names });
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
                  var lastFiles = [];
                  for (var j = 0; j < 60; j++) {
                    await sleep(3000);
                    var h = await window.__msg.history(sessionId, 20);
                    if (h.status === 200 && h.history && h.history.turns &&
                        h.history.turns.length) {
                      var turn = h.history.turns[h.history.turns.length - 1];
                      var files = turnFiles(turn);
                      if (files.length) lastFiles = files;
                      if (turn.assistant && turn.assistant.text) {
                        lastText = turn.assistant.text;
                      }
                      var doneTurn = (turn.assistant && turn.assistant.final) ||
                        turn.status === 'completed';
                      if (doneTurn && (lastText || files.length)) {
                        var ch = [];
                        if (turn.choices) {
                          turn.choices.forEach(function (c) {
                            (c.options || []).forEach(function (o) { ch.push(o); });
                          });
                        }
                        send({ ok: true, sessionId: sessionId, reply: lastText,
                               choices: ch, files: files });
                        return;
                      }
                    }
                  }
                  if (lastText || lastFiles.length) {
                    send({ ok: true, sessionId: sessionId, reply: lastText,
                           files: lastFiles,
                           note: 'jawab aaya par final status time par nahi mila' });
                  } else {
                    send({ ok: false, step: 'wait', sessionId: sessionId,
                           message: '3 minute me jawab nahi aaya' });
                  }
                } catch (e) {
                  var msg = String((e && e.message) || e);
                  var stepName = (mode && mode.indexOf('profile_') === 0)
                    ? 'profile' : 'exception';
                  send({ ok: false, step: stepName, message: msg });
                }
              })();
            })();
        """.trimIndent()
    }
}
