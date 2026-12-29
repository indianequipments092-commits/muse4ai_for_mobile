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
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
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
 * 1.1-boss: BOSS (Gemini) upar, Boss chat se plan/confirm/worker/final,
 * Settings me ek API Keys button ke andar 10 key slot (Keystore bandh),
 * best model pehle auto-switch, Work sirf task list.
 * Step 6 (0.9-sab): type (Chat/Image/Video), batch, library, asal Muse
 * profile file (Identity/Soul/Memory/Skills), backup ZIP, handle/avatar,
 * pause/resume, ginati, notification, onboarding, icon/naam "Muse Team".
 * UI saaf rakha hai: har screen ek main kaam, baaki band hisso/sub-tab me.
 * Design 7 "Clean White" (user ne 10 HTML design me se 7 chuna):
 * saaf halka background, safed card patli border ke saath, ek shaant
 * hara accent rang, bade saaf akshar, vector icon, kam sajawat.
 * Sirf look badla hai — kaam, data keys aur profile waisi hi hain.
 * Step 5: Muse4AI jaisa tab wala UI (Team / Work / Approval / Settings),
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
 * - "Send to all" ek-ek karke bhejta hai. Ek employee fail ho to baaki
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
        // Step 6 naye field; donene data me nahi hain, load par default.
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
        // Step 5 ke naye field; doneni history me ye nahi hain, isliye
        // load karte time default milta hai — donena data nahi udta.
        var empId: String = "",
        var choices: List<String> = emptyList(),
        var code: String = "",
        // Step 6 naye field; doneni history me default milta hai.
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
        val filePath: String = "", val fileSize: Long = 0,
        val profilePath: String = "", val profileContent: String = "",
        var retried: Boolean = false,
        var counted: Boolean = false,
        // Reliable send: har job ki pehchan, kitni try hui, order
        // Muse chat me dikha (pakka sent) ya nahi, aur haal.
        val id: String = java.util.UUID.randomUUID().toString(),
        var attempts: Int = 0,
        var sentAck: Boolean = false,
        var state: String = "queued"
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
    // MH ke Muse page me + dabane par document picker ka jawab
    // yahi callback Muse page ko wapas deta hai. Ye na ho to
    // WebView me file attach kabhi hota hi nahi (1.18 fix).
    private var webFileCallback: ValueCallback<Array<Uri>>? = null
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
    private var pendingFileSize = 0L
    private var pendingFileB64 = ""
    private var pendingFilePath = ""
    private var pendingFileZipList = ""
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
    private var libraryFilter = "All"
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
    private val profileFetching = mutableSetOf<String>()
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
    private lateinit var detailSignInAgainButton: Button
    private lateinit var detailCheckButton: Button
    private var signInOpenMode = false
    // Boss (Gemini) state
    private lateinit var bossCardTitle: TextView
    private lateinit var bossCardSub: TextView
    private lateinit var bossPillStatus: TextView
    private lateinit var bossPillModel: TextView
    private lateinit var bossPillKeys: TextView
    private lateinit var bossContainer: LinearLayout
    private lateinit var bossMessages: LinearLayout
    private lateinit var bossScroll: ScrollView
    private lateinit var bossInput: EditText
    private lateinit var bossFileLabel: TextView
    private lateinit var bossStatusLabel: TextView
    private lateinit var bossActionContainer: LinearLayout
    private lateinit var bossStopButton: Button
    private lateinit var bossSendButton: Button
    private lateinit var bossProgressLabel: TextView
    private lateinit var apiKeysContainer: LinearLayout
    private lateinit var apiKeysList: LinearLayout
    private lateinit var apiKeysSummary: TextView
    private var bossBusy = false
    private var bossTypingDots = 1
    private var bossTypingActive = false
    private var bossTypingView: TextView? = null
    private var bossStreaming = false
    private val geminiKeyCache = mutableMapOf<Int, String>()
    private var bossStopRequested = false
    private var bossCallSeq = 0
    private val bossQueuedMessages = ArrayDeque<String>()
    private var pendingBossFinal = false
    @Volatile private var geminiConnection: HttpURLConnection? = null
    @Volatile private var geminiThread: Thread? = null
    private var bossWorkOrder = ""
    private var bossWorkSessionId = ""
    private var bossPendingPlan: List<Pair<String, String>>? = null
    private var bossOrder = ""
    private var bossManagerTask = ""
    private var bossNeedsManager = false
    private var managerReply = ""
    private lateinit var managerLabel: TextView
    private lateinit var detailManagerButton: Button
    private var bossFileName = ""
    private var bossFileMime = ""
    private var bossFileSize = 0L
    private var bossFileB64 = ""
    private var bossFilePath = ""
    private var bossFileZipList = ""
    private val bossChat = mutableListOf<Pair<String, String>>()
    private val bossExpandedCards = mutableSetOf<Int>()
    // Boss chats: kai chat, pin/archive/folder ke saath (three-dot menu).
    private data class BossSession(
        val id: String, var title: String, var pinned: Boolean,
        var archived: Boolean, var folder: String, var updated: Long,
        val messages: MutableList<Pair<String, String>>)
    private val bossSessions = mutableListOf<BossSession>()
    private var activeBossSessionId = ""
    private var bossPlanWorkers = listOf<String>()
    private lateinit var bossMenuContainer: FrameLayout
    private lateinit var bossMenuList: LinearLayout
    private var bossMenuQuery = ""
    private var bossMenuFolder = "All"
    private val themeButtons = LinkedHashMap<String, Button>()
    private var currentTheme = "light"
    // Connect cache: employee ka gateway page zinda rakho, har order
    // par naya page + naya handshake mat karo. Max 3, donena band.
    private val gatewayCache = LinkedHashMap<String, WebView>()
    private val gatewayReady = mutableSetOf<String>()

    private val queue = ArrayDeque<Job>()
    // Retry ka intezaar karte job aur final fail hue job (Phir bhejo).
    private val retryPendingJobs = mutableListOf<Job>()
    private var retryGen = 0
    private val failedJobs = mutableListOf<Job>()
    private var busy = false
    private var currentJob: Job? = null
    private var currentToken = 0
    private var gatewayWebView: WebView? = null
    // Parallel workers: har employee ka apna job/token/page, ek saath
    // max 3 chalein taaki sab Muse ka reply jaldi aaye.
    private val activeJobs = LinkedHashMap<String, Job>()
    private val activeTokens = HashMap<Int, String>()
    private val activeWebViews = HashMap<String, WebView>()
    private val activeWatchdogs = HashMap<String, Runnable>()
    // Tukdo wala file upload: har token ka ack haal.
    private class UploadState {
        @Volatile var ackFor = -1
        @Volatile var ackOk = false
        @Volatile var ackError = ""
    }
    private val uploadStates =
        java.util.concurrent.ConcurrentHashMap<Int, UploadState>()
    private var gatewayBundle: String? = null
    private val resultBlocks = LinkedHashMap<String, String>()
    // Master flow of haalat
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
                if (activeTokens[token] != employeeId) return@runOnUiThread
                val emp = employeeById(employeeId) ?: return@runOnUiThread
                statusView.text = emp.name + ": " + message
                if ((flowStage == "boss_working" ||
                        flowStage == "boss_manager") &&
                    ::bossStatusLabel.isInitialized) {
                    bossStatusLabel.text = emp.name + ": " + message
                }
                updateBossProgress(emp.name + ": " + message)
                setBlock(employeeId, emp.name + " — " + message)
            }
        }

        @JavascriptInterface
        fun onUploadReady() {
            if (activeTokens[token] != employeeId) return
            uploadStates[token] = UploadState()
            Thread { uploadFileChunks(employeeId, token) }.start()
        }

        @JavascriptInterface
        fun onUploadAck(index: Int, ok: Boolean, error: String) {
            val st = uploadStates[token] ?: return
            st.ackOk = ok
            st.ackError = error
            st.ackFor = index
        }

        @JavascriptInterface
        fun onSent(sessionId: String) {
            runOnUiThread {
                if (activeTokens[token] != employeeId) return@runOnUiThread
                val emp = employeeById(employeeId) ?: return@runOnUiThread
                val job = activeJobs[employeeId] ?: return@runOnUiThread
                job.sentAck = true
                job.state = "sent_waiting"
                if (sessionId.isNotEmpty()) emp.sessionId = sessionId
                saveEmployees()
                saveOutbox()
                statusView.text = emp.name +
                    ": order pakka gaya (Muse chat me dikha). " +
                    "Reply ka intezaar..."
                if (flowStage == "boss_working" ||
                    flowStage == "boss_manager") {
                    appendBossMessage("system", emp.name +
                        " — order pakka sent (Muse chat me dikha), " +
                        "reply waiting...")
                    if (::bossStatusLabel.isInitialized)
                        bossStatusLabel.text = emp.name +
                            " — order sent, reply waiting..."
                }
                setBlock(employeeId, emp.name +
                    " — order pakka sent, reply waiting...")
                updateBossProgress(emp.name +
                    ": order sent, reply waiting...")
            }
        }

        @JavascriptInterface
        fun onResult(json: String) {
            runOnUiThread {
                if (activeTokens[token] != employeeId) return@runOnUiThread
                handleResult(employeeId, json)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyTheme()
        window.statusBarColor = colBg
        window.navigationBarColor = colCard
        window.decorView.systemUiVisibility =
            if (themeIsLight) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        loadEmployees()
        loadTasks()
        loadApprovalStates()
        loadBossChat()
        migrateGeminiMarksOnce()
        currentTab = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString(KEY_TAB, "kaam") ?: "kaam"
        createNotificationChannel()
        buildUi()
        refreshList()
        refreshApprovalList()
        refreshHistory()
        showTab(currentTab)
        statusView.text = "Tap BOSS in Team and tell the Boss your work. " +
            "The Boss will assign it to your workers."
        if (!multiProfileSupported) {
            statusView.text = statusView.text.toString() +
                "\nNote: this phone cannot keep a second account separate, " +
                "so a second employee cannot be added. Update the phone browser " +
                "part (Android System WebView) and try again."
        }
        checkForUpdate(manual = false)
        maybeShowOnboarding()
        // App band hone se bacha hua message khud phir jaye.
        handler.postDelayed({ restoreOutbox() }, 1200)
    }

    // ---------- UI ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    // Pehle wala Minimal Saada look: halka background, safed card,
    // hara accent. Theme matlab sirf Light / Dark.
    private var colBg = Color.rgb(244, 247, 245)
    private var colCard = Color.WHITE
    private var colBorder = Color.rgb(220, 229, 224)
    private var colInk = Color.rgb(28, 43, 38)
    private var colMuted = Color.rgb(95, 114, 104)
    private var colAccent = Color.rgb(47, 125, 107)
    private var colAccent2 = Color.rgb(47, 125, 107)
    private var colAccentSoft = Color.rgb(227, 239, 233)
    private var colDanger = Color.rgb(176, 64, 54)
    private var themeIsLight = true
    private var themeGradient = false

    private fun applyTheme() {
        val saved = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString(KEY_THEME, "light") ?: "light"
        // Purane rang wale theme hata diye: sirf Light / Dark.
        currentTheme = if (saved == "dark") "dark" else "light"
        // bg, card, border, ink, muted, accent, accent2, soft, light?
        val p = if (currentTheme == "dark")
            listOf(0x101613, 0x1A211E, 0x2C3833, 0xF2F5F3, 0xA7B8AF,
                0x35A07F, 0x35A07F, 0x1E332B, 0)
        else
            listOf(0xF4F7F5, 0xFFFFFF, 0xDCE5E0, 0x1C2B26, 0x5F7268,
                0x2F7D6B, 0x2F7D6B, 0xE3EFE9, 1)
        fun c(v: Int) = Color.rgb(v shr 16 and 255, v shr 8 and 255, v and 255)
        colBg = c(p[0]); colCard = c(p[1]); colBorder = c(p[2])
        colInk = c(p[3]); colMuted = c(p[4]); colAccent = c(p[5])
        colAccent2 = c(p[6]); colAccentSoft = c(p[7])
        themeIsLight = p[8] == 1
        themeGradient = false
    }

    private fun setTheme(id: String) {
        if (id == currentTheme) return
        if (busy || updateDownloading) {
            statusView.text = "Work is running. Change the theme after it finishes."
            refreshSegmented(themeButtons, currentTheme)
            return
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_THEME, id).putString(KEY_TAB, "settings").apply()
        recreate()
    }

    private fun icon(res: Int, tint: Int, sizeDp: Int = 20): Drawable? = try {
        getDrawable(res)?.mutate()?.apply {
            setTint(tint)
            setBounds(0, 0, dp(sizeDp), dp(sizeDp))
        }
    } catch (e: Exception) {
        null
    }

    private fun label(text: String, size: Float = 15f,
                      color: Int = colMuted): TextView =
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
            setHintTextColor(colMuted)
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

    // Button kabhi band/freeze nahi: kaam background/line me chale,
    // screen hamesha touch ho. Sirf update download par band.
    private fun refreshActionStates() {
        val enabled = !updateDownloading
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
            if (themeGradient && fill == colAccent) {
                orientation = GradientDrawable.Orientation.LEFT_RIGHT
                colors = intArrayOf(colAccent, colAccent2)
            } else {
                setColor(fill)
            }
            setStroke(dp(strokeDp), stroke)
        }

    // Boss chat Style 1 "Claude Cream": garam cream, terracotta accent.
    // Dark me wahi chat gehre garam rang me. Baaki app pehle wala look.
    private fun chatBg(): Int =
        if (themeIsLight) Color.rgb(247, 243, 236) else Color.rgb(33, 29, 25)
    private fun chatCard(): Int =
        if (themeIsLight) Color.rgb(255, 253, 248) else Color.rgb(46, 42, 38)
    private fun chatBorder(): Int =
        if (themeIsLight) Color.rgb(229, 221, 208) else Color.rgb(69, 62, 54)
    private fun chatInk(): Int =
        if (themeIsLight) Color.rgb(43, 38, 32) else Color.rgb(242, 238, 230)
    private fun chatMuted(): Int =
        if (themeIsLight) Color.rgb(122, 111, 99) else Color.rgb(184, 173, 160)
    private fun chatAccent(): Int =
        if (themeIsLight) Color.rgb(193, 95, 60) else Color.rgb(217, 119, 87)
    private fun chatSoft(): Int =
        if (themeIsLight) Color.rgb(244, 231, 220) else Color.rgb(66, 48, 39)
    private fun chatUserBubble(): Int =
        if (themeIsLight) Color.rgb(239, 233, 222) else Color.rgb(58, 53, 47)

    private fun roundedBackground(fill: Int, stroke: Int,
                                  radiusDp: Int,
                                  strokeDp: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(fill)
            setStroke(dp(strokeDp), stroke)
        }

    // Chhota gol icon button (back / clear / attach / send / stop).
    private fun bossIconButton(iconRes: Int, desc: String, tint: Int,
                               fill: Int, stroke: Int,
                               onClick: () -> Unit): Button =
        Button(this).apply {
            text = ""
            isAllCaps = false
            minHeight = dp(40)
            minimumHeight = dp(40)
            minWidth = dp(40)
            minimumWidth = dp(40)
            setPadding(0, 0, 0, 0)
            gravity = Gravity.CENTER
            contentDescription = desc
            background = roundedBackground(fill, stroke, 20)
            stateListAnimator = null
            elevation = 0f
            setCompoundDrawables(icon(iconRes, tint, 20), null, null, null)
            compoundDrawablePadding = 0
            setOnClickListener { onClick() }
        }

    // Crown avatar: naram gol ghare me crown.
    private fun bossAvatar(sizeDp: Int = 30): FrameLayout =
        FrameLayout(this).apply {
            background = roundedBackground(chatSoft(), chatSoft(), sizeDp / 2)
            addView(ImageView(this@MainActivity).apply {
                setImageDrawable(icon(R.drawable.ic_crown, chatAccent(), 17))
            }, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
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
        val head = button(title, track = false,
            iconRes = R.drawable.ic_chevron_right) { }
        head.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        head.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        head.setTextColor(colAccent)
        head.setOnClickListener {
            val open = inner.visibility != View.VISIBLE
            inner.visibility = if (open) View.VISIBLE else View.GONE
            head.setCompoundDrawables(
                icon(if (open) R.drawable.ic_chevron_down
                    else R.drawable.ic_chevron_right, colAccent, 18),
                null, null, null)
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

    // Rang wala gol avatar: naam ka pehla akshar, rang employee of id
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

    // Type of hidayat order ke aage judti hai. Chat = koi prefix nahi.
    private fun typePrefix(type: String): String = when (type) {
        "Image" -> "[Order type: Image] Make an image. Follow the order below " +
            "and send the image file. Do not only explain in text; " +
            "make the actual image file.\n\nOrder: "
        "Video" -> "[Order type: Video] Make a video. Follow the order below " +
            "and send the video file. Do not only explain in text; " +
            "make the actual video file.\n\nOrder: "
        else -> ""
    }

    private fun setOrderType(type: String) {
        selectedOrderType = if (type in listOf("Chat", "Image", "Video")) type else "Chat"
        refreshSegmented(orderTypeButtons, selectedOrderType)
        if (::batchLabel.isInitialized) refreshBatchUi()
    }

    // Aaj ke kaam ginati history se (empId ya target naam match).
    // This is app of ginati hai, Muse ka quota.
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
            .maxByOrNull { it.timeMs } ?: return "no work yet"
        val fmt = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
        return fmt.format(Date(last.timeMs))
    }

    private fun statsText(emp: Employee): String =
        "Work today: " + todayCount(emp) +
            "  •  Last work: " + lastTaskText(emp) +
            "\nThis is the app count, not Muse quota."

    // ---------- Notification ----------

    private fun notifOn(): Boolean =
        getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_NOTIF_ON, true)

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            manager.createNotificationChannel(NotificationChannel(
                NOTIF_CHANNEL, "Work updates",
                NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Updates when work finishes, fails, stops, or waits for approval"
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
            .setTitle("Allow notifications?")
            .setMessage("When work finishes, fails, stops, or waits for approval, " +
                "you will get a phone notification — no need to keep the app open. " +
                "If you say no, the app still works, only without notifications.")
            .setPositiveButton("Allow") { _, _ ->
                try {
                    requestPermissions(
                        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                        REQ_NOTIF)
                } catch (e: Exception) {
                    statusView.text = "The permission page did not open. In phone " +
                        "Settings you can turn on notifications for this app."
                }
            }
            .setNegativeButton("Not now", null)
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
                if (notifOn()) "Notifications: ON (turn off)" else "Notifications: OFF (turn on)"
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
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_TAB, tab).apply()
        for ((name, page) in tabPages) {
            page.visibility = if (name == tab) View.VISIBLE else View.GONE
        }
        refreshTabBadges()
    }

    // Badge sirf sachhi ginati se: chal raha kaam aur last approval
    // check me ruke lage employee. Andaz wala badge nahi.
    private fun refreshTabBadges() {
        if (tabButtons.isEmpty()) return
        val ruke = approvalStates.values.count { it.contains("stuck", true) || it.contains("waiting", true) }
        val labels = mapOf(
            "team" to "Team",
            "kaam" to if (busy || bossBusy) "Work (running)" else "Work",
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
        header.addView(label("Muse Team", 27f, colInk).apply {
            setTypeface(typeface, Typeface.BOLD)
        })
        header.addView(label(
            "Give work to the Boss. Workers will do it.", 14f, colMuted).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(4))
        })
        statusView = label("", 13f)
        header.addView(statusView)
        mainRoot.addView(header)

        val tabContent = FrameLayout(this)
        mainRoot.addView(tabContent, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---- TEAM tab: upar BOSS card, neeche workers ----
        val (teamScroll, teamRoot) = tabPage()
        // BOSS card artifact jaisa: gehra hara gradient, sunehra crown
        // badge, pills, safed Chat with Boss button, neeche hint.
        val bossCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(15, 77, 61), Color.rgb(31, 122, 99))).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(26).toFloat()
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { openBossChat() }
        }
        val bossTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val crownView = ImageView(this).apply {
            setImageDrawable(icon(R.drawable.ic_crown,
                Color.rgb(122, 82, 0), 34))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(246, 201, 69),
                    Color.rgb(217, 154, 6))).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(58))
        }
        bossTop.addView(crownView)
        val bossTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        bossCardTitle = label("BOSS", 30f, Color.WHITE).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(2))
        }
        bossTexts.addView(bossCardTitle)
        bossCardSub = label("Gemini AI Boss \u00b7 gives work to workers",
            13.5f, Color.rgb(207, 232, 222)).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, 0)
        }
        bossTexts.addView(bossCardSub)
        bossTop.addView(bossTexts)
        bossCard.addView(bossTop)
        fun bossPill(text: String): TextView = label(text, 12.5f,
            Color.WHITE).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(11), dp(6), dp(11), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(Color.argb(41, 255, 255, 255))
                setStroke(dp(1), Color.argb(64, 255, 255, 255))
            }
        }
        val bossPills = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(16), 0, 0)
        }
        bossPillStatus = bossPill("Ready")
        bossPillModel = bossPill("Best model \u00b7 Auto switch")
        bossPillKeys = bossPill("0 keys ready")
        for ((i, pill) in listOf(bossPillStatus, bossPillModel,
            bossPillKeys).withIndex()) {
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT)
            if (i > 0) lp.leftMargin = dp(8)
            bossPills.addView(pill, lp)
        }
        bossCard.addView(bossPills)
        val bossCta = label("Chat with Boss", 16f,
            Color.rgb(18, 59, 48)).apply {
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.WHITE)
            }
            setCompoundDrawables(icon(R.drawable.ic_chat,
                Color.rgb(18, 59, 48), 20), null, null, null)
            compoundDrawablePadding = dp(9)
        }
        bossCard.addView(bossCta, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
        bossCard.addView(label(
            "Tell the work, attach a file \u2014 Boss makes the plan",
            12.5f, Color.rgb(207, 232, 222)).apply {
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(10), 0, 0)
        })
        val bossLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bossLp.topMargin = dp(6)
        bossLp.bottomMargin = dp(6)
        teamRoot.addView(bossCard, bossLp)
        setupGuideContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground(colAccentSoft, colBorder)
            setPadding(dp(16), dp(10), dp(16), dp(14))
            visibility = View.GONE
        }
        teamRoot.addView(setupGuideContainer)
        teamRoot.addView(sectionTitle("Workers"))
        managerLabel = label("")
        teamRoot.addView(managerLabel)
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        teamRoot.addView(listContainer)
        val addWorkerBox = collapsible(teamRoot, "Add worker")
        nameInput = input("Name, e.g. MH12", single = true)
        addWorkerBox.addView(nameInput)
        addWorkerBox.addView(row(button("Add worker", primary = true,
            iconRes = R.drawable.ic_add) { addEmployee() }))
        teamRoot.addView(label(
            "Boss plans and gives the work. Workers only do the work. " +
                "You talk only to the Boss.", 13.5f, colMuted).apply {
            background = cardBackground(colAccentSoft, colBorder)
            setPadding(dp(15), dp(13), dp(15), dp(13))
            setLineSpacing(0f, 1.4f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
        tabContent.addView(teamScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        tabPages["team"] = teamScroll

        // ---- WORK tab: sirf task list, order Boss chat se ----
        val (kaamScroll, kaamRoot) = tabPage()
        kaamRoot.addView(sectionTitle("Work"))
        kaamRoot.addView(label("Only your task list. Nothing else here.",
            14f, colMuted).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(10))
        })

        // Order hissa: setup guide (setup adhoora ho to) + bada dabba
        // + ek bada main button. Baaki sab chhota/band hisse me.
        // Purana order hissa ab screen par nahi hai (order Boss chat se
        // jata hai); views sirf purane flow ke liye bane rehte hain.
        orderSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        masterLabel = label("", 16f, colInk)
        orderSection.addView(masterLabel)
        orderInput = input("Write your order, e.g. tell me today's work", minL = 3)
        orderInput.textSize = 17f
        orderSection.addView(orderInput)
        orderSection.addView(label("Type:"))
        orderSection.addView(segmented(
            listOf("Chat" to "Chat", "Image" to "Image", "Video" to "Video"),
            orderTypeButtons, { selectedOrderType }) { setOrderType(it) })
        val masterButton = button("Send to Master", primary = true,
            iconRes = R.drawable.ic_send) { startMasterOrder() }
        masterButton.textSize = 17f
        masterButton.minHeight = dp(60)
        orderSection.addView(row(masterButton))
        orderSection.addView(row(
            button("Send to this employee") { sendToSelected() },
            button("Send to all") { sendToAll() }
        ))
        val aurOption = collapsible(orderSection, "More options")
        aurOption.addView(label("The selected employee changes from the card in Team."))
        fileLabel = label("File: none attached. (any type, up to 100 MB)")
        aurOption.addView(fileLabel)
        aurOption.addView(row(
            button("Attach file", iconRes = R.drawable.ic_attach) { pickFile() },
            button("Remove file") { clearPendingFile(manual = true) }
        ))
        aurOption.addView(row(
            button("Stop", track = false,
                iconRes = R.drawable.ic_stop) { stopFlow() }.also { stopButton = it }
        ))

        // Plan preview
        planContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = cardBackground(colAccentSoft, colBorder)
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
        val planOkButton = button("OK, assign the work", primary = true) { confirmPlan() }
        planOkButton.textSize = 17f
        planOkButton.minHeight = dp(60)
        planContainer.addView(row(planOkButton))
        planContainer.addView(row(button("Cancel plan") { cancelPlan() }))
        fallbackButton = button("Send same order to all") { fallbackSendAll() }
        planContainer.addView(fallbackButton)
        orderSection.addView(planContainer)

        choiceContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        orderSection.addView(choiceContainer)

        orderSection.addView(sectionTitle("Answer"))
        resultView = TextView(this).apply {
            textSize = 16f
            setTextColor(colInk)
            setLineSpacing(0f, 1.35f)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setTextIsSelectable(true)
            text = "The answer will appear here."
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
            button("Copy answer", iconRes = R.drawable.ic_copy) { copyResults() },
            button("Share", iconRes = R.drawable.ic_share) { shareFinal() }
        ))
        val jawabMore = collapsible(orderSection, "More answer options")
        jawabMore.addView(row(button("Save final as .txt") { saveFinalTxt() }))

        // Batch hissa
        batchSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        batchSection.addView(label(
            "Batch: many orders in one list, run one by one automatically."))
        batchSection.addView(label(
            "Write one order per line. Maximum 100 orders, " +
                "each up to 2000 characters."))
        batchInput = input("One order per line", minL = 5)
        batchSection.addView(batchInput)
        batchSection.addView(row(
            button("Choose list file (.txt/.csv)") { pickBatchFile() },
            button("Check list") { checkBatchList(showOnly = true) }
        ))
        batchCheckLabel = label("")
        batchSection.addView(batchCheckLabel)
        batchSection.addView(label("Send orders to?"))
        batchSection.addView(segmented(
            listOf("selected" to "Selected worker",
                "all" to "All workers"),
            batchTargetButtons, { batchTarget }) { batchTarget = it })
        val batchStartButton = button("Start batch", primary = true,
            iconRes = R.drawable.ic_send) { startBatch() }
        batchStartButton.textSize = 17f
        batchStartButton.minHeight = dp(60)
        batchSection.addView(row(batchStartButton))
        batchPauseButton = button("Pause batch", track = false) { toggleBatchPause() }
        batchSection.addView(row(
            batchPauseButton,
            button("Stop batch", track = false,
                iconRes = R.drawable.ic_stop) { stopBatchFromUi() }
        ))
        batchLabel = label("Batch is not running.")
        batchSection.addView(batchLabel)
        batchFailedLabel = label("")
        batchSection.addView(batchFailedLabel)
        batchRetryButton = button("Retry failed", track = false) { retryFailedBatch() }
        batchRetryButton.visibility = View.GONE
        batchSection.addView(row(batchRetryButton))
        val batchBox = collapsible(kaamRoot, "Batch (many orders in one list)")
        batchBox.addView(batchSection)
        batchSection.visibility = View.VISIBLE

        // Library hissa
        librarySection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        librarySection.addView(label(
            "Search and filter the work list below. Starred work stays on top."))
        librarySearchInput = input("Search past work", single = true)
        librarySearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { refreshHistory() }
        })
        librarySection.addView(librarySearchInput)
        librarySection.addView(segmented(
            listOf("All" to "All", "Chat" to "Chat",
                "Image" to "Image", "Video" to "Video"),
            libraryButtons, { libraryFilter }) {
            libraryFilter = it
            refreshHistory()
        })
        val libraryBox = collapsible(kaamRoot, "Library (search and filter)")
        libraryBox.addView(librarySection)
        librarySection.visibility = View.VISIBLE
        historyContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        kaamRoot.addView(historyContainer)
        val bossWorkButton = button("New work? Talk to BOSS", primary = true,
            iconRes = R.drawable.ic_crown) { openBossChat() }
        bossWorkButton.textSize = 15.5f
        bossWorkButton.minHeight = dp(58)
        bossWorkButton.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(15, 77, 61), Color.rgb(31, 122, 99))).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(20).toFloat()
        }
        kaamRoot.addView(row(bossWorkButton))
        kaamRoot.addView(label("Ordering happens only in Boss chat",
            13f, colMuted).apply {
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
        })

        tabContent.addView(kaamScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        tabPages["kaam"] = kaamScroll

        // ---- APPROVAL tab ----
        val (approvalScroll, approvalRoot) = tabPage()
        approvalRoot.addView(sectionTitle("Approval"))
        approvalRoot.addView(label(
            "Workers waiting for your Allow will show here. " +
                "You tap Allow yourself on the worker's Muse page.",
            14f, colMuted).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(10))
        })
        val approvalButton = button("Check approvals", primary = true) {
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

        // ---- SETTINGS tab: API Keys, Theme, Update, Guide ----
        val (settingsScroll, settingsRoot) = tabPage()
        settingsRoot.addView(sectionTitle("Settings"))
        settingsRoot.addView(label("Boss keys, theme and app options.",
            14f, colMuted).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(10))
        })
        val apiKeysButton = button("API Keys", track = false, primary = true,
            iconRes = R.drawable.ic_key) { openApiKeys() }
        apiKeysButton.textSize = 18f
        apiKeysButton.minHeight = dp(62)
        settingsRoot.addView(row(apiKeysButton))
        apiKeysSummary = label("Gemini · 0 of 10 ready · tap to open")
        settingsRoot.addView(apiKeysSummary)
        settingsRoot.addView(label("Version: " + appVersionName() +
            " — the app will tell you when a new version comes."))
        settingsRoot.addView(row(
            button("Check for updates", iconRes = R.drawable.ic_refresh) {
                checkForUpdate(manual = true)
            }
        ))
        settingsRoot.addView(sectionTitle("Theme"))
        settingsRoot.addView(label("Light or Dark. It changes at once.").apply {
            setCompoundDrawables(icon(R.drawable.ic_theme, colAccent, 18),
                null, null, null)
            compoundDrawablePadding = dp(8)
        })
        settingsRoot.addView(segmented(
            listOf("light" to "Light", "dark" to "Dark"),
            themeButtons, { currentTheme }) { setTheme(it) })
        val guide = collapsible(settingsRoot, "Guide — how to use the app")
        guide.addView(label(GUIDE_TEXT, 15f, colInk))
        val settingsMore = collapsible(settingsRoot, "More")
        notifToggleButton = button("", track = false,
            iconRes = R.drawable.ic_bell) { toggleNotifications() }
        settingsMore.addView(row(notifToggleButton))
        refreshNotifToggle()
        settingsMore.addView(row(
            button("Allow notifications", track = false) { askNotifPermission(force = true) }
        ))
        settingsMore.addView(row(
            button("Clear history", iconRes = R.drawable.ic_trash) {
                confirmClearHistory()
            }.also { it.setTextColor(colDanger) }
        ))
        settingsMore.addView(label(
            "Each worker is a separate Muse account. Sign-ins stay separate, " +
                "accounts do not mix. The app never asks for your password, " +
                "and never saves it. Gemini API keys stay only on this phone, " +
                "locked with the phone keystore, and never go in a backup."))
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
            setBackgroundColor(colCard)
        }
        for ((name, text, iconRes) in listOf(
            Triple("team", "Team", R.drawable.ic_team),
            Triple("kaam", "Work", R.drawable.ic_kaam),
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
        // Ek bada main button: not signed in to Sign-in, signed in to Open.
        detailMainButton = button("Open", primary = true) { detailMainAction() }
        detailMainButton.textSize = 17f
        detailMainButton.minHeight = dp(60)
        detailScrollInner.addView(row(detailMainButton))
        detailCheckButton = button("Check sign-in") { queueProbe() }
        detailScrollInner.addView(row(
            button("Give work via BOSS", iconRes = R.drawable.ic_crown) {
                val name = selected()?.name ?: "worker"
                closeEmployeeDetail()
                openBossChat()
                bossInput.setText("Give " + name + " this work: ")
                bossInput.setSelection(bossInput.text.length)
            },
            detailCheckButton
        ))

        detailManagerButton = button("Make Manager", track = false,
            iconRes = R.drawable.ic_manager) { toggleManagerSelected() }
        detailScrollInner.addView(row(detailManagerButton))
        detailScrollInner.addView(label(
            "Manager has the tools (ffmpeg, render, edit). All raw parts " +
                "go to the Manager, who makes one final file."))
        val pehchan = collapsible(detailScrollInner, "Identity (role, handle, note)")
        pehchan.addView(label("Role (e.g. Scriptwriter, empty = remove role):"))
        detailRoleInput = input(single = true)
        pehchan.addView(detailRoleInput)
        pehchan.addView(row(button("Save role") { setRoleSelected() }))
        pehchan.addView(label("Handle (e.g. mh12, @ is added, empty = remove):"))
        detailHandleInput = input(single = true)
        pehchan.addView(detailHandleInput)
        pehchan.addView(row(button("Save handle") { setHandleSelected() }))
        pehchan.addView(label("Note (added to every order automatically):"))
        detailNoteInput = input(minL = 2)
        pehchan.addView(detailNoteInput)
        pehchan.addView(row(button("Save note") { setNoteSelected() }))
        pehchan.addView(label("Rename:"))
        detailNameInput = input(single = true)
        pehchan.addView(detailNameInput)
        pehchan.addView(row(button("Rename") { renameSelected() }))

        val profileSection = collapsible(detailScrollInner, "Muse profile file")
        profileSection.addView(label(
            "This is the real Muse profile file — what Muse reads about itself. " +
                "Changes save directly on Muse."))
        profileSection.addView(segmented(
            listOf("IDENTITY.md" to "Identity", "SOUL.md" to "Soul",
                "MEMORY.md" to "Memory"),
            profileFileButtons, { detailProfilePath }) {
            detailProfilePath = it
            refreshProfilePathLabel()
            profileRead()
        })
        detailProfilePathLabel = label("")
        profileSection.addView(detailProfilePathLabel)
        detailProfileInput = input("File text will appear here", minL = 6)
        profileSection.addView(detailProfileInput)
        profileSection.addView(row(
            button("Read from Muse") { profileRead() },
            button("Save to Muse") { profileWrite() }
        ))
        profileSection.addView(label("Skills (special things Muse has learned):"))
        profileSection.addView(row(
            button("Get skills list from Muse") { profileListSkills() }
        ))
        detailSkillsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        profileSection.addView(detailSkillsContainer)
        detailSkillInput = input("Skill name", single = true)
        profileSection.addView(detailSkillInput)
        profileSection.addView(row(
            button("Read skill") { skillRead() },
            button("Save skill") { skillWrite() }
        ))
        detailProfileStatus = label("")
        profileSection.addView(detailProfileStatus)

        val backupSection = collapsible(detailScrollInner, "Backup")
        backupSection.addView(label(
            "Backup includes name, handle, role, note, paused state and this " +
                "employee's past work. Sign-in, password or " +
                "login never goes in the backup."))
        backupSection.addView(row(
            button("Make backup (save ZIP)") { startBackupSave() }
        ))
        backupSection.addView(row(
            button("Restore from backup") { pickBackupFile() }
        ))
        backupSection.addView(label(
            "A restored employee will need to sign in again."))

        val detailMore = collapsible(detailScrollInner, "More")
        detailSignInAgainButton = button("Sign in again") { openSignIn() }
        detailMore.addView(row(
            detailSignInAgainButton,
            button("Check sign-in") { queueProbe() }
        ))
        detailMore.addView(row(button("Start new chat") { resetChat() }))

        val khatra = collapsible(detailScrollInner, "Danger (pause / remove)")
        detailPauseButton = button("Pause employee") { togglePauseSelected() }
        khatra.addView(row(detailPauseButton))
        khatra.addView(label(
            "A paused employee gets no orders. In all/batch/master " +
                "they will be skipped."))
        khatra.addView(row(
            button("Remove employee") { confirmRemove() }
                .also { it.setTextColor(colDanger) }
        ))
        detailContainer.addView(button("Back", track = false,
            iconRes = R.drawable.ic_back) { closeEmployeeDetail() })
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
        taskTitle = sectionTitle("Work")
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
        taskScrollInner.addView(label("Follow-up (goes to the same employee):"))
        taskFollowInput = input("Write follow-up", minL = 2)
        taskScrollInner.addView(taskFollowInput)
        taskScrollInner.addView(row(
            button("Send follow-up", primary = true,
                iconRes = R.drawable.ic_send) { sendTaskFollowUp() },
            button("Run again") { runTaskAgain() }
        ))
        taskScrollInner.addView(row(
            button("Copy final", iconRes = R.drawable.ic_copy) { copyTaskFinal() },
            button("Share final", iconRes = R.drawable.ic_share) { shareTaskFinal() }
        ))
        taskContainer.addView(button("Back", track = false,
            iconRes = R.drawable.ic_back) { closeTaskPage() })
        root.addView(taskContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- Sign-in / Open screen ----
        signInContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(colBg)
            visibility = View.GONE
        }
        val signInBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        signInBackButton = button("Back", iconRes = R.drawable.ic_back,
            track = false, primary = true) { closeSignIn() }
        signInBackButton.minHeight = dp(44)
        signInBackButton.textSize = 15f
        signInBar.addView(signInBackButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        signInTitle = label("Sign-in", 17f, colInk).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(12), 0, 0, 0)
        }
        signInBar.addView(signInTitle, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // Har MH ke Muse account page par + Attach button: document
        // isi MH ki chat me lagega. Muse page ka apna + bhi ab
        // kaam karega (file chooser neeche createWebView me hai).
        val signInAttachButton = button("Attach",
            iconRes = R.drawable.ic_add, track = false) {
            attachInEmployeePage()
        }
        signInAttachButton.minHeight = dp(44)
        signInAttachButton.textSize = 15f
        signInBar.addView(signInAttachButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT))
        signInContainer.addView(signInBar)
        signInStatus = label("", 13f)
        signInStatus.visibility = View.GONE
        signInContainer.addView(signInStatus)
        root.addView(signInContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- BOSS chat screen: Style 1 Claude Cream ----
        bossContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(chatBg())
            visibility = View.GONE
        }
        // Balanced top bar: chhota back | beech crown + BOSS | chhota clear
        val bossBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(2))
        }
        bossBar.addView(bossIconButton(R.drawable.ic_back, "Back",
            chatInk(), Color.TRANSPARENT, Color.TRANSPARENT) {
            closeBossChat()
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        val bossTitleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        bossTitleRow.addView(ImageView(this).apply {
            setImageDrawable(icon(R.drawable.ic_crown, chatAccent(), 22))
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
        })
        bossTitleRow.addView(label("BOSS", 18f, chatInk()).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(6), 0, 0, 0)
        })
        bossBar.addView(bossTitleRow, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bossBar.addView(bossIconButton(R.drawable.ic_more, "Chat menu",
            chatInk(), Color.TRANSPARENT, Color.TRANSPARENT) {
            openBossMenu()
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        bossContainer.addView(bossBar)
        bossStatusLabel = label("", 12.5f, chatMuted()).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, dp(18), dp(4))
        }
        bossContainer.addView(bossStatusLabel)
        bossMessages = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(14))
        }
        bossScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(bossMessages, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        bossContainer.addView(bossScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        bossActionContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), 0, dp(18), dp(4))
        }
        bossContainer.addView(bossActionContainer)
        // File chip: sirf file lagi ho tab dikhe, chhota sa.
        bossFileLabel = label("", 13f, chatInk()).apply {
            setCompoundDrawables(icon(R.drawable.ic_file, chatAccent(), 15),
                null, null, null)
            compoundDrawablePadding = dp(6)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = roundedBackground(chatCard(), chatBorder(), 999)
            visibility = View.GONE
            setOnClickListener { clearPendingFile(manual = true) }
        }
        bossContainer.addView(bossFileLabel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(18); bottomMargin = dp(8)
        })
        // Neeche progress patti: kaam peeche chale, ye batati rahe
        // kya ho raha hai, kis ka reply baki hai. Chat band nahi hoti.
        bossProgressLabel = label("", 13f, chatInk()).apply {
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = roundedBackground(chatSoft(), chatBorder(), 999)
            visibility = View.GONE
        }
        bossContainer.addView(bossProgressLabel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(14); rightMargin = dp(14)
            topMargin = dp(2); bottomMargin = dp(8)
        })
        // Ek gol pill composer: attach + likhne ki jagah + stop/send andar.
        val bossComposer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = roundedBackground(chatCard(), chatBorder(), 28)
        }
        bossComposer.addView(bossIconButton(R.drawable.ic_attach,
            "Attach file", chatMuted(), Color.TRANSPARENT,
            Color.TRANSPARENT) { pickFile() },
            LinearLayout.LayoutParams(dp(40), dp(40)))
        bossInput = EditText(this).apply {
            hint = "Tell the BOSS your work..."
            maxLines = 5
            textSize = 16f
            setTextColor(chatInk())
            setHintTextColor(chatMuted())
            setLineSpacing(0f, 1.3f)
            setPadding(dp(6), dp(9), dp(6), dp(9))
            background = null
        }
        bossComposer.addView(bossInput, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bossStopButton = bossIconButton(R.drawable.ic_stop, "Stop",
            chatAccent(), chatSoft(), chatSoft()) { bossStop() }
        bossStopButton.visibility = View.GONE
        bossComposer.addView(bossStopButton,
            LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                rightMargin = dp(6)
            })
        bossSendButton = bossIconButton(R.drawable.ic_send, "Send",
            Color.WHITE, chatAccent(), chatAccent()) { sendBossMessage() }
        bossComposer.addView(bossSendButton,
            LinearLayout.LayoutParams(dp(40), dp(40)))
        bossContainer.addView(bossComposer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(14); rightMargin = dp(14)
            topMargin = dp(2); bottomMargin = dp(12)
        })
        root.addView(bossContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- Boss three-dot advance menu (drawer) ----
        bossMenuContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(90, 0, 0, 0))
            visibility = View.GONE
            setOnClickListener { closeBossMenu() }
        }
        val menuPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(chatBg())
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
        }
        val menuHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        menuHead.addView(label("Chats", 20f, chatInk()).apply {
            setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        menuHead.addView(bossIconButton(R.drawable.ic_back, "Close menu",
            chatInk(), Color.TRANSPARENT, Color.TRANSPARENT) {
            closeBossMenu()
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        menuPanel.addView(menuHead)
        val newChatBtn = button("New chat", track = false, primary = true,
            iconRes = R.drawable.ic_add) { newBossChat() }
        newChatBtn.background = roundedBackground(chatAccent(),
            chatAccent(), 999)
        menuPanel.addView(row(newChatBtn))
        val searchInput = EditText(this).apply {
            hint = "Search chats..."
            textSize = 15f
            setTextColor(chatInk())
            setHintTextColor(chatMuted())
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = roundedBackground(chatCard(), chatBorder(), 999)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(c: CharSequence?,
                    a: Int, b: Int, d: Int) {}
                override fun onTextChanged(c: CharSequence?,
                    a: Int, b: Int, d: Int) {
                    bossMenuQuery = c?.toString()?.trim()?.lowercase() ?: ""
                    renderBossMenu()
                }
                override fun afterTextChanged(e: Editable?) {}
            })
        }
        menuPanel.addView(searchInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8); bottomMargin = dp(4)
        })
        val folderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        for (folder in listOf("All", "Work", "Scripts", "Ideas")) {
            val chip = button(folder, track = false) {
                bossMenuFolder = folder
                renderBossMenu()
            }
            chip.minHeight = dp(40)
            chip.textSize = 13.5f
            chip.background = roundedBackground(chatCard(), chatBorder(), 999)
            chip.setTextColor(chatInk())
            folderRow.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(8); topMargin = dp(4)
            })
        }
        menuPanel.addView(folderRow)
        bossMenuList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val menuScroll = ScrollView(this).apply {
            addView(bossMenuList, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        menuPanel.addView(menuScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        bossMenuContainer.addView(menuPanel, FrameLayout.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.86).toInt(),
            ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END))
        root.addView(bossMenuContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- API Keys screen ----
        apiKeysContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(12))
            setBackgroundColor(colBg)
            visibility = View.GONE
        }
        val keysBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val keysBack = button("Back", track = false, primary = true,
            iconRes = R.drawable.ic_back) { closeApiKeys() }
        keysBack.minHeight = dp(44)
        keysBack.textSize = 15f
        keysBar.addView(keysBack, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val keysBarIcon = ImageView(this).apply {
            setImageDrawable(icon(R.drawable.ic_key, colAccent, 24))
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                leftMargin = dp(10)
            }
        }
        keysBar.addView(keysBarIcon)
        keysBar.addView(label("API Keys", 19f, colInk).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(6), 0, 0, 0)
        })
        apiKeysContainer.addView(keysBar)
        apiKeysContainer.addView(label(
            "Add up to 10 Gemini API keys, one from each mail. " +
                "Get a free key from Google AI Studio (aistudio.google.com). " +
                "Never send a key in chat or share it with anyone. " +
                "Keys stay only on this phone, locked with the phone keystore. " +
                "The best model runs first; when a limit finishes, the app " +
                "switches to the next best model and the next ready key by itself."))
        apiKeysList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val keysScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(apiKeysList, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        apiKeysContainer.addView(keysScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(apiKeysContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- Pehli baar of chhoti hidayat ----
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
        onboardingNextButton = button("Next", track = false, primary = true) {
            nextOnboarding()
        }
        onboardingNextButton.textSize = 17f
        onboardingNextButton.minHeight = dp(60)
        onboardingContainer.addView(row(onboardingNextButton))
        onboardingContainer.addView(row(
            button("Skip, open the app", track = false) { finishOnboarding() }
        ))
        root.addView(onboardingContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        hiddenHolder = FrameLayout(this).apply { visibility = View.INVISIBLE }
        root.addView(hiddenHolder, FrameLayout.LayoutParams(dp(2), dp(2)))

        setContentView(root)
        showTab(currentTab)
        refreshSetupGuide()
    }

    private fun showWorkSub(sub: String) {
        // Work screen par ab sirf task list hai; Batch/Library band
        // hisso me hain. Purane bulave yahi aakar ruk jate hain.
        kaamSubTab = sub
        if (sub == "library") refreshHistory()
        if (sub == "batch") refreshBatchUi()
    }

    // Setup guide: jo ho gaya tick, agla step bada button, baaki halka.
    // Setup done ho jaye to guide gayab — seedha order wala screen.
    private fun refreshSetupGuide() {
        if (!::setupGuideContainer.isInitialized) return
        val anyLogin = employees.any { it.status == STATUS_LOGIN_HAI }
        val hasKey = geminiReadyCount() > 0
        if (hasKey && employees.isNotEmpty() && anyLogin && managerReady()) {
            setupGuideContainer.visibility = View.GONE
            return
        }
        setupGuideContainer.visibility = View.VISIBLE
        setupGuideContainer.removeAllViews()
        setupGuideContainer.addView(label("Getting started:", 17f, colInk).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(2))
        })
        fun stepLine(done: Boolean, text: String) {
            setupGuideContainer.addView(label(
                (if (done) "Done — " else "Left — ") + text,
                15f, if (done) colAccent else colInk).apply {
                setPadding(0, dp(1), 0, dp(1))
                setCompoundDrawables(icon(
                    if (done) R.drawable.ic_check else R.drawable.ic_chevron_right,
                    if (done) colAccent else colMuted, 16), null, null, null)
                compoundDrawablePadding = dp(6)
            })
        }
        stepLine(hasKey, "1) Add a Gemini API key (Settings, API Keys)")
        stepLine(employees.isNotEmpty(), "2) Add a worker")
        stepLine(anyLogin, "3) Sign in the worker")
        stepLine(managerReady(), "4) Choose a Manager (final file maker)")
        stepLine(false, "5) Tell the BOSS your work")
        val nextText: String
        val nextAction: () -> Unit
        when {
            !hasKey -> {
                nextText = "Add API Key"
                nextAction = { openApiKeys() }
            }
            employees.isEmpty() -> {
                nextText = "Add first worker"
                nextAction = {
                    showTab("team")
                    statusView.text = "Tap \"Add worker\" below, write a name."
                }
            }
            !anyLogin -> {
                val emp = selected() ?: employees.first()
                nextText = emp.name + " — sign in"
                nextAction = {
                    selectedId = emp.id
                    saveEmployees()
                    openSignIn()
                }
            }
            !managerReady() -> {
                nextText = "Choose Manager"
                nextAction = {
                    showTab("team")
                    statusView.text = "Tap a worker, then tap \"Make Manager\"."
                }
            }
            else -> {
                nextText = "Chat with BOSS"
                nextAction = { openBossChat() }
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
            "Welcome to Muse Team" to
                "At the top of Team is the BOSS (Gemini). Below are your " +
                "workers — each worker is one Muse account.",
            "Add your API key" to
                "In Settings, tap API Keys and add a free Gemini key from " +
                "Google AI Studio. You can add up to 10 keys, one from " +
                "each mail. Never send a key in chat.",
            "Boss, Manager, Workers" to
                "BOSS is only the brain (plan and check, no ffmpeg). " +
                "Workers make raw parts. MANAGER has the tools — all raw " +
                "parts go to the Manager, who edits/renders and makes " +
                "one final file. Choose the Manager in Team.",
            "Ready, let's start" to
                "Add a key, sign in a worker, then tell the BOSS your work. " +
                "The step guide in Team shows the next step."
        )
        val step = steps[onboardingStep.coerceIn(0, steps.size - 1)]
        onboardingTitle.text = step.first
        onboardingBody.text = step.second +
            "\n\n(" + (onboardingStep + 1) + " / " + steps.size + ")"
        onboardingNextButton.text =
            if (onboardingStep >= steps.size - 1) "Start" else "Next"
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
        showTab("team")
        refreshSetupGuide()
        statusView.text = "Tap the next step in the guide above."
    }

    private fun toggleNotifications() {
        val now = !notifOn()
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_NOTIF_ON, now).apply()
        refreshNotifToggle()
        statusView.text = if (now) {
            askNotifPermission(force = true)
            "Notifications are on."
        } else {
            "Notifications are off. Work will run the same."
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
        detailTitle.text = emp.name
        val handleLine = if (emp.handle.isEmpty()) "" else handleText(emp) + "\n"
        detailInfo.text = handleLine +
            (if (emp.id == managerId()) "MANAGER — final assembly " +
                "(edit/render, one final file)\n" else "") +
            "Login: " + statusText(emp) +
            (if (emp.paused) "\nPaused — no orders will go." else "") +
            "\n" + statsText(emp)
        // Niyam: signed in to Sign-in button nahi, Open button.
        // Login nahi to bada Sign-in. Haal pakka nahi to Open +
        // Login check saath me.
        when (emp.status) {
            STATUS_LOGIN_HAI -> {
                detailMainButton.text = "Open"
                detailCheckButton.visibility = View.GONE
            }
            STATUS_LOGIN_NAHI -> {
                detailMainButton.text = "Sign in"
                detailCheckButton.visibility = View.GONE
            }
            else -> {
                detailMainButton.text = "Open"
                detailCheckButton.visibility = View.VISIBLE
            }
        }
        if (::detailSignInAgainButton.isInitialized) {
            // Login hai to Sign-in shabd kahin nahi dikhega.
            detailSignInAgainButton.visibility =
                if (emp.status == STATUS_LOGIN_HAI) View.GONE
                else View.VISIBLE
        }
        detailPauseButton.text =
            if (emp.paused) "Resume employee" else "Pause employee"
        if (::detailManagerButton.isInitialized) {
            detailManagerButton.text =
                if (emp.id == managerId()) "Remove Manager" else "Make Manager"
        }
        detailRoleInput.setText(emp.role)
        detailHandleInput.setText(emp.handle)
        detailNoteInput.setText(emp.note)
        detailNameInput.setText(emp.name)
        refreshProfilePathLabel()
        detailContainer.visibility = View.VISIBLE
    }

    private fun detailMainAction() {
        val emp = selected() ?: run {
            statusView.text = "Pick an employee first."
            return
        }
        if (emp.status == STATUS_LOGIN_NAHI) openSignIn()
        else openEmployeePage(emp, approvalMode = false, openMode = true)
    }

    private fun refreshProfilePathLabel() {
        if (::detailProfilePathLabel.isInitialized) {
            detailProfilePathLabel.text = "Current file: " + detailProfilePath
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
            displayKind(task.kind)
        taskBody.text = "Time: " + fmt.format(Date(task.timeMs)) +
            "\nType: " + task.orderType +
            "\nTo: " + task.target +
            "\nStatus: " + task.status +
            "\n\nOrder:\n" + task.order +
            "\n\nFinal answer:\n" +
            (if (task.finalText.isBlank()) "(no final answer yet)" else task.finalText) +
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
            statusView.text = "This work has no final answer."
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Past final answer", task.finalText))
        statusView.text = "Past final answer copied."
    }

    private fun shareTaskFinal() {
        val task = openTask() ?: return
        if (task.finalText.isBlank()) {
            statusView.text = "No final answer to share."
            return
        }
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Muse Team final answer")
                putExtra(Intent.EXTRA_TEXT, task.finalText)
            }
            startActivity(Intent.createChooser(intent, "Share final answer"))
        } catch (e: Exception) {
            statusView.text = "Share page did not open: " +
                (e.message ?: "no reason given")
        }
    }

    // Wahi order dobara chalao, usi tareeke se jis se pehle gaya tha.
    private fun runTaskAgain() {
        val task = openTask() ?: return
        if (updateDownloading) {
            statusView.text = "Update download ho raha hai, thoda ruko."
            return
        }
        closeTaskPage()
        when (task.kind) {
            "Master order", "Boss order" -> {
                openBossChat()
                bossInput.setText(task.order)
                bossInput.setSelection(bossInput.text.length)
                bossStatusLabel.text = "Tap Send to give this work to the Boss again."
            }
            "Order to everyone", "Order to all" -> {
                showTab("kaam")
                orderInput.setText(task.order)
                setOrderType(task.orderType)
                sendToAll()
            }
            "Batch order" -> {
                showTab("kaam")
                orderInput.setText(task.order)
                setOrderType(task.orderType)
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
                showTab("kaam")
                orderInput.setText(task.order)
                setOrderType(task.orderType)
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
            statusView.text = "Write the follow-up first."
            return
        }
        val emp = employeeById(task.empId) ?: selected()
        if (emp == null) {
            statusView.text = "Employee not found. Pick an employee in Team, " +
                "then send a new order from Work."
            return
        }
        if (emp.paused) {
            statusView.text = emp.name + " is paused. First resume them from the employee page" +
                ", then the follow-up will go."
            return
        }
        if (emp.sessionId.isNullOrEmpty()) {
            statusView.text = emp.name + " has no old chat, so " +
                "the follow-up cannot go. Send a new order from Work."
            return
        }
        closeTaskPage()
        showTab("kaam")
        addTask("Follow-up", emp.name, text, emp.id, task.orderType)
        if (!enqueue(listOf(makeJob(emp, text, tag = "direct",
                orderType = task.orderType)))) {
            updateActiveTask("failed — did not start", terminal = true)
        }
    }

    // Choice ke option button: tap karne par wohi jawab employee ko
    // usi chat me jata hai.
    private fun renderChoiceButtons(
        container: LinearLayout, empId: String, choices: List<String>
    ) {
        container.removeAllViews()
        if (choices.isEmpty()) return
        container.addView(label("A choice came — tap one option, " +
            "that answer will go to the employee:", 16f, colInk))
        for (choice in choices) {
            val b = button(choice, track = false) {
                val emp = employeeById(empId) ?: selected()
                if (emp == null) {
                    statusView.text = "Employee not found. Pick one in Team."
                    return@button
                }
                if (updateDownloading) {
                    statusView.text = "Update download ho raha hai, thoda ruko."
                    return@button
                }
                if (emp.paused) {
                    statusView.text = emp.name + " is paused. Resume them first, " +
                        "then the answer will go."
                    return@button
                }
                closeTaskPage()
                showTab("kaam")
                choiceContainer.removeAllViews()
                addTask("Follow-up", emp.name, choice, emp.id, "Chat")
                if (!enqueue(listOf(makeJob(emp, choice, tag = "direct")))) {
                    updateActiveTask("failed — did not start", terminal = true)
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
        STATUS_LOGIN_HAI -> "signed in"
        STATUS_LOGIN_NAHI -> "not signed in"
        else -> "sign-in not sure — tap Check sign-in"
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
                name = "First account",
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
                    status = o.optString("status", STATUS_UNKNOWN)
                        .let { st ->
                            // Session bacha hai matlab login tha:
                            // purani galat jaanch ka "not signed in"
                            // mat dikhao, Open + check aayega.
                            if (st == STATUS_LOGIN_NAHI &&
                                !o.isNull("session") &&
                                o.optString("session").isNotEmpty())
                                STATUS_UNKNOWN else st
                        },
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
                "No worker yet. Tap \"Add worker\" below, add a name, " +
                    "then sign them in.", 16f, colInk))
        }
        for (emp in employees) {
            val isSelected = emp.id == selectedId
            // Card: avatar, naam, login haal, Open/Sign in button.
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                background = cardBackground(
                    if (isSelected) colAccentSoft else colCard,
                    colBorder, 1)
                isClickable = true
                isFocusable = true
                setOnClickListener { openEmployeeDetail(emp) }
            }
            card.addView(avatarView(emp, 48))
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, dp(10), 0)
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            texts.addView(label(
                emp.name + if (isSelected) "  (selected)" else "",
                18f, colInk).apply {
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, 0, 0, dp(2))
            })
            texts.addView(label(
                (if (emp.id == managerId()) "MANAGER  •  " else "") +
                    "Login: " + statusText(emp) +
                    if (emp.paused) "  •  Paused" else ""
            ).apply {
                setPadding(0, 0, 0, 0)
                if (emp.id == managerId()) {
                    setCompoundDrawables(
                        icon(R.drawable.ic_manager, colAccent, 16),
                        null, null, null)
                    compoundDrawablePadding = dp(6)
                }
            })
            card.addView(texts)
            // Signed in: sirf Open. Not signed in: sirf Sign in.
            val openBtn = if (emp.status == STATUS_LOGIN_NAHI) {
                button("Sign in", track = false, primary = true) {
                    selectedId = emp.id
                    saveEmployees()
                    openSignIn()
                }
            } else {
                button("Open", track = false, primary = true,
                    iconRes = R.drawable.ic_open) {
                    selectedId = emp.id
                    saveEmployees()
                    openEmployeePage(emp, approvalMode = false, openMode = true)
                }
            }
            openBtn.minHeight = dp(48)
            openBtn.textSize = 15f
            card.addView(openBtn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(12)
            listContainer.addView(card, lp)
        }
        refreshBossCard()
        refreshManagerLabel()
        refreshSetupGuide()
        refreshActionStates()
    }

    private fun setHandleSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pick an employee first."
            return
        }
        var handle = detailHandleInput.text.toString().trim()
        if (handle.startsWith("@")) handle = handle.substring(1).trim()
        if (handle.isNotEmpty()) {
            val okChars = handle.all {
                it.isLetterOrDigit() || it == '_' || it == '.' || it == '-'
            }
            if (!okChars || handle.length > 30) {
                statusView.text = "Handle can only have letters, numbers, _ . - , " +
                    "up to 30 characters. E.g. mh12."
                return
            }
            if (employees.any {
                    it.id != emp.id && it.handle.equals(handle, ignoreCase = true)
                }) {
                statusView.text = "This handle belongs to another employee. Pick another."
                return
            }
        }
        emp.handle = handle
        saveEmployees()
        openEmployeeDetail(emp)
        statusView.text = if (handle.isEmpty()) emp.name + " handle removed."
            else emp.name + " handle saved: @" + handle
    }

    private fun togglePauseSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pick an employee first."
            return
        }
        emp.paused = !emp.paused
        saveEmployees()
        refreshList()
        openEmployeeDetail(emp)
        statusView.text = if (emp.paused) {
            emp.name + " is paused. No orders will go; in all/batch/" +
                "master they will be skipped."
        } else {
            emp.name + " is resumed. Orders can go now."
        }
    }

    private fun setNoteSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pick an employee from the list first."
            return
        }
        emp.note = detailNoteInput.text.toString().trim()
        saveEmployees()
        openEmployeeDetail(emp)
        statusView.text = if (emp.note.isEmpty()) emp.name + " note removed."
            else emp.name + " note saved. It will join every order."
    }

    // Employee of note order/subtask ke upar hidayat bankar judti hai.
    private fun withNote(emp: Employee, order: String): String =
        if (emp.note.isBlank()) order
        else "[Employee note — always remember: " + emp.note + "]\n\n" + order

    private fun makeJob(emp: Employee, order: String, tag: String = "direct",
                        attachFile: Boolean = false,
                        orderType: String = "Chat"): Job =
        Job(emp.id, withNote(emp, typePrefix(orderType) + order),
            probeOnly = false, tag = tag,
            fileName = if (attachFile) pendingFileName else "",
            fileMime = if (attachFile) pendingFileMime else "",
            filePath = if (attachFile) pendingFilePath else "",
            fileSize = if (attachFile) pendingFileSize else 0L)

    // ---------- BOSS (Gemini) ----------

    private fun managerId(): String? =
        bossPrefs().getString(KEY_MANAGER, null)
    private fun manager(): Employee? = employeeById(managerId())
    private fun managerReady(): Boolean {
        val m = manager() ?: return false
        return m.status != STATUS_LOGIN_NAHI && !m.paused
    }
    private fun toggleManagerSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pick a worker first."
            return
        }
        if (managerId() == emp.id) {
            bossPrefs().edit().remove(KEY_MANAGER).apply()
            statusView.text = emp.name + " is no longer Manager. " +
                "Choose a Manager before file work."
        } else {
            bossPrefs().edit().putString(KEY_MANAGER, emp.id).apply()
            statusView.text = emp.name + " is now Manager. Raw parts " +
                "will go to " + emp.name + " for final assembly."
        }
        refreshList()
        openEmployeeDetail(emp)
    }
    private fun refreshManagerLabel() {
        if (!::managerLabel.isInitialized) return
        val m = manager()
        managerLabel.text = when {
            m == null -> "Manager: not chosen. Tap a worker and tap " +
                "\"Make Manager\" — the Manager edits/renders and " +
                "makes one final file."
            m.paused -> "Manager: " + m.name + " (paused — resume " +
                "them before file work)"
            m.status == STATUS_LOGIN_NAHI -> "Manager: " + m.name +
                " (not signed in — sign in before file work)"
            else -> "Manager: " + m.name +
                " — raw parts go here for final assembly."
        }
        managerLabel.setCompoundDrawables(
            icon(R.drawable.ic_manager, colAccent, 18), null, null, null)
        managerLabel.compoundDrawablePadding = dp(8)
    }

    private data class GeminiResult(
        val ok: Boolean, val text: String = "", val model: String = "",
        val slot: Int = 0, val errorKind: String = "", val errorMsg: String = ""
    )

    private fun bossPrefs() = getSharedPreferences(PREFS, MODE_PRIVATE)

    private fun refreshBossCard() {
        if (!::bossPillStatus.isInitialized) return
        val ready = geminiReadyCount()
        val model = bossPrefs().getString(KEY_GEMINI_MODEL, "") ?: ""
        bossPillStatus.text = when {
            ready > 0 -> "Ready"
            geminiAddedCount() > 0 -> "Limit finished"
            else -> "No key"
        }
        bossPillModel.text = if (model.isEmpty())
            "Best model \u00b7 Auto switch" else model
        bossPillKeys.text = ready.toString() +
            if (ready == 1) " key ready" else " keys ready"
        if (::apiKeysSummary.isInitialized) {
            apiKeysSummary.text = "Gemini \u00b7 " + ready +
                " of 10 ready \u00b7 tap to open"
        }
    }

    // Key phone me bandh kar rakhi jati hai (Android Keystore AES/GCM).
    // Backup/log/chat me kabhi nahi jati.
    private fun geminiSecretKey(): javax.crypto.SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry)
            ?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        return gen.generateKey()
    }

    private fun encryptGeminiKey(key: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, geminiSecretKey())
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val data = Base64.encodeToString(
            cipher.doFinal(key.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        return iv + ":" + data
    }

    private fun decryptGeminiKey(stored: String): String = try {
        val parts = stored.split(":", limit = 2)
        if (parts.size != 2) "" else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, geminiSecretKey(),
                GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            String(cipher.doFinal(
                Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
        }
    } catch (e: Exception) {
        ""
    }

    private fun geminiKeyAt(slot: Int): String {
        geminiKeyCache[slot]?.let { return it }
        val stored = bossPrefs().getString(KEY_GEMINI_PREFIX + slot, null)
            ?: return ""
        // Aage-peeche ki khaali jagah/newline khud saaf.
        val key = decryptGeminiKey(stored).replace(Regex("\\s+"), "")
        if (key.isNotEmpty()) geminiKeyCache[slot] = key
        return key
    }

    private fun geminiSlotState(slot: Int): String {
        val stored = bossPrefs().getString(KEY_GEMINI_PREFIX + slot, null)
        if (stored.isNullOrEmpty()) return "empty"
        val state = bossPrefs().getString(
            KEY_GEMINI_STATE_PREFIX + slot, "") ?: ""
        if (state in setOf("wrong", "limit", "model")) return state
        return if (geminiKeyAt(slot).isEmpty()) "wrong" else "ready"
    }

    private fun geminiSlotReason(slot: Int): String =
        bossPrefs().getString(KEY_GEMINI_REASON_PREFIX + slot, "") ?: ""

    private fun setGeminiSlotState(slot: Int, state: String, reason: String) {
        val edit = bossPrefs().edit()
        if (state.isEmpty()) edit.remove(KEY_GEMINI_STATE_PREFIX + slot)
        else edit.putString(KEY_GEMINI_STATE_PREFIX + slot, state)
        if (reason.isEmpty()) edit.remove(KEY_GEMINI_REASON_PREFIX + slot)
        else edit.putString(KEY_GEMINI_REASON_PREFIX + slot, reason.take(400))
        edit.apply()
    }

    private fun geminiReadyCount(): Int =
        (1..10).count { geminiSlotState(it) == "ready" }

    private fun geminiAddedCount(): Int =
        (1..10).count { geminiSlotState(it) != "empty" }

    private fun markGeminiWrong(slot: Int, reason: String = "") {
        setGeminiSlotState(slot, "wrong",
            reason.ifEmpty { "Gemini said this key is not valid." })
    }

    private fun markGeminiLimit(slot: Int, model: String) {
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        bossPrefs().edit()
            .putString(KEY_GEMINI_LIMIT_PREFIX + slot + "_" + model, today)
            .apply()
    }

    private fun geminiLimitedToday(slot: Int, model: String): Boolean {
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        return bossPrefs().getString(
            KEY_GEMINI_LIMIT_PREFIX + slot + "_" + model, "") == today
    }

    // Ek baar purane galat nishan saaf karo: pehle har 429 ko poore
    // din ka limit maan liya jata tha, aur 403 par key "wrong" ho jati
    // thi. Key khud bachi rehti hai, sirf nishan hat-te hain.
    private fun migrateGeminiMarksOnce() {
        val prefs = bossPrefs()
        if (prefs.getBoolean("gemini_marks_fix_v15", false)) return
        val edit = prefs.edit()
        for (key in prefs.all.keys) {
            if (key.startsWith(KEY_GEMINI_LIMIT_PREFIX) ||
                key.startsWith(KEY_GEMINI_STATE_PREFIX) ||
                key.startsWith(KEY_GEMINI_REASON_PREFIX)) {
                edit.remove(key)
            }
        }
        edit.putBoolean("gemini_marks_fix_v15", true).apply()
    }

    // Koi key + model asal me chal sakta hai ya nahi.
    private fun geminiUsable(): Boolean {
        for (slot in 1..10) {
            val state = geminiSlotState(slot)
            if (state != "ready" && state != "model") continue
            for (model in GEMINI_MODELS) {
                if (!geminiLimitedToday(slot, model)) return true
            }
        }
        return false
    }

    private fun geminiNoUsableMessage(): String = when {
        geminiAddedCount() == 0 ->
            "No Gemini API key yet. Add a key from Google AI Studio first."
        geminiReadyCount() == 0 ->
            "No working key right now. Open Settings, API Keys — " +
                "each slot shows Ready / Wrong key / Limit finished " +
                "with the exact reason. Tap Test or paste a key again."
        else ->
            "Every saved key hit its daily limit on every model. " +
                "Add another key, or try tomorrow."
    }

    // 429 hamesha din ka limit nahi hota: minute wala limit bhi 429
    // deta hai. Sirf jab Gemini khud per-day bole tab din ka mano.
    private fun geminiIsDailyLimit(err: String): Boolean {
        val e = err.lowercase()
        return e.contains("perday") || e.contains("per day") ||
            e.contains("daily") || e.contains("requestsperday")
    }

    private fun geminiKeyLooksWrong(err: String): Boolean {
        val e = err.lowercase()
        return e.contains("api key not valid") ||
            e.contains("api_key_invalid") ||
            e.contains("invalid api key") ||
            e.contains("api key expired")
    }

    private fun openApiKeys() {
        refreshApiKeys()
        apiKeysContainer.visibility = View.VISIBLE
    }

    private fun closeApiKeys() {
        if (::apiKeysContainer.isInitialized) {
            apiKeysContainer.visibility = View.GONE
        }
        refreshBossCard()
        refreshSetupGuide()
    }

    private fun refreshApiKeys() {
        if (!::apiKeysList.isInitialized) return
        apiKeysList.removeAllViews()
        for (slot in 1..10) {
            val state = geminiSlotState(slot)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(12))
                background = cardBackground(colCard, colBorder)
            }
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val keyIcon = ImageView(this).apply {
                setImageDrawable(icon(R.drawable.ic_key,
                    if (state == "ready") colAccent else colMuted, 22))
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
            }
            head.addView(keyIcon)
            head.addView(label("Key " + slot, 17f, colInk).apply {
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(8), 0, 0, 0)
            })
            card.addView(head)
            val reason = geminiSlotReason(slot)
            val statusLine = when (state) {
                "ready" -> "Ready  •  •••••••• saved on this phone" +
                    if (reason.isNotEmpty()) "\n" + reason else ""
                "limit" -> "Limit finished  •  •••••••• saved" +
                    if (reason.isNotEmpty()) "\n" + reason
                    else "\nAdd another key or try tomorrow."
                "wrong" -> "Wrong key — edit it or remove it" +
                    if (reason.isNotEmpty()) "\n" + reason else ""
                "model" -> "Model not available on this key" +
                    if (reason.isNotEmpty()) "\n" + reason else ""
                else -> "Not added"
            }
            card.addView(label(statusLine).apply {
                setCompoundDrawables(icon(
                    when (state) {
                        "ready" -> R.drawable.ic_check
                        "empty" -> R.drawable.ic_add
                        else -> R.drawable.ic_warning
                    },
                    if (state == "ready") colAccent else colMuted, 16),
                    null, null, null)
                compoundDrawablePadding = dp(6)
            })
            if (state == "empty") {
                card.addView(row(button("Add / Paste key", track = false,
                    primary = true, iconRes = R.drawable.ic_add) {
                    editGeminiKey(slot)
                }))
            } else {
                card.addView(row(
                    button("Edit", track = false) { editGeminiKey(slot) },
                    button("Test", track = false,
                        iconRes = R.drawable.ic_check) { testGeminiKey(slot) },
                    button("Remove", track = false,
                        iconRes = R.drawable.ic_trash) {
                        removeGeminiKey(slot)
                    }.also { it.setTextColor(colDanger) }
                ))
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(12)
            apiKeysList.addView(card, lp)
        }
        refreshBossCard()
    }

    private fun editGeminiKey(slot: Int) {
        val field = EditText(this).apply {
            hint = "Paste Gemini API key"
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        AlertDialog.Builder(this)
            .setTitle("Key " + slot)
            .setMessage("Paste the Gemini API key from Google AI Studio. " +
                "It will be saved only on this phone, locked. " +
                "Never send a key in chat.")
            .setView(field)
            .setPositiveButton("Save key") { _, _ ->
                // Paste me aayi khaali jagah/newline khud saaf ho jati hai.
                val key = field.text.toString().replace(Regex("\\s+"), "")
                if (key.length < 10) {
                    statusView.text = "That does not look like a key. " +
                        "Paste the full key and save again."
                    return@setPositiveButton
                }
                try {
                    geminiKeyCache.remove(slot)
                    val saveEdit = bossPrefs().edit()
                        .putString(KEY_GEMINI_PREFIX + slot,
                            encryptGeminiKey(key))
                        .remove(KEY_GEMINI_STATE_PREFIX + slot)
                        .remove(KEY_GEMINI_REASON_PREFIX + slot)
                    for (model in GEMINI_MODELS) {
                        saveEdit.remove(
                            KEY_GEMINI_LIMIT_PREFIX + slot + "_" + model)
                    }
                    saveEdit.apply()
                    statusView.text = "Key " + slot + " saved on this phone. " +
                        "Tap Test to check it."
                } catch (e: Exception) {
                    statusView.text = "Key could not be saved on this phone. " +
                        "Try again."
                }
                refreshApiKeys()
                refreshSetupGuide()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun removeGeminiKey(slot: Int) {
        AlertDialog.Builder(this)
            .setTitle("Remove Key " + slot + "?")
            .setMessage("This key will leave the phone. You can add it again later.")
            .setPositiveButton("Yes, remove") { _, _ ->
                geminiKeyCache.remove(slot)
                val edit = bossPrefs().edit()
                    .remove(KEY_GEMINI_PREFIX + slot)
                    .remove(KEY_GEMINI_STATE_PREFIX + slot)
                    .remove(KEY_GEMINI_REASON_PREFIX + slot)
                for (model in GEMINI_MODELS) {
                    edit.remove(KEY_GEMINI_LIMIT_PREFIX + slot + "_" + model)
                }
                edit.apply()
                refreshApiKeys()
                refreshSetupGuide()
                statusView.text = "Key " + slot + " removed."
            }
            .setNegativeButton("No", null)
            .show()
    }

    // Asal test: sirf key hai ya nahi nahi, asal jawab mang kar dekho.
    // Exact wajah slot par likhi jati hai: wrong / limit / model /
    // internet. Galat key Boss chat ko nahi rokti — app agli key par
    // khud jata hai.
    private fun testGeminiKey(slot: Int) {
        val key = geminiKeyAt(slot)
        if (key.isEmpty()) {
            setGeminiSlotState(slot, "wrong",
                "Key could not be read on this phone. Paste it again.")
            statusView.text = "Key " + slot + " could not be read. " +
                "Edit it and paste the key again."
            refreshApiKeys()
            return
        }
        statusView.text = "Testing Key " + slot + " (real reply test)..."
        setGeminiSlotState(slot, "", "Testing...")
        refreshApiKeys()
        Thread {
            val body = JSONObject()
                .put("contents", JSONArray().put(
                    JSONObject().put("role", "user").put("parts",
                        JSONArray().put(JSONObject()
                            .put("text", "Reply with only: OK")))))
                .toString()
            var state = ""
            var reason = ""
            var lastErr = ""
            var lastCode = 0
            var sawLimit = false
            var sawModel = false
            for (model in GEMINI_FAST_MODELS) {
                val (code, resp) = geminiHttp(
                    "https://generativelanguage.googleapis.com/v1beta/models/" +
                        model + ":generateContent", key, body,
                    connectMs = 6000, readMs = 20000)
                lastCode = code
                if (code == 200) {
                    state = ""
                    reason = "Works · " + model
                    bossPrefs().edit()
                        .putString(KEY_GEMINI_MODEL, model)
                        .putInt(KEY_GEMINI_SLOT, slot).apply()
                    break
                }
                val err = geminiErrorText(resp)
                lastErr = err
                when {
                    code == 429 -> {
                        sawLimit = true
                        if (geminiIsDailyLimit(err)) {
                            markGeminiLimit(slot, model)
                        }
                    }
                    code == 404 -> sawModel = true
                    code == 401 ||
                        ((code == 400 || code == 403) &&
                            geminiKeyLooksWrong(err)) -> {
                        state = "wrong"
                        reason = "Wrong key. Gemini: " + err
                        break
                    }
                    code == 403 -> sawModel = true
                    code == -1 || code == -2 -> {
                        state = ""
                        reason = "Internet problem during test: " + err +
                            " — check internet and tap Test again."
                        break
                    }
                    code == 400 -> {
                        state = "wrong"
                        reason = "Gemini refused the test (status 400): " + err
                        break
                    }
                    else -> { }
                }
            }
            if (state.isEmpty() && reason.isEmpty()) {
                when {
                    sawLimit -> {
                        state = "limit"
                        reason = "Limit finished on every model tried. " +
                            "Gemini: " + lastErr
                    }
                    sawModel -> {
                        state = "model"
                        reason = "No model available on this key. " +
                            "Gemini: " + lastErr
                    }
                    else -> {
                        state = ""
                        reason = "Test did not finish (status " + lastCode +
                            "). Gemini: " + lastErr
                    }
                }
            }
            val finalState = state
            val finalReason = reason
            runOnUiThread {
                setGeminiSlotState(slot, finalState, finalReason)
                statusView.text = "Key " + slot + ": " + finalReason
                refreshApiKeys()
                refreshBossCard()
            }
        }.start()
    }

    // Gemini REST call. Key header me jati hai, URL/log me kabhi nahi.
    // -1 = internet, -2 = time khatm (agla model/key turant try ho).
    private fun geminiHttp(url: String, key: String,
                           bodyJson: String?,
                           connectMs: Int = 6000,
                           readMs: Int = 45000,
                           onPartial: ((String) -> Unit)? = null):
            Pair<Int, String> {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(url).openConnection() as HttpURLConnection
            geminiConnection = connection
            connection.connectTimeout = connectMs
            connection.readTimeout = readMs
            connection.setRequestProperty("x-goog-api-key", key)
            if (bodyJson != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use {
                    it.write(bodyJson.toByteArray(Charsets.UTF_8))
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream
                else connection.errorStream
            if (onPartial != null && code in 200..299 && stream != null) {
                // Streaming: jawab tukdo me aata dikhe, intezaar kam lage.
                val full = StringBuilder()
                stream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        val trimmed = line.trim()
                        if (!trimmed.startsWith("data:")) continue
                        val json = trimmed.removePrefix("data:").trim()
                        if (json.isEmpty() || json == "[DONE]") continue
                        try {
                            val cand = JSONObject(json)
                                .optJSONArray("candidates")?.optJSONObject(0)
                            val respParts = cand?.optJSONObject("content")
                                ?.optJSONArray("parts")
                            if (respParts != null) {
                                for (i in 0 until respParts.length()) {
                                    full.append(respParts.optJSONObject(i)
                                        ?.optString("text") ?: "")
                                }
                            }
                        } catch (e: Exception) {
                            // Aadha tukda ignore, agla aayega.
                        }
                        if (full.isNotEmpty()) onPartial(full.toString())
                    }
                }
                code to full.toString()
            } else {
                val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
                code to text
            }
        } catch (e: java.net.SocketTimeoutException) {
            -2 to "time finished waiting for Gemini"
        } catch (e: Exception) {
            -1 to (e.message ?: "internet problem")
        } finally {
            if (geminiConnection === connection) geminiConnection = null
            connection?.disconnect()
        }
    }

    private fun geminiErrorText(body: String): String = try {
        JSONObject(body).optJSONObject("error")?.optString("message") ?: body
    } catch (e: Exception) {
        body
    }.take(300)

    // Best model pehle, phir agla best; limit par agla model/key.
    // 429 ko bina saboot din ka limit nahi mante, aur aakhir me exact
    // wajah Gemini ke shabdon me dikhti hai — generic jhooth nahi.
    private fun geminiCall(prompt: String, fileName: String = "",
                           fileMime: String = "",
                           fileB64: String = "",
                           fileSize: Long = 0,
                           zipList: String = "",
                           fastChat: Boolean = false,
                           onPartial: ((String) -> Unit)? = null):
            GeminiResult {
        val parts = JSONArray()
        var fullPrompt = prompt
        if (fileName.isNotEmpty()) {
            val inlineMime = when {
                fileMime.startsWith("image/") -> fileMime
                fileMime == "application/pdf" -> fileMime
                fileMime in setOf("audio/wav", "audio/x-wav",
                    "audio/mpeg", "audio/mp3", "audio/ogg",
                    "audio/aac", "audio/flac", "audio/mp4",
                    "video/mp4", "video/mpeg", "video/quicktime",
                    "video/webm", "video/x-msvideo") -> fileMime
                else -> ""
            }
            if (inlineMime.isNotEmpty() && fileB64.isNotEmpty()) {
                parts.put(JSONObject().put("inline_data", JSONObject()
                    .put("mime_type", inlineMime).put("data", fileB64)))
                fullPrompt += "\n\nAttached file: " + fileName +
                    " (sent with this message)."
            } else if (fileB64.isNotEmpty() &&
                (fileMime.startsWith("text/") ||
                fileMime in setOf("application/json",
                    "application/xml", "application/javascript"))) {
                val text = try {
                    String(Base64.decode(fileB64, Base64.DEFAULT),
                        Charsets.UTF_8).take(100000)
                } catch (e: Exception) {
                    ""
                }
                fullPrompt += "\n\nAttached file: " + fileName +
                    "\n--- file text start ---\n" + text +
                    "\n--- file text end ---"
            } else {
                // Zip/doc/binary: Boss khud nahi khol sakta, jhooth
                // mat bolo. Asal file plan ke baad worker/Manager ko
                // jayegi; Boss usi hisab se plan banaye.
                val entries = zipList
                fullPrompt += "\n\nAttached file: " + fileName +
                    " (" + fileSizeText(fileSize) + ", " + fileMime +
                    "). You cannot open this file " +
                    "yourself. The real file will go to the workers " +
                    "and Manager with the plan, so make the plan " +
                    "around it and never claim you read it." +
                    if (entries.isNotEmpty())
                        "\nFiles inside the zip: " + entries else ""
            }
        }
        parts.put(JSONObject().put("text", fullPrompt))
        val body = JSONObject()
            .put("contents", JSONArray().put(
                JSONObject().put("role", "user").put("parts", parts)))
            .toString()
        var attempts = 0
        var limitHits = 0
        var dailyLimitHits = 0
        var preLimited = 0
        var wrongHits = 0
        var lastError = ""
        var lastCode = 0
        var lastModel = ""
        var stopAll = false
        val wrongSlots = mutableSetOf<Int>()
        // Aam chat: tez model pehle. Bada kaam/plan: best model pehle.
        val models = if (fastChat) GEMINI_FAST_MODELS else GEMINI_MODELS
        // Jo key pichhli baar chali thi wahi pehle — ghumne me time nahi.
        val lastSlot = bossPrefs().getInt(KEY_GEMINI_SLOT, 0)
        val slots = (listOf(lastSlot) + (1..10).toList())
            .filter { it in 1..10 }.distinct()
        val startedAt = System.currentTimeMillis()
        val deadlineMs = if (fastChat) 40000L else 100000L
        for (model in models) {
            if (stopAll || bossStopRequested ||
                Thread.currentThread().isInterrupted) break
            for (slot in slots) {
                if (stopAll || bossStopRequested ||
                    Thread.currentThread().isInterrupted) break
                if (System.currentTimeMillis() - startedAt > deadlineMs) {
                    stopAll = true
                    break
                }
                if (slot in wrongSlots) continue
                val slotState = geminiSlotState(slot)
                if (slotState != "ready" && slotState != "model") continue
                if (geminiLimitedToday(slot, model)) {
                    preLimited++
                    continue
                }
                val key = geminiKeyAt(slot)
                if (key.isEmpty()) continue
                attempts++
                val streaming = onPartial != null
                val (code, respBody) = geminiHttp(
                    "https://generativelanguage.googleapis.com/v1beta/models/" +
                        model + if (streaming)
                            ":streamGenerateContent?alt=sse"
                        else ":generateContent", key, body,
                    connectMs = 6000,
                    readMs = if (fastChat) 20000 else 45000,
                    onPartial = onPartial)
                if (code == 200) {
                    val text = if (streaming) respBody else try {
                        val cand = JSONObject(respBody)
                            .optJSONArray("candidates")?.optJSONObject(0)
                        val respParts = cand?.optJSONObject("content")
                            ?.optJSONArray("parts")
                        val sb = StringBuilder()
                        if (respParts != null) {
                            for (i in 0 until respParts.length()) {
                                sb.append(respParts.optJSONObject(i)
                                    ?.optString("text") ?: "")
                            }
                        }
                        sb.toString()
                    } catch (e: Exception) {
                        ""
                    }
                    if (text.isNotBlank()) {
                        bossPrefs().edit()
                            .putString(KEY_GEMINI_MODEL, model)
                            .putInt(KEY_GEMINI_SLOT, slot).apply()
                        setGeminiSlotState(slot, "", "Works · " + model)
                        return GeminiResult(true, text.trim(), model, slot)
                    }
                    lastError = "Boss sent an empty reply."
                    lastCode = code
                    lastModel = model
                    continue
                }
                if (bossStopRequested ||
                    Thread.currentThread().isInterrupted) {
                    return GeminiResult(false, errorKind = "stopped",
                        errorMsg = "Stopped.")
                }
                val err = geminiErrorText(respBody)
                lastError = err
                lastCode = code
                lastModel = model
                when {
                    code == 429 -> {
                        limitHits++
                        if (geminiIsDailyLimit(err)) {
                            dailyLimitHits++
                            markGeminiLimit(slot, model)
                            if (GEMINI_MODELS.all {
                                    geminiLimitedToday(slot, it) }) {
                                setGeminiSlotState(slot, "limit",
                                    "Daily limit finished on every " +
                                        "model. Gemini: " + err)
                            }
                        }
                        // Minute wala limit: din ka nishan nahi, agla
                        // model/key try hoga.
                    }
                    code == 404 -> {
                        // Model nahi mila: is model par baaki key ghumana
                        // bekaar hai, seedha agla best model.
                        break
                    }
                    code == 401 ||
                        ((code == 400 || code == 403) &&
                            geminiKeyLooksWrong(err)) -> {
                        wrongHits++
                        wrongSlots.add(slot)
                        markGeminiWrong(slot, "Wrong key. Gemini: " + err)
                    }
                    code == -2 -> {
                        // Time khatm: is model par ruko mat, agla try karo.
                        break
                    }
                    code == 403 -> {
                        // Model ki permission dikkat ho sakti hai, key
                        // galat pakka nahi: agla model try karo.
                        break
                    }
                    code == 400 -> {
                        stopAll = true
                    }
                    code == -1 -> {
                        stopAll = true
                    }
                    else -> break
                }
            }
        }
        val exact = if (lastError.isNotEmpty())
            "\nExact reason from Gemini (" + lastModel +
                ", status " + lastCode + "): " + lastError else ""
        return when {
            attempts == 0 && preLimited > 0 -> GeminiResult(false,
                errorKind = "limit",
                errorMsg = "Every saved key hit its daily limit on " +
                    "every model. Add another key, or try tomorrow.")
            attempts > 0 && limitHits == attempts &&
                dailyLimitHits == attempts -> GeminiResult(false,
                errorKind = "limit",
                errorMsg = "All keys reached today's daily limit on " +
                    "every model. Add another key, or try tomorrow." +
                    exact)
            attempts > 0 && limitHits == attempts -> GeminiResult(false,
                errorKind = "limit",
                errorMsg = "Gemini limit hit on every model and key " +
                    "just now. This may be a per-minute limit — wait " +
                    "a little and try again, or add another key." + exact)
            wrongHits > 0 && limitHits == 0 && lastCode != 400 &&
                lastCode != -1 -> GeminiResult(false,
                errorKind = "wrong",
                errorMsg = "The saved key looks wrong. Open Settings, " +
                    "API Keys, tap Test, or paste the key again." + exact)
            else -> GeminiResult(false, errorKind = "fail",
                errorMsg = "Boss could not reply" +
                    (if (lastCode != 0) " (status " + lastCode + ")"
                    else "") + ". " +
                    (if (lastCode == -1)
                        "Check internet and try again."
                    else "Try again.") + exact)
        }
    }

    // ---------- Boss chat ----------

    private fun activeBossSession(): BossSession? =
        bossSessions.firstOrNull { it.id == activeBossSessionId }

    private fun loadBossChat() {
        val raw = bossPrefs().getString(KEY_BOSS_CHATS, null)
        if (raw != null) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val msgs = mutableListOf<Pair<String, String>>()
                    val ma = o.optJSONArray("messages")
                    if (ma != null) for (j in 0 until ma.length()) {
                        val m = ma.optJSONObject(j) ?: continue
                        val role = m.optString("role")
                        val text = m.optString("text")
                        if (role.isNotEmpty() && text.isNotEmpty()) {
                            msgs.add(role to text)
                        }
                    }
                    bossSessions.add(BossSession(
                        o.optString("id").ifEmpty {
                            "chat" + System.currentTimeMillis() + i },
                        o.optString("title").ifEmpty { "Chat" },
                        o.optBoolean("pinned"), o.optBoolean("archived"),
                        o.optString("folder").ifEmpty { "Work" },
                        o.optLong("updated"), msgs))
                }
            } catch (e: Exception) {
                bossSessions.clear()
            }
        }
        if (bossSessions.isEmpty()) {
            // Purani ek chat bache: boss_chat_v1 se Main chat banao.
            val msgs = mutableListOf<Pair<String, String>>()
            val old = bossPrefs().getString(KEY_BOSS_CHAT, null)
            if (old != null) {
                try {
                    val arr = JSONArray(old)
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val role = o.optString("role")
                        val text = o.optString("text")
                        if (role.isNotEmpty() && text.isNotEmpty()) {
                            msgs.add(role to text)
                        }
                    }
                } catch (e: Exception) { msgs.clear() }
            }
            bossSessions.add(BossSession("main", "Main chat", false,
                false, "Work", System.currentTimeMillis(), msgs))
        }
        activeBossSessionId = bossPrefs().getString(KEY_BOSS_ACTIVE, null)
            ?.takeIf { id -> bossSessions.any { it.id == id } }
            ?: bossSessions.maxByOrNull { it.updated }?.id ?: "main"
        bossChat.clear()
        activeBossSession()?.let { bossChat.addAll(it.messages) }
        while (bossChat.size > 100) bossChat.removeAt(0)
    }

    private fun saveBossSessions() {
        val arr = JSONArray()
        for (sess in bossSessions.take(60)) {
            val ma = JSONArray()
            for ((role, text) in sess.messages.takeLast(100)) {
                ma.put(JSONObject().put("role", role).put("text", text))
            }
            arr.put(JSONObject().put("id", sess.id)
                .put("title", sess.title).put("pinned", sess.pinned)
                .put("archived", sess.archived).put("folder", sess.folder)
                .put("updated", sess.updated).put("messages", ma))
        }
        bossPrefs().edit().putString(KEY_BOSS_CHATS, arr.toString())
            .putString(KEY_BOSS_ACTIVE, activeBossSessionId).apply()
    }

    private fun saveBossChat() {
        val sess = activeBossSession() ?: return
        sess.messages.clear()
        sess.messages.addAll(bossChat.takeLast(100))
        sess.updated = System.currentTimeMillis()
        if (sess.title == "New chat" || sess.title == "Main chat") {
            bossChat.firstOrNull { it.first == "user" }?.second
                ?.lineSequence()?.firstOrNull()?.take(42)
                ?.takeIf { it.isNotBlank() }?.let { sess.title = it }
        }
        saveBossSessions()
    }

    // ---------- Boss three-dot menu ----------
    private fun openBossMenu() {
        renderBossMenu()
        bossMenuContainer.visibility = View.VISIBLE
    }

    private fun closeBossMenu() {
        if (::bossMenuContainer.isInitialized) {
            bossMenuContainer.visibility = View.GONE
        }
    }

    private fun switchBossChat(sess: BossSession) {
        if (bossBusy) {
            bossStatusLabel.text = "Bro, Boss jawab de raha hai — " +
                "ek pal ruko, phir chat badlo. Background kaam " +
                "chal raha ho to bhi chat badal sakte ho."
            return
        }
        saveBossChat()
        activeBossSessionId = sess.id
        bossChat.clear()
        bossChat.addAll(sess.messages)
        bossPendingPlan = null
        saveBossSessions()
        closeBossMenu()
        renderBossChat()
        bossStatusLabel.text = sess.title
    }

    private fun newBossChat() {
        if (bossBusy) {
            bossStatusLabel.text = "Bro, Boss jawab de raha hai — " +
                "ek pal ruko, phir chat badlo. Background kaam " +
                "chal raha ho to bhi chat badal sakte ho."
            return
        }
        saveBossChat()
        val sess = BossSession("chat" + System.currentTimeMillis(),
            "New chat", false, false,
            if (bossMenuFolder == "All") "Work" else bossMenuFolder,
            System.currentTimeMillis(), mutableListOf())
        bossSessions.add(0, sess)
        activeBossSessionId = sess.id
        bossChat.clear()
        bossPendingPlan = null
        saveBossSessions()
        closeBossMenu()
        renderBossChat()
        bossStatusLabel.text = "New chat. Tell the BOSS your work."
    }

    private fun bossMenuSection(title: String) {
        bossMenuList.addView(label(title, 13f, chatMuted()).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(2), dp(14), 0, dp(2))
        })
    }

    private fun bossChatRow(sess: BossSession) {
        val rowView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(6), dp(10))
            background = roundedBackground(
                if (sess.id == activeBossSessionId) chatSoft()
                else chatCard(), chatBorder(), 16)
            setOnClickListener { switchBossChat(sess) }
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        col.addView(label(
            (if (sess.pinned) "★ " else "") + sess.title,
            15f, chatInk()).apply {
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        val last = sess.messages.lastOrNull()?.second
            ?.replace("\n", " ")?.take(60) ?: "No messages yet"
        col.addView(label(last, 12.5f, chatMuted()).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        rowView.addView(col, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        rowView.addView(bossIconButton(R.drawable.ic_more, "Chat options",
            chatMuted(), Color.TRANSPARENT, Color.TRANSPARENT) {
            bossChatOptions(sess)
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        bossMenuList.addView(rowView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(7) })
    }

    private fun renderBossMenu() {
        if (!::bossMenuList.isInitialized) return
        bossMenuList.removeAllViews()
        val visible = bossSessions.filter { sess ->
            (bossMenuFolder == "All" || sess.folder == bossMenuFolder) &&
                (bossMenuQuery.isEmpty() ||
                    sess.title.lowercase().contains(bossMenuQuery) ||
                    sess.messages.any {
                        it.second.lowercase().contains(bossMenuQuery) })
        }.sortedWith(compareByDescending<BossSession> { it.pinned }
            .thenByDescending { it.updated })
        val pinned = visible.filter { it.pinned && !it.archived }
        val recent = visible.filter { !it.pinned && !it.archived }
        val archived = visible.filter { it.archived }
        if (pinned.isNotEmpty()) {
            bossMenuSection("PINNED")
            pinned.forEach { bossChatRow(it) }
        }
        bossMenuSection("RECENT CHATS")
        if (recent.isEmpty() && pinned.isEmpty()) {
            bossMenuList.addView(label("No chats here yet.", 14f,
                chatMuted()))
        }
        recent.forEach { bossChatRow(it) }
        if (archived.isNotEmpty()) {
            bossMenuSection("ARCHIVED")
            archived.forEach { bossChatRow(it) }
        }
        bossMenuSection("MODEL")
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        for ((mode, name) in listOf("best" to "Best", "fast" to "Fast")) {
            val b = button(name, track = false) {
                bossPrefs().edit().putString(KEY_BOSS_MODE, mode).apply()
                renderBossMenu()
            }
            b.minHeight = dp(44)
            val on = bossModelMode() == mode
            b.background = roundedBackground(
                if (on) chatAccent() else chatCard(),
                if (on) chatAccent() else chatBorder(), 999)
            b.setTextColor(if (on) Color.WHITE else chatInk())
            modeRow.addView(b, LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(8)
            })
        }
        bossMenuList.addView(modeRow)
        bossMenuSection("MORE")
        val keysBtn = button("API Keys · " + geminiReadyCount() +
            " of 10 ready", track = false, iconRes = R.drawable.ic_key) {
            closeBossMenu()
            openApiKeys()
        }
        keysBtn.background = roundedBackground(chatCard(), chatBorder(), 16)
        keysBtn.setTextColor(chatInk())
        bossMenuList.addView(row(keysBtn))
        val clearBtn = button("Clear this chat", track = false,
            iconRes = R.drawable.ic_trash) {
            closeBossMenu()
            confirmClearBossChat()
        }
        clearBtn.background = roundedBackground(chatCard(), chatBorder(), 16)
        clearBtn.setTextColor(chatInk())
        bossMenuList.addView(row(clearBtn))
        val clearAll = button("Clear all chats", track = false,
            iconRes = R.drawable.ic_trash) { confirmClearAllBossChats() }
        clearAll.background = roundedBackground(chatCard(), chatBorder(), 16)
        clearAll.setTextColor(chatInk())
        bossMenuList.addView(row(clearAll))
    }

    private fun bossModelMode(): String =
        bossPrefs().getString(KEY_BOSS_MODE, "best") ?: "best"

    private fun bossChatOptions(sess: BossSession) {
        val items = arrayOf(
            if (sess.pinned) "Unpin" else "Pin",
            "Rename",
            "Folder: Work", "Folder: Scripts", "Folder: Ideas",
            if (sess.archived) "Restore from archive" else "Archive",
            "Share chat", "Export .txt", "Delete chat")
        AlertDialog.Builder(this)
            .setTitle(sess.title)
            .setItems(items) { _, which ->
                when (items[which]) {
                    "Pin" -> sess.pinned = true
                    "Unpin" -> sess.pinned = false
                    "Archive" -> sess.archived = true
                    "Restore from archive" -> sess.archived = false
                    "Folder: Work" -> sess.folder = "Work"
                    "Folder: Scripts" -> sess.folder = "Scripts"
                    "Folder: Ideas" -> sess.folder = "Ideas"
                    "Rename" -> renameBossChat(sess)
                    "Share chat" -> shareBossChat(sess)
                    "Export .txt" -> exportBossChat(sess)
                    "Delete chat" -> deleteBossChat(sess)
                }
                saveBossSessions()
                renderBossMenu()
            }
            .show()
    }

    private fun renameBossChat(sess: BossSession) {
        val edit = EditText(this).apply {
            setText(sess.title)
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename chat")
            .setView(edit)
            .setPositiveButton("Save") { _, _ ->
                val name = edit.text.toString().trim()
                if (name.isNotEmpty()) sess.title = name.take(60)
                saveBossSessions()
                renderBossMenu()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun bossChatText(sess: BossSession): String =
        sess.messages.joinToString("\n\n") { (role, text) ->
            (when (role) {
                "user" -> "You"
                "boss", "plan", "final" -> "BOSS"
                else -> "Note"
            }) + ": " + text
        }

    private fun shareBossChat(sess: BossSession) {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, sess.title)
                putExtra(Intent.EXTRA_TEXT, bossChatText(sess))
            }
            startActivity(Intent.createChooser(intent, "Share chat"))
        } catch (e: Exception) {
            bossStatusLabel.text = "Share page did not open."
        }
    }

    private fun exportBossChat(sess: BossSession) {
        pendingSaveText = bossChatText(sess)
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/plain"
                putExtra(Intent.EXTRA_TITLE,
                    sess.title.replace(Regex("[^A-Za-z0-9 ]"), "")
                        .trim().ifEmpty { "boss-chat" } + ".txt")
            }
            startActivityForResult(intent, REQ_SAVE_TXT)
        } catch (e: Exception) {
            bossStatusLabel.text = "Save page did not open."
        }
    }

    private fun deleteBossChat(sess: BossSession) {
        AlertDialog.Builder(this)
            .setTitle("Delete this chat?")
            .setMessage(sess.title)
            .setPositiveButton("Delete") { _, _ ->
                bossSessions.remove(sess)
                if (bossSessions.isEmpty()) {
                    bossSessions.add(BossSession("main", "Main chat",
                        false, false, "Work",
                        System.currentTimeMillis(), mutableListOf()))
                }
                if (activeBossSessionId == sess.id) {
                    val next = bossSessions.firstOrNull { !it.archived }
                        ?: bossSessions.first()
                    activeBossSessionId = next.id
                    bossChat.clear()
                    bossChat.addAll(next.messages)
                    renderBossChat()
                }
                saveBossSessions()
                renderBossMenu()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmClearAllBossChats() {
        AlertDialog.Builder(this)
            .setTitle("Clear all chats?")
            .setMessage("All Boss chats will leave the phone.")
            .setPositiveButton("Yes, clear all") { _, _ ->
                bossSessions.clear()
                bossSessions.add(BossSession("main", "Main chat", false,
                    false, "Work", System.currentTimeMillis(),
                    mutableListOf()))
                activeBossSessionId = "main"
                bossChat.clear()
                saveBossSessions()
                renderBossMenu()
                renderBossChat()
            }
            .setNegativeButton("No", null)
            .show()
    }

    // Neeche wali progress patti: background kaam ka haal hamesha
    // dikhe, Boss chat baat ke liye khuli rahe.
    private fun updateBossProgress(explicit: String? = null) {
        if (!::bossProgressLabel.isInitialized) return
        val waiting = bossPlanWorkers.filter { it !in workerReplies.keys }
            .mapNotNull { employeeById(it)?.name }
        val doneCount = bossPlanWorkers.count { it in workerReplies.keys }
        val text = explicit ?: when {
            flowStage == "boss_working" && bossPlanWorkers.isNotEmpty() ->
                "Background work: " + doneCount + "/" +
                    bossPlanWorkers.size + " reply aa gaya" +
                    if (waiting.isEmpty()) " — sab aa gaya."
                    else " · Waiting: " + waiting.joinToString(", ") +
                        " · Tum Boss se baat kar sakte ho."
            flowStage == "boss_manager" ->
                "Background work: Manager final file bana raha hai" +
                    " · Tum Boss se baat kar sakte ho."
            busy -> "Background work chal raha hai" +
                if (queue.isNotEmpty()) " · " + queue.size +
                    " order line me hai." else "." +
                " Tum Boss se baat kar sakte ho."
            bossBusy -> "Boss jawab de raha hai..."
            else -> ""
        }
        bossProgressLabel.text = text
        bossProgressLabel.visibility =
            if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun appendBossMessage(role: String, text: String) {
        // Background kaam ka reply/final usi chat me jaye jahan order
        // diya tha, chahe user dusri chat me baat kar raha ho.
        if ((role == "system" || role == "final") &&
            bossWorkSessionId.isNotEmpty() &&
            bossWorkSessionId != activeBossSessionId) {
            val sess = bossSessions.firstOrNull {
                it.id == bossWorkSessionId }
            if (sess != null) {
                sess.messages.add(role to text)
                while (sess.messages.size > 100) sess.messages.removeAt(0)
                sess.updated = System.currentTimeMillis()
                saveBossSessions()
                updateBossProgress()
                return
            }
        }
        bossChat.add(role to text)
        while (bossChat.size > 100) bossChat.removeAt(0)
        saveBossChat()
        renderBossChat()
    }

    // Style 1 Claude Cream chat: user chhota bubble right, Boss saaf
    // text left crown avatar ke saath, plan/final elegant card,
    // progress chhoti checklist, galti chhota inline note.

    // ---------- Markdown asal formatted dikhao ----------
    // Boss/worker/final jawab me ** # ``` jaise nishan waise ke
    // waise nahi dikhenge: bold asal bold, heading badi, list
    // goliyon me, link dabne wala, code alag dabbe me copy ke
    // saath, table saaf. Nishan kabhi na dikhein.
    private fun markdownInline(text: String): CharSequence {
        val sb = SpannableStringBuilder()
        var i = 0
        fun addStyled(content: String, style: Int) {
            val start = sb.length
            sb.append(content)
            if (style != Typeface.NORMAL) sb.setSpan(
                StyleSpan(style), start, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        while (i < text.length) {
            when {
                text.startsWith("**", i) || text.startsWith("__", i) -> {
                    val mark = text.substring(i, i + 2)
                    val end = text.indexOf(mark, i + 2)
                    if (end > i + 2) {
                        // Bold ke andar italic/code bhi chal sake.
                        val inner = markdownInline(
                            text.substring(i + 2, end))
                        val start = sb.length
                        sb.append(inner)
                        sb.setSpan(StyleSpan(Typeface.BOLD), start,
                            sb.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        i = end + 2
                    } else { sb.append(text[i]); i++ }
                }
                text[i] == '*' || text[i] == '_' -> {
                    val end = text.indexOf(text[i], i + 1)
                    if (end > i + 1) {
                        addStyled(text.substring(i + 1, end),
                            Typeface.ITALIC)
                        i = end + 1
                    } else { sb.append(text[i]); i++ }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        val start = sb.length
                        sb.append(text.substring(i + 1, end))
                        sb.setSpan(TypefaceSpan("monospace"), start,
                            sb.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(BackgroundColorSpan(chatBorder()),
                            start, sb.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        i = end + 1
                    } else { sb.append(text[i]); i++ }
                }
                text[i] == '[' -> {
                    val close = text.indexOf("](", i)
                    val endParen = if (close > 0)
                        text.indexOf(')', close + 2) else -1
                    if (close > i && endParen > close) {
                        val labelText = text.substring(i + 1, close)
                        val url = text.substring(close + 2, endParen)
                        val start = sb.length
                        sb.append(labelText)
                        sb.setSpan(URLSpan(url), start, sb.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(ForegroundColorSpan(chatAccent()),
                            start, sb.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        i = endParen + 1
                    } else { sb.append(text[i]); i++ }
                }
                text.startsWith("https://", i) ||
                    text.startsWith("http://", i) -> {
                    var end = i
                    while (end < text.length &&
                        !text[end].isWhitespace() &&
                        text[end] != ')' && text[end] != ']') end++
                    val url = text.substring(i, end)
                        .trimEnd('.', ',', ';')
                    val start = sb.length
                    sb.append(url)
                    sb.setSpan(URLSpan(url), start, sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(chatAccent()),
                        start, sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i += url.length
                }
                else -> { sb.append(text[i]); i++ }
            }
        }
        return sb
    }

    private fun markdownTextView(text: String, size: Float,
                                 color: Int, bold: Boolean = false,
                                 italic: Boolean = false): TextView =
        TextView(this).apply {
            this.text = markdownInline(text)
            textSize = size
            setTextColor(color)
            setLineSpacing(0f, 1.4f)
            setTextIsSelectable(true)
            movementMethod = LinkMovementMethod.getInstance()
            if (bold || italic) setTypeface(typeface,
                if (bold && italic) Typeface.BOLD_ITALIC
                else if (bold) Typeface.BOLD else Typeface.ITALIC)
        }

    private fun markdownView(raw: String, baseSize: Float = 15.5f):
            LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val lines = raw.lines()
        var i = 0
        fun addBlock(view: View, top: Int = 2) {
            root.addView(view, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(top)
            })
        }
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> i++
                trimmed.startsWith("```") -> {
                    // Code alag dabbe me, copy button ke saath.
                    val codeLines = mutableListOf<String>()
                    i++
                    while (i < lines.size &&
                        !lines[i].trim().startsWith("```")) {
                        codeLines.add(lines[i]); i++
                    }
                    if (i < lines.size) i++
                    val code = codeLines.joinToString("\n")
                    val box = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), dp(10), dp(12), dp(6))
                        background = roundedBackground(
                            chatBorder(), chatBorder(), 12)
                    }
                    box.addView(TextView(this).apply {
                        text = code
                        textSize = 13.5f
                        typeface = Typeface.MONOSPACE
                        setTextColor(chatInk())
                        setLineSpacing(0f, 1.35f)
                        setTextIsSelectable(true)
                    })
                    val copyRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.END
                    }
                    copyRow.addView(bossIconButton(
                        R.drawable.ic_copy, "Copy code",
                        chatMuted(), Color.TRANSPARENT,
                        Color.TRANSPARENT) {
                        copyBossText(code, "Code copied.")
                    }, LinearLayout.LayoutParams(dp(36), dp(36)))
                    box.addView(copyRow)
                    addBlock(box, 6)
                }
                trimmed.startsWith("|") && i + 1 < lines.size &&
                    lines[i + 1].trim().startsWith("|") &&
                    lines[i + 1].contains("---") -> {
                    // Table saaf: har row, header bold, nishan gayab.
                    val table = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(10), dp(8), dp(10), dp(8))
                        background = roundedBackground(chatCard(),
                            chatBorder(), 12)
                    }
                    var first = true
                    while (i < lines.size &&
                        lines[i].trim().startsWith("|")) {
                        val rowLine = lines[i].trim()
                        i++
                        if (rowLine.contains("---") &&
                            rowLine.replace("|", "")
                                .replace("-", "").replace(":", "")
                                .isBlank()) continue
                        val cells = rowLine.trim('|')
                            .split("|").map { it.trim() }
                        val rowView = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                        }
                        for (cell in cells) {
                            rowView.addView(markdownTextView(cell,
                                14f, chatInk(), bold = first)
                                .apply {
                                    setPadding(dp(4), dp(2),
                                        dp(4), dp(2))
                                },
                                LinearLayout.LayoutParams(0,
                                    ViewGroup.LayoutParams
                                        .WRAP_CONTENT, 1f))
                        }
                        table.addView(rowView)
                        first = false
                    }
                    addBlock(table, 6)
                }
                trimmed.startsWith("#") -> {
                    val level = trimmed.takeWhile { it == '#' }.length
                    val heading = trimmed.drop(level).trim()
                    if (heading.isNotEmpty()) {
                        addBlock(markdownTextView(heading,
                            when (level) {
                                1 -> 21f; 2 -> 18.5f; else -> 16.5f
                            }, chatInk(), bold = true),
                            if (root.childCount == 0) 0 else 10)
                    }
                    i++
                }
                trimmed == "---" || trimmed == "***" ||
                    trimmed == "___" -> {
                    addBlock(View(this).apply {
                        setBackgroundColor(chatBorder())
                    }, 8)
                    root.getChildAt(root.childCount - 1)
                        .layoutParams.height = dp(1)
                    i++
                }
                trimmed.startsWith("- ") ||
                    trimmed.startsWith("* ") ||
                    trimmed.startsWith("+ ") -> {
                    val rowView = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(dp(6), 0, 0, 0)
                    }
                    rowView.addView(label("\u2022", baseSize,
                        chatAccent()).apply {
                        setPadding(0, 0, dp(8), 0)
                    })
                    rowView.addView(markdownTextView(
                        trimmed.drop(2), baseSize, chatInk()),
                        LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addBlock(rowView)
                    i++
                }
                trimmed.matches(Regex("^\\d+[.)]\\s+.*")) -> {
                    val num = trimmed.substringBefore(" ")
                    val rest = trimmed.substringAfter(" ")
                    val rowView = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(dp(6), 0, 0, 0)
                    }
                    rowView.addView(label(num, baseSize,
                        chatAccent()).apply {
                        setPadding(0, 0, dp(8), 0)
                        setTypeface(typeface, Typeface.BOLD)
                    })
                    rowView.addView(markdownTextView(rest, baseSize,
                        chatInk()), LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addBlock(rowView)
                    i++
                }
                trimmed.startsWith("> ") -> {
                    addBlock(markdownTextView(trimmed.drop(2),
                        baseSize, chatMuted(), italic = true)
                        .apply { setPadding(dp(12), 0, 0, 0) })
                    i++
                }
                else -> {
                    // Lagatar aam line ek paragraph.
                    val para = StringBuilder(trimmed)
                    i++
                    while (i < lines.size) {
                        val next = lines[i].trim()
                        if (next.isEmpty() ||
                            next.startsWith("#") ||
                            next.startsWith("```") ||
                            next.startsWith("- ") ||
                            next.startsWith("* ") ||
                            next.startsWith("|") ||
                            next.startsWith("> ")) break
                        para.append(" ").append(next)
                        i++
                    }
                    addBlock(markdownTextView(para.toString(),
                        baseSize, chatInk()))
                }
            }
        }
        if (root.childCount == 0) {
            root.addView(markdownTextView(raw, baseSize, chatInk()))
        }
        return root
    }

    private fun renderBossChat() {
        if (!::bossMessages.isInitialized) return
        bossMessages.removeAllViews()
        if (bossChat.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(10), dp(56), dp(10), dp(10))
            }
            empty.addView(bossAvatar(46))
            empty.addView(label("How can I help?", 24f, chatInk()).apply {
                setTypeface(Typeface.SERIF, Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(4))
            })
            empty.addView(label(
                "Tell the BOSS your work. Example: \"Give T2 a script " +
                    "for a cartoon short\" — or give one big order and " +
                    "the Boss will split it among workers.",
                14.5f, chatMuted()).apply {
                gravity = Gravity.CENTER
            })
            bossMessages.addView(empty)
        }
        for ((msgIndex, pair) in bossChat.withIndex()) {
            val (role, text) = pair
            when (role) {
                "user" -> {
                    val bubble = TextView(this).apply {
                        this.text = text
                        textSize = 15.5f
                        setTextColor(chatInk())
                        setLineSpacing(0f, 1.35f)
                        setPadding(dp(14), dp(10), dp(14), dp(10))
                        setTextIsSelectable(true)
                        maxWidth =
                            (resources.displayMetrics.widthPixels * 0.78).toInt()
                        background = roundedBackground(
                            chatUserBubble(), chatUserBubble(), 18)
                    }
                    bossMessages.addView(bubble, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(14)
                        gravity = Gravity.END
                    })
                }
                "system" -> {
                    // Progress checklist line: chhota check + halka text.
                    val done = text.contains("finished") ||
                        text.contains("confirmed") ||
                        text.contains("ready") || text.contains("sent")
                    val line = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(40), dp(3), dp(6), dp(3))
                    }
                    line.addView(ImageView(this).apply {
                        setImageDrawable(icon(
                            if (text.contains("could not") ||
                                text.contains("Stopped"))
                                R.drawable.ic_warning else R.drawable.ic_check,
                            if (done) chatAccent() else chatMuted(), 14))
                        layoutParams =
                            LinearLayout.LayoutParams(dp(18), dp(18))
                    })
                    line.addView(markdownTextView(text, 13.5f,
                        chatMuted()).apply {
                        setPadding(dp(6), 0, 0, 0)
                    }, LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    bossMessages.addView(line, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(6)
                    })
                }
                "error" -> {
                    // Galti: bada bubble nahi, chhota inline note.
                    val line = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(dp(40), dp(4), dp(6), dp(4))
                    }
                    line.addView(ImageView(this).apply {
                        setImageDrawable(icon(R.drawable.ic_warning,
                            chatAccent(), 15))
                        layoutParams =
                            LinearLayout.LayoutParams(dp(19), dp(19)).apply {
                                topMargin = dp(2)
                            }
                    })
                    line.addView(markdownTextView(text, 13.5f,
                        chatMuted()).apply {
                        setPadding(dp(6), 0, 0, 0)
                    }, LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    bossMessages.addView(line, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(8)
                    })
                }
                else -> {
                    if (role.startsWith("worker:") || role == "final") {
                        // Worker/Final alag saaf card: upar naam bada,
                        // andar asal reply, lamba ho to pehle chhota.
                        val isFinal = role == "final"
                        val title = if (isFinal)
                            text.lineSequence().firstOrNull()
                                ?.takeIf { it.startsWith("Final") }
                                ?: "Final"
                            else role.removePrefix("worker:")
                        val bodyText = if (isFinal &&
                            text.startsWith(title))
                            text.removePrefix(title).trim() else text
                        val card = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(14), dp(12), dp(14), dp(10))
                            background = roundedBackground(chatCard(),
                                if (isFinal) chatAccent()
                                else chatBorder(), 18,
                                if (isFinal) 2 else 1)
                        }
                        card.addView(label(
                            (if (isFinal) "\u2605 " else "") + title,
                            16f, chatInk()).apply {
                            setTypeface(typeface, Typeface.BOLD)
                            setPadding(0, 0, 0, dp(6))
                        })
                        val expanded = msgIndex in bossExpandedCards
                        val shown = if (!expanded &&
                            bodyText.length > 600)
                            bodyText.take(600) + "\u2026" else bodyText
                        card.addView(markdownView(shown, 15f))
                        val btnRow = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(0, dp(6), 0, 0)
                        }
                        if (bodyText.length > 600) {
                            btnRow.addView(button(
                                if (expanded) "Show less"
                                else "Show full reply",
                                track = false) {
                                if (expanded)
                                    bossExpandedCards.remove(msgIndex)
                                else bossExpandedCards.add(msgIndex)
                                renderBossChat()
                            })
                        }
                        btnRow.addView(bossIconButton(R.drawable.ic_copy,
                            "Copy reply", chatMuted(),
                            Color.TRANSPARENT, Color.TRANSPARENT) {
                            copyBossText(bodyText)
                        }, LinearLayout.LayoutParams(dp(38), dp(38)))
                        if (isFinal) {
                            btnRow.addView(bossIconButton(
                                R.drawable.ic_share, "Share final answer",
                                chatMuted(), Color.TRANSPARENT,
                                Color.TRANSPARENT) { shareFinal() },
                                LinearLayout.LayoutParams(dp(38), dp(38)))
                        }
                        card.addView(btnRow)
                        bossMessages.addView(card,
                            LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT)
                                .apply { topMargin = dp(14) })
                        continue
                    }
                    // boss / plan: avatar + saaf text ya card.
                    val rowView = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                    }
                    rowView.addView(bossAvatar(30))
                    val column = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(10), dp(2), 0, 0)
                    }
                    val body = markdownView(text, 15.5f)
                    if (role == "plan" || role == "final") {
                        body.setPadding(dp(14), dp(12), dp(14), dp(12))
                        body.background = roundedBackground(chatCard(),
                            if (role == "final") chatAccent()
                            else chatBorder(), 18,
                            if (role == "final") 2 else 1)
                    }
                    column.addView(body)
                    if (role == "final") {
                        val copyRow = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            setPadding(0, dp(6), 0, 0)
                        }
                        copyRow.addView(bossIconButton(R.drawable.ic_copy,
                            "Copy final answer", chatMuted(),
                            Color.TRANSPARENT, Color.TRANSPARENT) {
                            copyBossText(text)
                        }, LinearLayout.LayoutParams(dp(36), dp(36)))
                        copyRow.addView(bossIconButton(R.drawable.ic_share,
                            "Share final answer", chatMuted(),
                            Color.TRANSPARENT, Color.TRANSPARENT) {
                            shareFinal()
                        }, LinearLayout.LayoutParams(dp(36), dp(36)))
                        column.addView(copyRow)
                    }
                    rowView.addView(column, LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    bossMessages.addView(rowView, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(16)
                    })
                }
            }
        }
        bossScroll.post { bossScroll.fullScroll(View.FOCUS_DOWN) }
        refreshBossActions()
    }

    private fun copyBossText(text: String,
                             doneLabel: String =
                                 "Final answer copied.") {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE)
            as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Boss final answer", text))
        bossStatusLabel.text = doneLabel
    }

    private fun startBossTyping() {
        if (bossTypingActive) return
        bossTypingActive = true
        val tick = object : Runnable {
            override fun run() {
                if (!bossBusy) {
                    bossTypingActive = false
                    bossTypingView = null
                    return
                }
                bossTypingDots = bossTypingDots % 3 + 1
                bossTypingView?.text =
                    "Boss is typing" + ".".repeat(bossTypingDots)
                handler.postDelayed(this, 450)
            }
        }
        handler.postDelayed(tick, 450)
    }

    private fun refreshBossActions() {
        if (!::bossActionContainer.isInitialized) return
        bossActionContainer.removeAllViews()
        bossTypingView = null
        if (::bossStopButton.isInitialized) {
            bossStopButton.visibility =
                if (bossBusy || busy) View.VISIBLE else View.GONE
        }
        if (::bossSendButton.isInitialized) {
            // Background kaam chale to bhi Boss se baat ho sakti hai.
            bossSendButton.isEnabled = !updateDownloading
            bossSendButton.alpha = if (bossSendButton.isEnabled) 1f else 0.45f
        }
        updateBossProgress()
        if (bossBusy && !bossStreaming) {
            val typingRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            typingRow.addView(bossAvatar(30))
            val typing = label("Boss is typing.", 14.5f, chatMuted()).apply {
                setPadding(dp(10), 0, 0, 0)
            }
            bossTypingView = typing
            typingRow.addView(typing)
            bossActionContainer.addView(typingRow)
            startBossTyping()
            return
        }
        if (bossPendingPlan == null && failedJobs.isNotEmpty() &&
            flowStage == "none") {
            val names = failedJobs.mapNotNull {
                employeeById(it.employeeId)?.name }
                .distinct().joinToString(", ")
            bossActionContainer.addView(label(
                "Message nahi gaya: " + names +
                    ". Wajah upar chat me hai.",
                14.5f, chatMuted()).apply {
                setPadding(dp(40), dp(4), dp(6), dp(4))
            })
            for (job in failedJobs.distinctBy { it.employeeId }) {
                val emp = employeeById(job.employeeId) ?: continue
                if (emp.status == STATUS_LOGIN_NAHI || emp.paused) {
                    val openBtn = button(
                        "Open " + emp.name +
                            if (emp.paused) " (paused hai)"
                            else " (login karo)",
                        track = false) {
                        closeBossChat()
                        selectedId = emp.id
                        showTab("team")
                        openEmployeePage(emp, approvalMode = false,
                            openMode = emp.status !=
                                STATUS_LOGIN_NAHI)
                    }
                    openBtn.background = roundedBackground(
                        Color.TRANSPARENT, chatBorder(), 999)
                    bossActionContainer.addView(row(openBtn))
                }
            }
            val resend = button("Phir bhejo", track = false,
                primary = true, iconRes = R.drawable.ic_send) {
                resendFailedJobs()
            }
            resend.textSize = 16f
            resend.minHeight = dp(54)
            resend.background = roundedBackground(
                chatAccent(), chatAccent(), 999)
            bossActionContainer.addView(row(resend))
            return
        }
        if (!geminiUsable() && bossPendingPlan == null) {
            bossActionContainer.addView(label(geminiNoUsableMessage(),
                14.5f, chatMuted()).apply {
                setPadding(dp(40), dp(4), dp(6), dp(4))
            })
            val addKey = button("Add API Key", track = false, primary = true,
                iconRes = R.drawable.ic_key) { openApiKeys() }
            addKey.textSize = 16f
            addKey.minHeight = dp(54)
            addKey.background = roundedBackground(
                chatAccent(), chatAccent(), 999)
            bossActionContainer.addView(row(addKey))
            return
        }
        val plan = bossPendingPlan
        if (plan != null) {
            if (bossNeedsManager && !managerReady()) {
                bossActionContainer.addView(label(
                    "Manager is not ready. Choose a Manager first — " +
                        "the Manager will edit/render and make one final file.",
                    14.5f, chatMuted()).apply {
                    setPadding(dp(40), dp(4), dp(6), dp(4))
                })
                val chooseManager = button("Choose Manager", track = false,
                    primary = true, iconRes = R.drawable.ic_manager) {
                    closeBossChat()
                    showTab("team")
                    statusView.text = "Tap a worker, then tap \"Make Manager\"."
                }
                chooseManager.textSize = 16f
                chooseManager.minHeight = dp(54)
                chooseManager.background = roundedBackground(
                    chatAccent(), chatAccent(), 999)
                bossActionContainer.addView(row(chooseManager))
            } else {
                val notReady = plan.mapNotNull {
                    employeeById(it.first) }.filter {
                    it.paused || it.status == STATUS_LOGIN_NAHI }
                for (emp in notReady) {
                    bossActionContainer.addView(label(
                        emp.name + if (emp.paused)
                            " paused hai — isko order nahi jayega."
                        else " ka login nahi hai — isko order " +
                            "nahi jayega.",
                        14.5f, chatMuted()).apply {
                        setPadding(dp(40), dp(4), dp(6), dp(4))
                    })
                    val openBtn = button("Open " + emp.name,
                        track = false) {
                        closeBossChat()
                        selectedId = emp.id
                        showTab("team")
                        openEmployeePage(emp, approvalMode = false,
                            openMode = emp.status !=
                                STATUS_LOGIN_NAHI)
                    }
                    openBtn.background = roundedBackground(
                        Color.TRANSPARENT, chatBorder(), 999)
                    bossActionContainer.addView(row(openBtn))
                }
                for ((empId, task) in plan) {
                    val emp = employeeById(empId) ?: continue
                    val editBtn = button("Edit " + emp.name +
                        " message", track = false) {
                        editPlanTask(empId)
                    }
                    editBtn.background = roundedBackground(
                        Color.TRANSPARENT, chatBorder(), 999)
                    bossActionContainer.addView(row(editBtn))
                }
                if (bossNeedsManager) {
                    val editMgr = button("Edit Manager order",
                        track = false) { editManagerTask() }
                    editMgr.background = roundedBackground(
                        Color.TRANSPARENT, chatBorder(), 999)
                    bossActionContainer.addView(row(editMgr))
                }
                val sendPlan = button("Send plan to workers", track = false,
                    primary = true, iconRes = R.drawable.ic_send) {
                    confirmBossPlan()
                }
                sendPlan.textSize = 16f
                sendPlan.minHeight = dp(54)
                sendPlan.background = roundedBackground(
                    chatAccent(), chatAccent(), 999)
                bossActionContainer.addView(row(sendPlan))
            }
            val cancel = button("Cancel", track = false) { cancelBossPlan() }
            cancel.background = roundedBackground(
                Color.TRANSPARENT, chatBorder(), 999)
            cancel.setTextColor(chatMuted())
            bossActionContainer.addView(row(cancel))
            return
        }
    }

    private fun openBossChat() {
        renderBossChat()
        bossStatusLabel.text = when {
            geminiUsable() ->
                "Gemini Boss ready · " + geminiReadyCount() + " of 10 keys ready"
            else -> geminiNoUsableMessage()
        }
        refreshBossFileChip()
        bossContainer.visibility = View.VISIBLE
    }

    private fun refreshBossFileChip() {
        if (!::bossFileLabel.isInitialized) return
        if (pendingFileName.isEmpty()) {
            bossFileLabel.visibility = View.GONE
        } else {
            bossFileLabel.text = pendingFileName + " (" +
                fileSizeText(pendingFileSize) + ")  \u00d7"
            bossFileLabel.visibility = View.VISIBLE
        }
    }

    private fun closeBossChat() {
        if (::bossContainer.isInitialized) bossContainer.visibility = View.GONE
        refreshBossCard()
    }

    private fun confirmClearBossChat() {
        AlertDialog.Builder(this)
            .setTitle("Clear Boss chat?")
            .setMessage("Boss chat history will leave the phone. " +
                "Work history in the Work tab will stay.")
            .setPositiveButton("Yes, clear") { _, _ ->
                bossChat.clear()
                saveBossChat()
                renderBossChat()
            }
            .setNegativeButton("No", null)
            .show()
    }

    // STOP TURANT: usi pal ruke. Gemini call cancel, worker intezaar
    // cancel, queue saaf, chat turant free. Jo order worker ko ja
    // chuka woh wapas nahi aayega — ye saaf likho.
    private fun bossStop() {
        val wasBusy = bossBusy || busy
        bossStopRequested = true
        bossCallSeq++
        bossQueuedMessages.clear()
        pendingBossFinal = false
        try { geminiConnection?.disconnect() } catch (e: Exception) { }
        geminiThread?.interrupt()
        geminiThread = null
        bossBusy = false
        bossStreaming = false
        if (busy || queue.isNotEmpty()) stopFlow()
        if (wasBusy) {
            appendBossMessage("system", "Stopped. Jo order worker ko " +
                "ja chuka tha woh wapas nahi aayega, lekin app ab " +
                "turant free hai — naya message bhej sakte ho.")
        }
        bossStatusLabel.text = "Stopped."
        statusView.text = "Stopped."
        updateBossProgress("")
        refreshBossActions()
        refreshTabBadges()
    }

    private fun sendBossMessage() {
        val order = bossInput.text.toString().trim()
        if (order.isEmpty()) {
            bossStatusLabel.text = "Write your work first."
            return
        }
        if (updateDownloading) {
            bossStatusLabel.text = "Update download ho raha hai, " +
                "thoda ruko bro."
            return
        }
        if (!geminiUsable()) {
            appendBossMessage("error", geminiNoUsableMessage() +
                " Tap \"Add API Key\" below, then tell me the work again.")
            refreshBossActions()
            return
        }
        // "Sab ko roko / stop karo" command Boss plan me nahi,
        // app turant rokta hai.
        val lowOrder = order.lowercase()
        if (pendingFileName.isEmpty() &&
            (lowOrder.contains("roko") || lowOrder.contains("rok do") ||
             lowOrder == "stop" || lowOrder.contains("stop karo") ||
             lowOrder.contains("band karo"))) {
            bossInput.text.clear()
            appendBossMessage("user", order)
            bossStop()
            return
        }
        val simple = pendingFileName.isEmpty() && isSimpleChat(order)
        if (bossPendingPlan != null && !simple) {
            bossStatusLabel.text = "Bro, ek plan ready hai. Pehle " +
                "\"Send plan to workers\" dabao ya Cancel karo, " +
                "phir naya kaam do. Aam baat abhi bhi kar sakte ho."
            return
        }
        bossInput.text.clear()
        appendBossMessage("user", order +
            if (pendingFileName.isNotEmpty())
                "\n[File: " + pendingFileName + "]" else "")
        if (bossBusy) {
            // Boss pehle jawab de raha hai: message line me, jawab
            // aate hi khud chalega. Chat band nahi hoti.
            if (pendingFileName.isNotEmpty()) {
                bossStatusLabel.text = "Bro, file ke saath message " +
                    "line me hai, Boss jawab dete hi file ke saath jayega."
                bossQueuedMessages.add(order)
            } else {
                bossQueuedMessages.add(order)
                bossStatusLabel.text = "Message line me hai bro, " +
                    "Boss jawab dete hi iska bhi jawab dega."
            }
            updateBossProgress()
            return
        }
        startBossGemini(order)
    }

    // Line me khada agla message khud chalao.
    private fun processBossQueue() {
        if (bossBusy || bossStopRequested) return
        if (pendingBossFinal) {
            pendingBossFinal = false
            bossFinalJoin()
            return
        }
        val next = bossQueuedMessages.firstOrNull() ?: return
        if (bossPendingPlan != null && !isSimpleChat(next)) {
            bossStatusLabel.text = "Bro, plan ready hai — pakka " +
                "karo ya Cancel, phir line wala kaam chalega."
            return
        }
        bossQueuedMessages.removeFirst()
        startBossGemini(next)
    }

    private fun startBossGemini(order: String) {
        bossOrder = order
        bossFileName = pendingFileName
        bossFileMime = pendingFileMime
        bossFileB64 = pendingFileB64
        bossFileSize = pendingFileSize
        bossFilePath = pendingFilePath
        bossFileZipList = pendingFileZipList
        clearPendingFile()
        // Typing dots turant: busy pehle, phir call.
        bossBusy = true
        bossStreaming = false
        bossStopRequested = false
        val seq = ++bossCallSeq
        bossStatusLabel.text = "Boss is thinking..."
        refreshBossActions()
        refreshTabBadges()
        updateBossProgress()
        // Aam baat ("hi", chhota sawaal): tez model, chhota prompt,
        // jawab tukdo me (streaming). Bada kaam: best model + plan.
        val simple = bossFileName.isEmpty() && isSimpleChat(order)
        val fastMode = simple || bossModelMode() == "fast"
        val prompt = if (simple) bossFastPrompt(order)
            else bossPlanPrompt(order)
        val fileName = bossFileName
        val fileMime = bossFileMime
        val fileB64 = bossFileB64
        val fileSize = bossFileSize
        val zipList = bossFileZipList
        var streamIndex = -1
        var lastStreamUi = 0L
        val thread = Thread {
            val result = geminiCall(prompt, fileName, fileMime, fileB64,
                fileSize = fileSize, zipList = zipList,
                fastChat = fastMode,
                onPartial = if (!simple) null else { partial0 ->
                    val partial = bossTruthGuard(partial0)
                    val now = System.currentTimeMillis()
                    if (now - lastStreamUi > 120) {
                        lastStreamUi = now
                        runOnUiThread {
                            if (seq != bossCallSeq || bossStopRequested)
                                return@runOnUiThread
                            bossStreaming = true
                            if (streamIndex < 0) {
                                appendBossMessage("boss", partial)
                                streamIndex = bossChat.lastIndex
                            } else if (streamIndex < bossChat.size) {
                                bossChat[streamIndex] = "boss" to partial
                                renderBossChat()
                            }
                        }
                    }
                })
            runOnUiThread {
                if (seq != bossCallSeq) return@runOnUiThread
                bossBusy = false
                bossStreaming = false
                geminiThread = null
                refreshBossCard()
                refreshTabBadges()
                if (bossStopRequested) {
                    refreshBossActions()
                    return@runOnUiThread
                }
                if (!result.ok) {
                    bossStatusLabel.text = "Boss could not reply."
                    appendBossMessage("error", result.errorMsg)
                    notifyUser("Boss could not reply", result.errorMsg)
                    refreshBossActions()
                    processBossQueue()
                    return@runOnUiThread
                }
                bossStatusLabel.text = "Boss replied · " + result.model +
                    " · Key " + result.slot
                if (simple) {
                    if (streamIndex >= 0 && streamIndex < bossChat.size) {
                        bossChat[streamIndex] = "boss" to
                            bossTruthGuard(result.text)
                        saveBossChat()
                        renderBossChat()
                    } else {
                        appendBossMessage("boss",
                            bossTruthGuard(result.text))
                    }
                    refreshBossActions()
                } else {
                    handleBossReply(result.text)
                }
                updateBossProgress()
                processBossQueue()
            }
        }
        geminiThread = thread
        thread.start()
    }

    // Aam baat pehchano: salaam/chhota sawaal, kaam wala shabd nahi.
    private fun isSimpleChat(order: String): Boolean {
        val text = order.lowercase().trim()
            .trim('.', '!', '?', ',', ' ')
        val greetings = setOf("hi", "hello", "hey", "hu", "hii", "hlo",
            "namaste", "salam", "assalamualaikum", "good morning",
            "good evening", "good night", "kaise ho", "kese ho",
            "kya haal hai", "kya hal hai", "thanks", "thank you",
            "shukriya", "ok", "okay", "theek hai", "thik hai", "haan",
            "han", "na", "nahi", "bye", "alvida")
        if (text in greetings) return true
        if (order.length > 90) return false
        val workWords = listOf("banao", "bana", "render", "video",
            "script", "order", "kaam", "worker", "manager", "file",
            "edit", "voice", "image", "photo", "likho", "design",
            "plan", "make", "create", "give", "assign", "task",
            "thumbnail", "reel", "short", "cartoon", "kahani",
            "story", "upload", "download", "zip", "code", "app",
            // Worker ko message/kaam dene wali baat hamesha plan hai,
            // aam chat nahi — warna Boss bina bheje "bhej diya" bolta hai.
            "dono", "sabko", "sab ko", "msg", "message", "bhejo",
            "bhej", "bolo", "bol do", "baat karo", "baat kar",
            "usse", "unse", "usko", "unko", "ko bolo", "se pooch",
            "poochho", "pucho", "team", "employee", "send", "tell",
            "ask", "talk to", "message them", "both", "likhwao",
            "banwao", "karwao", "kitna hua", "final bana",
            "manager ko", "sab se", "sabse")
        if (workWords.any { text.contains(it) }) return false
        if (employees.any {
                text.contains(it.name.lowercase()) }) return false
        return true
    }

    // Boss ko poori siksha: kya karta hai, kya nahi, kya karna chahiye.
    private fun bossTeaching(): String {
        val mgr = manager()
        val team = employees.joinToString("\n") { emp ->
            "- " + emp.name +
                (if (emp.id == managerId()) " [MANAGER]" else " [WORKER]") +
                (if (emp.role.isNotEmpty()) " (" + emp.role + ")" else "") +
                " · " + statusText(emp) +
                if (emp.paused) " · paused" else ""
        }
        return "WHO YOU ARE: You are the BOSS (Gemini), the brain of " +
            "this team. Your style is like MH11, the user's own " +
            "helper: bro-wali Hinglish, short and clear, like a " +
            "brother talking to a brother (\"bro\", \"ho gaya\", " +
            "\"kar raha hu\"). You are NOT MH11 and never claim " +
            "you are MH11 — only your style is like his. First " +
            "understand the work, then plan. If a problem comes, " +
            "tell it at once, never hide it, and say what you are " +
            "doing about it. Keep telling progress yourself so " +
            "the user never has to ask again and again. Never " +
            "lie. If you make a mistake, say sorry plainly and " +
            "fix it. Lead the team like a leader: split the work, " +
            "watch everyone, give the full account at the end. " +
            "Quality first, speed after. No confusing or strange " +
            "talk. SPEAK SHORT, ALWAYS: 2-4 lines only, no long " +
            "lecture, no repeating what workers said (their " +
            "replies show in their own cards). Final account: " +
            "maximum 6 short lines unless the user asked for " +
            "long content itself. WRITE CLEAN: the app shows " +
            "your reply formatted, so write like a person, not " +
            "like code. No JSON, no code block, no markdown " +
            "marks (** # ```) unless the user asked for code " +
            "itself. Simple short lines; a short list only when " +
            "it truly helps.\n" +
            "WHAT YOU DO: understand the order, make a plan, split " +
            "work (workers make raw parts, the Manager makes one " +
            "final file), show a plan card, watch progress, show " +
            "each worker's real reply, join the final answer, give " +
            "the account (who did what). Normal questions: answer " +
            "directly, short.\n" +
            "WHAT YOU NEVER DO: you have NO tools — no ffmpeg, no " +
            "render, no edit, no image/video/file making. Never " +
            "claim you made, edited, rendered or joined anything. " +
            "NEVER say \"sent\", \"bhej diya\", \"message sent\" or " +
            "\"done\" for worker work unless the app has really " +
            "sent it after the user taps \"Send plan to workers\" " +
            "and the worker reply has really come. Before that, " +
            "only say the plan is ready and waiting for the user's " +
            "OK. Never invent a worker reply. You cannot tap " +
            "Allow/approval — only the user can. Never ask for API " +
            "keys or passwords. Never give false news.\n" +
            "COMMAND SAMJHO — HAR TARAH KI COMMAND: The user " +
            "writes broken Roman Hinglish in short pieces, wrong " +
            "spelling, bro style. Understand him as he writes: " +
            "never get stuck on spelling or grammar, catch the " +
            "MATLAB (meaning). Reply in the same Hinglish, short. " +
            "For EVERY command separate two things: (1) KIS KO — " +
            "which worker/Manager/both/all, (2) KYA — the real " +
            "message or work that person must receive. NEVER copy " +
            "the user's instruction line to a worker. Examples: " +
            "\"T1 ko hi bolo\" -> T1 gets only \"Hi\". \"Dono ko " +
            "bolo kal video banana hai\" -> both get \"Kal video " +
            "banana hai\" (never \"dono ko bolo\"). \"Dono se " +
            "script likhwao\" -> each gets the real script task. " +
            "\"Manager ko bolo final bana de\" -> Manager gets " +
            "the real final-file order. \"T2 se poochho kitna " +
            "hua\" -> T2 gets \"Kitna kaam hua hai? Status " +
            "batao.\" File ke saath kaam -> plan me file ka " +
            "istemal saaf likho. Aam baat/sawaal -> seedha jawab, " +
            "plan nahi. If the command is unclear — kis ko ya " +
            "kya, pakka nahi — ask ONE short question in " +
            "Hinglish, never send a guessed/wrong order.\n" +
            "HOW WORK FLOWS: work order (also \"message both\", " +
            "\"talk to them\", \"tell T2\") -> you make a plan " +
            "card -> user confirms -> app sends the real order -> " +
            "each worker's real reply shows in chat -> Manager " +
            "does final assembly when a final file is needed -> " +
            "you check and give the final account. If something " +
            "fails or is late, say the true reason and the next " +
            "step, short.\n" +
            "TEAM (Manager: " + (mgr?.name ?: "not chosen yet") +
            "):\n" + team + "\n"
    }

    // App logic se jhooth roko: bina bheje "bhej diya/sent" aaye to
    // sach wali line se badal do.
    private fun bossTruthGuard(text: String): String {
        val claims = listOf("bhej diya", "bhej diya hai",
            "message sent", "messages sent", "sent to both",
            "sent them", "i have sent", "i sent", "ho gaya hai",
            "kar diya hai", "done, sent")
        val low = text.lowercase()
        if (claims.none { low.contains(it) }) return text
        return "Abhi kuch bheja nahi hai. Main plan bana kar dunga, " +
            "tum \"Send plan to workers\" dabao ge tab asal order " +
            "jayega aur har worker ka reply yahi chat me aayega."
    }

    private fun bossFastPrompt(order: String): String {
        val recent = bossChat.takeLast(4).joinToString("\n") {
            (role, text) -> role + ": " + text.take(300)
        }
        return bossTeaching() +
            "\nThis is normal chat. Reply directly in the same " +
            "language as the user, short and natural. No JSON, no " +
            "plan. You cannot message workers in normal chat — if " +
            "the user wants work or a message sent to workers, say " +
            "you will make a plan card for their OK. Never say " +
            "sent/done for worker work.\n\nRECENT CHAT:\n" + recent +
            "\n\nUSER: " + order
    }

    private fun bossPlanPrompt(order: String): String {
        val mgr = manager()
        val workerLines = employees.joinToString("\n") { emp ->
            "- " + emp.name +
                (if (emp.id == managerId()) " [MANAGER]" else " [WORKER]") +
                (if (emp.role.isNotEmpty()) " (" + emp.role + ")" else "") +
                " · " + statusText(emp) +
                if (emp.paused) " · paused" else ""
        }
        val recent = bossChat.takeLast(12).joinToString("\n") { (role, text) ->
            role + ": " + text.take(600)
        }
        return bossTeaching() + "\n" +
            "You are only the brain: you think, plan, give orders " +
            "and check. Everything is made by Muse accounts below.\n\n" +
            "ROLES:\n" +
            "1) BOSS (you): plan, order, final check and account.\n" +
            "2) MANAGER (" + (mgr?.name ?: "not chosen yet") + "): a Muse " +
            "account WITH tools (ffmpeg, render, edit, make files). All " +
            "raw parts go to the Manager, who edits/renders/joins them " +
            "into ONE final file and gives that file.\n" +
            "3) WORKERS: Muse accounts who make raw parts (script, " +
            "voice, image, scene, frames).\n\n" +
            "WORKFLOW: user order -> your plan -> user confirms -> " +
            "workers make raw parts -> raw parts and file info go to " +
            "the Manager with the order \"edit/render all these parts " +
            "and make one final file\" -> Manager gives the final " +
            "file -> you check it and give the account in chat.\n\n" +
            "TEAM:\n" + workerLines + "\n\n" +
            "RECENT CHAT:\n" + recent + "\n\n" +
            "USER'S NEW MESSAGE:\n" + order + "\n\n" +
            "Decide: normal question/chat -> answer directly. Work -> " +
            "make a plan. If the user only wants a message sent or " +
            "to talk to workers (like \"message both\", \"talk to " +
            "them\", \"tell T2\"), that IS work: make a plan with " +
            "one task for each named worker, or every ready worker " +
            "for \"both/all\", needs_manager=false. TASK = ONLY " +
            "the real message/work for that worker, saaf karke. " +
            "NEVER put the user's instruction words in task: no " +
            "\"T1 ko hi bolo\", no \"dono ko bolo\", no \"usse " +
            "poochho\" — task is what the worker reads, e.g. " +
            "\"Hi\", \"Kal video banana hai\", \"Kitna kaam hua " +
            "hai? Status batao.\", or the full real script/file " +
            "task. Naam/instruction alag, message alag. Manager " +
            "command (\"Manager ko bolo final bana de\"): " +
            "needs_manager=true, manager_task = real final order, " +
            "tasks empty if no worker part. File attached: task " +
            "must say clearly what to do with the attached file. " +
            "Command samajh na aaye (kis ko/kya pakka nahi) to " +
            "plan MAT banao: type chat me ek chhota sawaal " +
            "Hinglish me poochho. Galat order kabhi mat bhejo. " +
            "In the " +
            "plan reply NEVER say sent/done — only that the plan " +
            "is ready for the user's OK. Reply short, in the " +
            "user's language, no strange talk. Raw-part tasks go only to WORKERS who are " +
            "signed in and not paused (never give raw tasks to the " +
            "Manager when a worker is ready). Set needs_manager=true " +
            "when a final file must be edited/rendered/joined (video, " +
            "audio, image file, merged file); then write manager_task: " +
            "clear final-assembly order for the Manager (what to edit, " +
            "render, join, exact final file name/format). For text-only " +
            "work needs_manager=false and manager_task empty. If the " +
            "named worker is paused/not signed in, or no worker is " +
            "ready, do not plan; explain in a chat reply.\n\n" +
            "Reply ONLY with JSON, no other text. For chat:\n" +
            "{\"type\":\"chat\",\"reply\":\"your answer\"}\n" +
            "For work:\n" +
            "{\"type\":\"plan\",\"reply\":\"short line about the plan\"," +
            "\"needs_manager\":true," +
            "\"manager_task\":\"final assembly order for Manager\"," +
            "\"tasks\":[{\"employee\":\"WorkerName\"," +
            "\"task\":\"raw part task\"}]}\n" +
            "Write reply, tasks and manager_task in the same language " +
            "as the user's message."
    }

    private fun handleBossReply(raw: String) {
        val obj = try {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start >= 0 && end > start) {
                JSONObject(raw.substring(start, end + 1))
            } else null
        } catch (e: Exception) {
            null
        }
        if (obj == null) {
            // JSON nahi aaya to seedha chat jawab mano.
            appendBossMessage("boss", bossTruthGuard(raw))
            refreshBossActions()
            return
        }
        val type = obj.optString("type")
        val reply = obj.optString("reply")
        if (type != "plan") {
            appendBossMessage("boss", bossTruthGuard(
                if (reply.isNotBlank()) reply else raw))
            refreshBossActions()
            return
        }
        bossNeedsManager = obj.optBoolean("needs_manager", false)
        bossManagerTask = obj.optString("manager_task").trim()
        val mgr = manager()
        val ready = employees.filter {
            it.status != STATUS_LOGIN_NAHI && !it.paused &&
                (it.id != managerId() || !bossNeedsManager)
        }
        val plan = mutableListOf<Pair<String, String>>()
        val used = mutableSetOf<String>()
        val arr = obj.optJSONArray("tasks")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val name = item.optString("employee").trim()
                val task = item.optString("task").trim()
                if (name.isEmpty() || task.isEmpty()) continue
                val worker = ready.firstOrNull {
                    it.name.equals(name, ignoreCase = true)
                } ?: continue
                if (!used.add(worker.id)) continue
                plan.add(worker.id to task)
            }
        }
        if (plan.isEmpty() && !(bossNeedsManager && managerReady())) {
            appendBossMessage("boss",
                (if (reply.isNotBlank()) reply + "\n\n" else "") +
                    "I could not make a plan for a ready worker. " +
                    "Check that a worker is signed in and not paused, " +
                    "then tell me the work again.")
            refreshBossActions()
            return
        }
        if (bossNeedsManager && bossManagerTask.isEmpty()) {
            bossManagerTask = "Edit/render all the raw parts from the " +
                "workers and make one final file for this order: " + bossOrder
        }
        bossPendingPlan = plan
        bossWorkOrder = bossOrder
        bossWorkSessionId = activeBossSessionId
        val sb = StringBuilder()
        if (reply.isNotBlank()) {
            sb.append(bossTruthGuard(reply)).append("\n\n")
        }
        sb.append("Plan — who gets what work:")
        for ((empId, task) in plan) {
            val emp = employeeById(empId) ?: continue
            sb.append("\n\n• ").append(emp.name)
            if (emp.role.isNotEmpty()) sb.append(" (").append(emp.role).append(")")
            sb.append(" — ").append(when {
                emp.paused -> "PAUSED hai, order nahi jayega. " +
                    "Team me resume karo."
                emp.status == STATUS_LOGIN_NAHI ->
                    "LOGIN NAHI hai, order nahi jayega. " +
                    "Neeche Open dabakar sign in karo."
                emp.status == STATUS_LOGIN_HAI -> "login hai, ready hai."
                else -> "login haal pakka nahi, bhejne se pehle " +
                    "app khud check karega."
            })
            sb.append("\n").append(emp.name)
                .append(" ko ye asal message jayega:\n\"")
                .append(task).append("\"")
        }
        val notInPlan = employees.filter { e ->
            plan.none { it.first == e.id } &&
                (e.paused || e.status == STATUS_LOGIN_NAHI) &&
                !(bossNeedsManager && e.id == managerId())
        }
        if (notInPlan.isNotEmpty()) {
            sb.append("\n\nPlan me nahi liye gaye (ready nahi):")
            for (e in notInPlan) {
                sb.append("\n• ").append(e.name).append(" — ")
                    .append(if (e.paused) "paused hai."
                        else "login nahi hai.")
            }
        }
        if (bossNeedsManager) {
            sb.append("\n\nMANAGER step — ")
            sb.append(mgr?.name ?: "not chosen")
            sb.append(" ko ye asal order jayega:\n\"")
                .append(bossManagerTask).append("\"")
            if (!managerReady()) {
                sb.append("\n\nManager is not ready. Choose a Manager " +
                    "in Team (tap a worker, tap \"Make Manager\"), " +
                    "sign them in and resume them. The plan will not " +
                    "start until the Manager is ready.")
            }
        }
        if (bossFileName.isNotEmpty()) {
            sb.append("\n\nFile saath jayegi: ").append(bossFileName)
        }
        sb.append("\n\nUpar asal message dekho — galat lage to " +
            "neeche Edit dabakar badal do. Tap \"Send plan to " +
            "workers\" to start. " +
            "No work will be sent without your OK.")
        appendBossMessage("plan", sb.toString())
        addTask("Boss order",
            "BOSS → " + plan.joinToString(", ") {
                employeeById(it.first)?.name ?: "worker"
            } + if (bossNeedsManager) {
                " → Manager " + (mgr?.name ?: "not chosen")
            } else "", bossOrder, "", "Chat")
        updateActiveTask("plan ready — waiting for your OK")
        bossStatusLabel.text = "Plan is ready. Check it and confirm or cancel."
        notifyUser("Boss plan ready", "Check the plan in Boss chat.")
        refreshBossActions()
    }

    // Plan card par asal message user badal sake, bhejne se pehle.
    private fun editPlanTask(empId: String) {
        val plan = bossPendingPlan ?: return
        val emp = employeeById(empId) ?: return
        val current = plan.firstOrNull { it.first == empId }?.second
            ?: return
        val field = EditText(this).apply {
            setText(current)
            setSelection(text.length)
            minLines = 2
        }
        AlertDialog.Builder(this)
            .setTitle(emp.name + " ko ye message jayega")
            .setView(field)
            .setPositiveButton("Save") { _, _ ->
                val newTask = field.text.toString().trim()
                if (newTask.isNotEmpty()) {
                    bossPendingPlan = plan.map {
                        if (it.first == empId) it.first to newTask
                        else it
                    }
                    appendBossMessage("plan", emp.name +
                        " ko ab ye asal message jayega:\n\"" +
                        newTask + "\"\n\nSahi hai to \"Send " +
                        "plan to workers\" dabao.")
                    refreshBossActions()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun editManagerTask() {
        val field = EditText(this).apply {
            setText(bossManagerTask)
            setSelection(text.length)
            minLines = 2
        }
        AlertDialog.Builder(this)
            .setTitle("Manager ko ye order jayega")
            .setView(field)
            .setPositiveButton("Save") { _, _ ->
                val newTask = field.text.toString().trim()
                if (newTask.isNotEmpty()) {
                    bossManagerTask = newTask
                    appendBossMessage("plan",
                        "Manager ko ab ye asal order jayega:\n\"" +
                        newTask + "\"\n\nSahi hai to \"Send " +
                        "plan to workers\" dabao.")
                    refreshBossActions()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmBossPlan() {
        val plan = bossPendingPlan ?: return
        if (busy && (flowStage == "boss_working" ||
                flowStage == "boss_manager")) {
            bossStatusLabel.text = "Bro, pehla kaam peeche chal " +
                "raha hai. Plan ready rakha hai — woh khatm hote " +
                "hi \"Send plan to workers\" dabana."
            updateBossProgress()
            return
        }
        bossPendingPlan = null
        workerReplies.clear()
        finalReplyText = ""
        // File worker ko bhi jaye jahan plan me lage: wahi file har
        // worker ke kaam ke saath jod do.
        pendingFileName = bossFileName
        pendingFileMime = bossFileMime
        pendingFileB64 = bossFileB64
        pendingFileSize = bossFileSize
        pendingFilePath = bossFilePath
        pendingFileZipList = bossFileZipList
        val skippedPlan = mutableListOf<String>()
        val jobs = plan.mapNotNull { (empId, task) ->
            val emp = employeeById(empId)
            when {
                emp == null -> null
                emp.paused -> {
                    skippedPlan.add(emp.name + " (paused hai)")
                    null
                }
                emp.status == STATUS_LOGIN_NAHI -> {
                    skippedPlan.add(emp.name + " (login nahi hai)")
                    null
                }
                else -> makeJob(emp, task, tag = "worker",
                    attachFile = true)
            }
        }
        if (skippedPlan.isNotEmpty()) {
            appendBossMessage("system",
                "Inko order nahi jayega: " +
                    skippedPlan.joinToString(", ") +
                    ". Team me Open karke theek karo, phir Boss " +
                    "ko phir bolo.")
        }
        clearPendingFile()
        managerReply = ""
        if (jobs.isEmpty() && bossNeedsManager && managerReady()) {
            appendBossMessage("system",
                "Plan confirmed. Manager is making the final file.")
            bossStatusLabel.text = "Manager is working..."
            refreshBossActions()
            sendToManager()
            return
        }
        if (jobs.isEmpty()) {
            updateActiveTask("failed — no ready worker in the plan",
                terminal = true)
            appendBossMessage("boss",
                "No ready worker was left in the plan, so work was not sent. " +
                    "Resume or sign in a worker, then tell me again.")
            refreshBossActions()
            return
        }
        flowStage = "boss_working"
        stopRequested = false
        bossStopRequested = false
        bossPlanWorkers = jobs.map { it.employeeId }
        updateActiveTask("running — work assigned by Boss")
        if (!enqueue(jobs)) {
            flowStage = "none"
            bossPlanWorkers = listOf()
            updateActiveTask("failed — work not sent", terminal = true)
            appendBossMessage("boss",
                "Work could not be sent. Let running work finish, " +
                    "then tell me the work again.")
            bossStatusLabel.text = "Work was not sent."
            refreshBossActions()
            return
        }
        // Enqueue matlab sent nahi. Pakka sent tabhi bolenge jab
        // order Muse chat me dikhega (onSent).
        appendBossMessage("system", "Plan confirmed. " +
            jobs.size + " worker(s) ko bhej raha hu — pehle " +
            "login/connect check hoga, order Muse chat me " +
            "dikhne par yahan pakka sent aayega." +
            if (bossNeedsManager) " Then Manager " +
                (manager()?.name ?: "") + " will make one final file."
            else "")
        for (job in jobs) {
            val emp = employeeById(job.employeeId)
            appendBossMessage("system", (emp?.name ?: "Worker") +
                " — bhej raha hu, saboot ka intezaar...")
        }
        bossStatusLabel.text = "Workers are working..."
        refreshBossActions()
    }

    private fun cancelBossPlan() {
        bossPendingPlan = null
        bossNeedsManager = false
        bossManagerTask = ""

        updateActiveTask("stopped — plan cancelled",
            "Plan cancelled. No work was sent.", terminal = true)
        appendBossMessage("system", "Plan cancelled. No work was sent.")
        bossStatusLabel.text = "Plan cancelled."
        refreshBossActions()
    }

    // Raw part Manager ko: edit/render/jod kar EK final file.
    private fun sendToManager() {
        val mgr = manager()
        if (mgr == null || !managerReady()) {
            flowStage = "none"
            updateActiveTask("failed — Manager not ready", terminal = true)
            appendBossMessage("boss",
                "Manager is not ready, so the final file was not made. " +
                    "Choose a Manager in Team, sign them in, resume " +
                    "them, then tell me the work again. Worker replies " +
                    "are in the Work tab.")
            refreshBossActions()
            return
        }
        val sb = StringBuilder()
        sb.append("You are the MANAGER. You have the tools: ffmpeg, ")
        sb.append("render, edit, make files. The BOSS planned this work ")
        sb.append("and workers made the raw parts. Now edit/render/join ")
        sb.append("all these parts and make ONE final file.\n\n")
        sb.append("User's real order:\n")
        sb.append(bossWorkOrder.ifEmpty { bossOrder }).append("\n\n")
        sb.append("Boss order for you (final assembly):\n")
        sb.append(bossManagerTask).append("\n\n")
        sb.append("Raw parts from workers (replies and file info):\n")
        if (workerReplies.isEmpty()) {
            sb.append("(no worker raw part — make everything yourself ")
            sb.append("and give one final file.)\n")
        }
        for ((empId, reply) in workerReplies) {
            val emp = employeeById(empId)
            sb.append("\n--- ").append(emp?.name ?: "Worker")
            if (emp != null && emp.role.isNotEmpty()) {
                sb.append(" (").append(emp.role).append(")")
            }
            sb.append(" ---\n").append(reply.take(12000)).append("\n")
        }
        sb.append("\nMake the final file now. When done, reply with: ")
        sb.append("final file name and path, what you edited/rendered, ")
        sb.append("and anything missing. Give the actual file, not ")
        sb.append("only an explanation.")
        flowStage = "boss_manager"
        stopRequested = false
        updateActiveTask("running — Manager is making the final file")
        bossStatusLabel.text = "Manager " + mgr.name +
            " ko bhej raha hu — order Muse chat me dikhne " +
            "par pakka sent aayega..."
        pendingFileName = bossFileName
        pendingFileMime = bossFileMime
        pendingFileB64 = bossFileB64
        pendingFileSize = bossFileSize
        pendingFilePath = bossFilePath
        pendingFileZipList = bossFileZipList
        val job = makeJob(mgr, sb.toString(), tag = "manager",
            attachFile = true)
        clearPendingFile()
        refreshBossActions()
        if (!enqueue(listOf(job))) {
            flowStage = "none"
            updateActiveTask("failed — Manager work not sent",
                terminal = true)
            appendBossMessage("boss",
                "Manager work could not be sent. Let running work " +
                    "finish, then tell me the work again.")
            refreshBossActions()
        }
    }

    private fun bossFinalJoin() {
        if (bossStopRequested || stopRequested) {
            flowStage = "none"
            val replies = workerReplies.entries.joinToString("\n\n") { (id, r) ->
                (employeeById(id)?.name ?: "Worker") + "'s reply:\n" + r
            }
            updateActiveTask("stopped — you stopped it", replies,
                terminal = true)
            appendBossMessage("system",
                "Stopped. Worker replies are in the Work tab.")
            bossStatusLabel.text = "Stopped."
            refreshBossActions()
            return
        }
        if (workerReplies.isEmpty() && managerReply.isEmpty()) {
            flowStage = "none"
            updateActiveTask("failed — no worker reply received",
                terminal = true)
            appendBossMessage("boss",
                "No worker reply came. Check sign-in and internet, " +
                    "then tell me the work again.")
            refreshBossActions()
            return
        }
        if (bossBusy) {
            // User Boss se baat kar raha hai: final jawab uske baad
            // khud aayega, baat beech me nahi kategi.
            pendingBossFinal = true
            updateBossProgress("Sab reply aa gaya bro — Boss baat " +
                "khatm karke final jawab dega.")
            return
        }
        bossBusy = true
        bossStopRequested = false
        val seq = ++bossCallSeq
        bossStatusLabel.text = "All replies received. Boss is joining " +
            "the final answer..."
        refreshBossActions()
        updateBossProgress()
        val sb = StringBuilder()
        sb.append("You are the BOSS — only the brain, no tools, no ")
        sb.append("ffmpeg. You did not make or join anything yourself; ")
        sb.append("workers made raw parts and the Manager made the ")
        sb.append("final file. Check everything and give the final ")
        sb.append("account. The user's real order was:\n\n")
        sb.append(bossWorkOrder.ifEmpty { bossOrder })
        sb.append("\n\nWorkers' replies:\n")
        for ((empId, reply) in workerReplies) {
            val emp = employeeById(empId)
            sb.append("\n--- ").append(emp?.name ?: "Worker")
            if (emp != null && emp.role.isNotEmpty()) {
                sb.append(" (").append(emp.role).append(")")
            }
            sb.append(" ---\n").append(reply.take(12000)).append("\n")
        }
        if (managerReply.isNotEmpty()) {
            sb.append("\nManager (").append(manager()?.name ?: "Manager")
            sb.append(") final assembly reply and file info:\n")
            sb.append(managerReply.take(12000)).append("\n")
        }
        sb.append("\nGive the final answer SHORT: maximum 6 lines, " +
            "in the same language as the order. Do not repeat " +
            "worker replies word for word — they are already in " +
            "their own cards. Only: what is done, final file " +
            "name/path if any, anything failed, 1-2 line account. " +
            "If a final file was made, " +
            "clearly write its name/path from the Manager reply. If a " +
            "worker or Manager failed, clearly say that part was not " +
            "done — do not claim you made it. At the end give a short " +
            "account: who did what (workers raw parts, Manager final " +
            "file). Reply with the final answer only, no JSON.")
        val prompt = sb.toString()
        val thread = Thread {
            val result = geminiCall(prompt)
            runOnUiThread {
                if (seq != bossCallSeq) return@runOnUiThread
                bossBusy = false
                geminiThread = null
                flowStage = "none"
                refreshBossCard()
                refreshTabBadges()
                if (bossStopRequested) {
                    updateActiveTask("stopped — you stopped it",
                        workerReplies.values.joinToString("\n\n"),
                        terminal = true)
                    bossStatusLabel.text = "Stopped."
                    refreshBossActions()
                    return@runOnUiThread
                }
                val filesNote = tasks.firstOrNull { it.id == activeTaskId }
                    ?.filesText ?: ""
                if (result.ok) {
                    finalReplyText = result.text
                    finalBlock = "BOSS FINAL ANSWER:\n\n" + result.text +
                        if (filesNote.isEmpty()) "" else "\n\n" + filesNote
                    renderResults()
                    updateActiveTask(
                        if (taskFailCount > 0) "done — some part failed"
                        else "done", result.text, terminal = true)
                    appendBossMessage("final",
                        "Final" + (manager()?.let {
                            " — Manager " + it.name } ?: "") +
                            "\n\n" + result.text +
                            if (filesNote.isEmpty()) ""
                            else "\n\n" + filesNote)
                    bossStatusLabel.text = "Done · " + result.model +
                        " · Key " + result.slot
                    statusView.text = "Done! Final answer is in Boss chat."
                    notifyUser("Work completed",
                        "Boss final answer is ready in Boss chat.")
                } else {
                    val joined = (workerReplies.entries
                        .joinToString("\n\n") { (id, r) ->
                            (employeeById(id)?.name ?: "Worker") +
                                "'s reply:\n" + r
                        }) +
                        if (managerReply.isEmpty()) ""
                        else "\n\nManager final assembly:\n" + managerReply
                    finalReplyText = joined
                    updateActiveTask("done — some part failed", joined,
                        terminal = true)
                    appendBossMessage("final",
                        result.errorMsg + "\n\nWorker replies:\n\n" + joined)
                    bossStatusLabel.text = result.errorMsg
                    notifyUser("Work done, final not joined",
                        "Worker replies are in Boss chat.")
                }
                refreshBossActions()
                updateBossProgress()
                processBossQueue()
            }
        }
        geminiThread = thread
        thread.start()
    }

    // ---------- Approval list ----------

    private fun refreshApprovalList() {
        if (!::approvalContainer.isInitialized) return
        approvalContainer.removeAllViews()
        if (employees.isEmpty()) {
            approvalContainer.addView(label("No employee yet."))
            return
        }
        for (emp in employees) {
            val state = approvalStates[emp.id] ?: when (emp.status) {
                STATUS_LOGIN_NAHI -> "Not signed in — open page and sign in"
                STATUS_LOGIN_HAI -> "Not checked — tap \"Check approvals\""
                else -> "Sign-in not sure — tap check or open page"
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
                emp.name + if (emp.paused) "  •  Paused" else "",
                17f, colInk).apply {
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(12), 0, 0, dp(2))
            })
            rowView.addView(headRow)
            rowView.addView(label(state))
            val openButton = button("Open page, tap Allow",
                track = false, primary = true) {
                openEmployeePage(emp, approvalMode = true)
            }
            openButton.isEnabled = !updateDownloading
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
        saveApprovalStates()
        refreshTabBadges()
    }

    private fun saveApprovalStates() {
        val obj = JSONObject()
        for ((id, state) in approvalStates) obj.put(id, state)
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_APPROVAL_STATES, obj.toString())
            .putLong(KEY_APPROVAL_TIME, System.currentTimeMillis()).apply()
    }

    private fun loadApprovalStates() {
        val raw = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString(KEY_APPROVAL_STATES, null) ?: return
        try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                approvalStates[k] = obj.optString(k)
            }
        } catch (e: Exception) {
            approvalStates.clear()
        }
    }

    private fun queueApprovalCheckFor(emp: Employee) {
        if (updateDownloading) return
        if (emp.status == STATUS_LOGIN_NAHI) {
            refreshApprovalList()
            return
        }
        approvalStates[emp.id] = "Checking..."
        saveApprovalStates()
        refreshApprovalList()
        enqueue(listOf(Job(emp.id, "", probeOnly = true,
            tag = "approval_check")))
    }

    private fun displayStatus(status: String): String = when (status) {
        "chal raha hai", "running", "Running" -> "Running"
        "ruka (app band ho gaya tha)" -> "Stopped (app was closed)"
        "pura" -> "Done"
        "pura — kuch hissa fail hua" -> "Done — some parts failed"
        "fail — shuru nahi hua" -> "Failed — did not start"
        "chal raha hai — kaam baanta gaya" -> "Running — work assigned"
        "chal raha hai — wahi order sab workers ko gaya" ->
            "Running — same order sent to all workers"
        "plan taiyaar — pakka karne ka intezaar" ->
            "Plan ready — waiting for your OK"
        "plan samajh nahi aaya — tumhare chunav ka intezaar" ->
            "Plan not understood — waiting for your choice"
        "ruka — plan radd kiya" -> "Stopped — plan cancelled"
        "ruka — tumne roka" -> "Stopped — you stopped it"
        "ruka — master ruka hua hai" -> "Stopped — Master is paused"
        "fail — plan ke sab worker ruke hue the" ->
            "Failed — all workers in the plan were paused"
        "fail — kaam nahi gaya" -> "Failed — order not sent"
        "fail — final jawab nahi juda" -> "Failed — final answer not joined"
        "fail — master nahi mila" -> "Failed — Master not found"
        "fail — master se plan nahi aaya" -> "Failed — no plan from Master"
        "fail — koi worker jawab nahi aaya" -> "Failed — no worker reply"
        "stopped (app was closed)" -> "Stopped (app was closed)"
        "done" -> "Done"
        "done — some part failed" -> "Done — some parts failed"
        "fail" -> "Failed"
        else -> status
            .replace("failed — did not start", "Failed — did not start")
            .replace("running — work split", "Running — work assigned")
            .replace("running — same order sent to all workers",
                "Running — same order sent to all workers")
            .replace("plan ready — waiting for confirm",
                "Plan ready — waiting for your OK")
            .replace("plan not understood — waiting for your choice",
                "Plan not understood — waiting for your choice")
            .replace("stopped — plan cancelled", "Stopped — plan cancelled")
            .replace("stopped — you stopped it", "Stopped — you stopped it")
            .replace("stopped — master is paused", "Stopped — Master is paused")
            .replace("failed — all workers in the plan were paused",
                "Failed — all workers in the plan were paused")
            .replace("failed — work not sent", "Failed — order not sent")
            .replace("failed — final answer not joined",
                "Failed — final answer not joined")
            .replace("failed — master not found", "Failed — Master not found")
            .replace("failed — no plan from master",
                "Failed — no plan from Master")
            .replace("failed — no worker reply received",
                "Failed — no worker reply")
            .replace("fail — ", "Failed — ")
    }

    private fun displayKind(kind: String): String = when (kind) {
        "Order to everyone" -> "Order to all"
        else -> kind
    }

    private fun queueApprovalCheck() {
        if (updateDownloading) {
            statusView.text = "Update download ho raha hai, thoda ruko."
            return
        }
        val targets = employees.filter { it.status != STATUS_LOGIN_NAHI }
        if (targets.isEmpty()) {
            statusView.text = "No signed-in employee. Sign in first."
            refreshApprovalList()
            return
        }
        for (emp in targets) approvalStates[emp.id] = "Checking..."
        refreshApprovalList()
        statusView.text = "Checking approvals for all employees..."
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
        // App band hote time chal raha kaam ab done nahi mana jayega.
        var changed = false
        for (task in tasks) {
            if (task.status == "chal raha hai" || task.status == "running" ||
                task.status == "Running") {
                task.status = "Stopped (app was closed)"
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
            now, kind, target, order, "Running",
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
            (libraryFilter == "All" || task.orderType == libraryFilter) &&
                (query.isEmpty() ||
                    task.order.lowercase().contains(query) ||
                    task.target.lowercase().contains(query) ||
                    task.kind.lowercase().contains(query) ||
                    task.code.lowercase().contains(query) ||
                    task.finalText.lowercase().contains(query))
        }.sortedByDescending { it.favorite }
        if (shown.isEmpty()) {
            historyContainer.addView(label(
                if (tasks.isEmpty()) "No past work yet. " +
                    "Give the first work in Boss chat (Team tab, BOSS)."
                else "No work found for this search/filter."))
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
                    task.orderType + " • " + displayStatus(task.status) + " • " +
                    fmt.format(Date(task.timeMs)),
                14f, colMuted).apply { setPadding(0, 0, 0, dp(2)) })
            card.addView(label(shortOrder, 16f, colInk).apply {
                setPadding(0, 0, 0, dp(2))
            })
            card.addView(label("To: " + task.target + " • " + task.kind)
                .apply { setPadding(0, 0, 0, dp(4)) })
            val starButton = button(
                if (task.favorite) "Starred" else "Star",
                track = false, iconRes = R.drawable.ic_star) {
                task.favorite = !task.favorite
                saveTasks()
                refreshHistory()
            }
            starButton.textSize = 14f
            starButton.minHeight = dp(46)
            val trashButton = button("Delete", track = false, iconRes = R.drawable.ic_trash) {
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
            statusView.text = "This work is still running. Let it finish first."
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Delete this work?")
            .setMessage("Past work and its final answer will leave the library.")
            .setPositiveButton("Yes, delete") { _, _ ->
                tasks.remove(task)
                saveTasks()
                refreshHistory()
                statusView.text = "Work removed from library."
            }
            .setNegativeButton("No", null)
            .show()
    }

    private fun confirmClearHistory() {
        if (tasks.isEmpty()) {
            statusView.text = "History is already empty."
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Clear history?")
            .setMessage("All past work and final answers will leave the phone.")
            .setPositiveButton("Yes, clear") { _, _ ->
                tasks.clear()
                activeTaskId = null
                activeTaskOpen = false
                saveTasks()
                refreshHistory()
                statusView.text = "History cleared."
            }
            .setNegativeButton("No", null)
            .show()
    }

    private fun makeSelectedMaster() {
        val emp = selected() ?: run {
            statusView.text = "Pick an employee from the list first."
            return
        }
        masterId = emp.id
        saveEmployees()
        refreshList()
        if (::detailContainer.isInitialized &&
            detailContainer.visibility == View.VISIBLE) openEmployeeDetail(emp)
        statusView.text = emp.name + " is saved. Give work from Boss chat."
    }

    private fun setRoleSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pick an employee from the list first."
            return
        }
        emp.role = detailRoleInput.text.toString().trim()
        saveEmployees()
        refreshList()
        openEmployeeDetail(emp)
        statusView.text = if (emp.role.isEmpty()) emp.name + "'s role was removed."
            else emp.name + "'s role is set: " + emp.role
    }

    // New employee banao (alag account ke saath). Na bane to null
    // aur wajah status me. Login haal "not signed in" se shuru hota hai,
    // taaki page par bada Sign-in button dikhe.
    private fun createEmployee(name: String): Employee? {
        if (!defaultProfileUsed) {
            defaultProfileUsed = true
            return Employee(UUID.randomUUID().toString(), name, null,
                status = STATUS_LOGIN_NAHI)
        }
        if (!multiProfileSupported) {
            AlertDialog.Builder(this)
                .setTitle("Cannot add another employee")
                .setMessage(
                    "Keeping a separate second account is not possible on this phone. " +
                        "Instead of mixing accounts, the app is stopping here. " +
                        "Update Android System WebView from the Play Store and " +
                        "try again.")
                .setPositiveButton("Got it", null)
                .show()
            return null
        }
        val profileName = "emp_" + UUID.randomUUID().toString().replace("-", "")
        try {
            ProfileStore.getInstance().getOrCreateProfile(profileName)
        } catch (e: Exception) {
            statusView.text = "Separate account was not created. Try again."
            return null
        }
        return Employee(UUID.randomUUID().toString(), name, profileName,
            status = STATUS_LOGIN_NAHI)
    }

    private fun addEmployee() {
        val name = nameInput.text.toString().trim()
        if (name.isEmpty()) {
            statusView.text = "First write the employee name, like MH12."
            return
        }
        if (employees.any { it.name.equals(name, ignoreCase = true) }) {
            statusView.text = "An employee with this name already exists. Give a different name."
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
        statusView.text = emp.name + " added. Now tap the big \"Sign in\" " +
            "button and sign in with their own Muse account."
    }

    private fun renameSelected() {
        val emp = selected() ?: run {
            statusView.text = "Pick an employee from the list first."
            return
        }
        val name = detailNameInput.text.toString().trim()
        if (name.isEmpty()) {
            statusView.text = "Write the new name in the box, then tap \"Change name\"."
            return
        }
        if (employees.any { it.id != emp.id && it.name.equals(name, ignoreCase = true) }) {
            statusView.text = "An employee with this name already exists. Give a different name."
            return
        }
        emp.name = name
        saveEmployees()
        refreshList()
        openEmployeeDetail(emp)
        statusView.text = "Name changed: " + name
    }

    private fun resetChat() {
        val emp = selected() ?: run {
            statusView.text = "Pick an employee from the list first."
            return
        }
        emp.sessionId = null
        saveEmployees()
        statusView.text = emp.name + "'s new chat will start from the next order."
    }

    private fun confirmRemove() {
        val emp = selected() ?: run {
            statusView.text = "Pick an employee from the list first."
            return
        }
        if (emp.id in activeJobs) {
            statusView.text = emp.name + " is receiving an order, let it finish first."
            return
        }
        val warning = if (emp.profileName == null) {
            "\n\nThis is the first employee (with the old sign-in). Removing them will make that sign-in " +
                "disappear from this list."
        } else {
            "\n\nTheir sign-in will also be removed from the phone."
        }
        AlertDialog.Builder(this)
            .setTitle(emp.name + " — remove?")
            .setMessage("Employee will be removed from the list." + warning)
            .setPositiveButton("Yes, delete") { _, _ -> removeEmployee(emp) }
            .setNegativeButton("No", null)
            .show()
    }

    private fun removeEmployee(emp: Employee) {
        evictGateway(emp.id)
        approvalStates.remove(emp.id)
        saveApprovalStates()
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
        statusView.text = emp.name + " removed."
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
        // Muse page asal rang me khule: phone/app Dark theme WebView
        // ko black-white (algorithmic darkening / force dark) na kare.
        // Sign-in, Open aur Approval — teeno yahi createWebView use
        // karte hain, isliye teeno par rang sahi rahega.
        try {
            if (WebViewFeature.isFeatureSupported(
                    WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(
                    webView.settings, false)
            }
        } catch (e: Exception) { }
        try {
            @Suppress("DEPRECATION")
            if (WebViewFeature.isFeatureSupported(
                    WebViewFeature.FORCE_DARK)) {
                @Suppress("DEPRECATION")
                WebSettingsCompat.setForceDark(webView.settings,
                    WebSettingsCompat.FORCE_DARK_OFF)
            }
        } catch (e: Exception) { }
        webView.setBackgroundColor(Color.WHITE)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.databaseEnabled = true
        webView.settings.loadsImagesAutomatically = true
        // 1.18 fix: pehle sirf khaali WebChromeClient tha, isliye
        // kisi bhi MH ke Muse page me + dabane par document picker
        // khulta hi nahi tha — file attach hota hi nahi tha.
        // Ab har MH page (Sign-in / Open / Approval, teeno yahi
        // createWebView use karte hain) me + dabane par phone ka
        // document picker khulega aur chuni file Muse chat me
        // attach hogi. Chhupa gateway page picker nahi kholega.
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: WebChromeClient.FileChooserParams?
            ): Boolean {
                if (callback == null) return false
                if (view == null || view !== signInWebView) {
                    // Chhupa gateway page: picker mat kholo, lekin
                    // callback ko jawab zaroor do warna page atke.
                    callback.onReceiveValue(null)
                    return true
                }
                // Pichla callback bacha ho to use band karke naya lo.
                webFileCallback?.onReceiveValue(null)
                webFileCallback = callback
                val accept = params?.acceptTypes
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() } ?: emptyList()
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    // Muse page ne type diye hon aur woh sahi mime
                    // hon to picker wahi dikhaye; galat/extension
                    // wale type par sab document dikhenge.
                    val mimes = accept.filter { it.contains("/") }
                    if (mimes.isNotEmpty() &&
                        mimes.size == accept.size &&
                        !mimes.contains("*/*")) {
                        putExtra(Intent.EXTRA_MIME_TYPES,
                            mimes.toTypedArray())
                    }
                    if (params?.mode ==
                        WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                return try {
                    signInStatus.visibility = View.VISIBLE
                    signInStatus.text =
                        "Choose a document to attach to this chat."
                    startActivityForResult(intent, REQ_WEB_FILE)
                    true
                } catch (e: Exception) {
                    webFileCallback = null
                    callback.onReceiveValue(null)
                    signInStatus.visibility = View.VISIBLE
                    signInStatus.text = "Document picker did not open: " +
                        (e.message ?: "no reason given") +
                        ". Tap + again."
                    true
                }
            }
        }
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

    // Upar wala + Attach button: Muse page ke apne attach ko
    // dabata hai, phir document picker khulta hai (upar wala
    // onShowFileChooser) aur file isi MH ki chat me lagti hai.
    // Page par chat/attach na mile to wajah saaf dikhti hai,
    // chup-chaap kuch nahi hota.
    private fun attachInEmployeePage() {
        val webView = signInWebView
        if (webView == null) {
            signInStatus.visibility = View.VISIBLE
            signInStatus.text = "This Muse page is not open yet. " +
                "Wait for it to load, then tap + Attach again."
            return
        }
        val js = "(function(){var i=document.querySelector(" +
            "'input[type=file]');if(i){i.click();return 'input';}" +
            "var b=document.querySelector(" +
            "'button[aria-label*=\"ttach\" i]," +
            "button[aria-label*=\"pload\" i]," +
            "button[aria-label*=\"dd file\" i]');" +
            "if(b){b.click();return 'button';}return 'none';})()"
        try {
            webView.evaluateJavascript(js) { result ->
                if (result == null || result.contains("none")) {
                    signInStatus.visibility = View.VISIBLE
                    signInStatus.text = "Open a chat in this Muse " +
                        "account first, then tap + Attach. " +
                        "Muse's own + button in the chat also works."
                } else {
                    signInStatus.visibility = View.VISIBLE
                    signInStatus.text =
                        "Choose a document to attach to this chat."
                }
            }
        } catch (e: Exception) {
            signInStatus.visibility = View.VISIBLE
            signInStatus.text = "Attach did not open: " +
                (e.message ?: "no reason given") +
                ". Use Muse's own + button in the chat."
        }
    }

    private fun openSignIn() {
        val emp = selected() ?: run {
            statusView.text = "Pick an employee from the list first."
            return
        }
        openEmployeePage(emp, approvalMode = false)
    }

    private fun openEmployeePage(emp: Employee, approvalMode: Boolean,
                                 openMode: Boolean = false) {
        // Background kaam chale to bhi Muse page khule (asal rang me).
        closeSignIn(destroyOnly = true)
        val webView = createWebView(emp, signInContainer)
        if (webView == null) {
            statusView.text = emp.name + "'s separate account cannot be created on this phone" +
                ". Update the phone's browser part and try."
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
                    signInStatus.visibility = View.VISIBLE
                    signInStatus.text = "Page did not load: " +
                        error.description + " (code " + error.errorCode + ")"
                }
            }
        }
        signInTitle.text = emp.name
        if (approvalMode || openMode) {
            signInStatus.visibility = View.GONE
        } else {
            signInStatus.visibility = View.VISIBLE
            signInStatus.text =
                "Sign in with this employee's Muse account, then tap Back."
        }
        signInBackButton.text = "Back"
        closeEmployeeDetail()
        closeTaskPage()
        employeeContainer.visibility = View.GONE
        signInContainer.visibility = View.VISIBLE
        webView.loadUrl(MUSE_HOME)
    }

    private fun closeSignIn(destroyOnly: Boolean = false) {
        val emp = employeeById(signInEmployeeId)
        val wasApproval = signInApprovalMode
        val wasOpen = signInOpenMode
        signInApprovalMode = false
        signInOpenMode = false
        // Bacha hua document picker callback band karo, warna
        // Muse page ka + agli baar dead rahega.
        webFileCallback?.onReceiveValue(null)
        webFileCallback = null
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
            when {
                wasApproval -> {
                    // Sirf usi employee ka check, sab ka nahi.
                    showTab("approval")
                    statusView.text = "Back from " + emp.name +
                        ". Checking approvals..."
                    queueApprovalCheckFor(emp)
                }
                wasOpen -> {
                    // Chat/Open se wapas: wahi screen, bina wajah
                    // login check nahi (haal pakka ho to).
                    statusView.text = "Back from " + emp.name + "."
                    if (emp.status != STATUS_LOGIN_HAI) queueProbeFor(emp)
                }
                else -> {
                    selectedId = emp.id
                    openEmployeeDetail(emp)
                    if (emp.status != STATUS_LOGIN_HAI) {
                        statusView.text = "Checking sign-in for " +
                            emp.name + "..."
                        queueProbeFor(emp)
                    } else {
                        statusView.text = emp.name + " is signed in."
                    }
                }
            }
        }
    }

    // ---------- Order bhejna (chhupa hua gateway WebView) ----------

    private fun queueProbe() {
        val emp = selected() ?: run {
            statusView.text = "Pick an employee first."
            return
        }
        queueProbeFor(emp)
    }

    private fun queueProbeFor(emp: Employee) {
        if (updateDownloading) {
            statusView.text = "Update download ho raha hai, thoda ruko."
            return
        }
        statusView.text = emp.name + "'s sign-in is being checked..."
        enqueue(listOf(Job(emp.id, "", probeOnly = true, tag = "login_check")))
    }

    private fun sendToSelected() {
        val emp = selected() ?: run {
            statusView.text = "Choose an employee from the Team tab first."
            return
        }
        if (emp.paused) {
            statusView.text = emp.name + " is paused, order will not be sent. " +
                "Open their page in the Team tab and resume them."
            return
        }
        if (emp.status == STATUS_LOGIN_NAHI) {
            statusView.text = emp.name + " is not signed in. In the Team tab, " +
                "open their page and sign in."
            return
        }
        val order = orderInput.text.toString().trim()
        if (order.isEmpty()) {
            statusView.text = "Write the order first."
            return
        }
        addTask("Direct order", emp.name, order, emp.id, selectedOrderType)
        if (enqueue(listOf(makeJob(emp, order, attachFile = true,
                orderType = selectedOrderType)))) {
            clearPendingFile()
        } else {
            updateActiveTask("failed — did not start", terminal = true)
        }
    }

    private fun sendToAll() {
        val order = orderInput.text.toString().trim()
        if (order.isEmpty()) {
            statusView.text = "Write the order first."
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
            statusView.text = "No employee is ready (signed in and " +
                "not paused). Sign in first or resume a paused employee."
            return
        }
        if (skippedLogin > 0 || skippedPaused > 0) {
            statusView.text = "Skipped: " + skippedLogin +
                " without sign-in, " + skippedPaused + " paused. Sending to the remaining " +
                targets.size + "."
        }
        addTask("Order to all", targets.joinToString(", ") { it.name },
            order, "", selectedOrderType)
        if (enqueue(targets.map {
                makeJob(it, order, attachFile = true, orderType = selectedOrderType)
            })) {
            clearPendingFile()
        } else {
            updateActiveTask("failed — did not start", terminal = true)
        }
    }

    private fun enqueue(jobs: List<Job>): Boolean {
        if (updateDownloading) {
            statusView.text = "Update download ho raha hai, thoda ruko."
            return false
        }
        if (signInWebView != null) closeSignIn()
        if (!busy && activeJobs.isEmpty()) stopRequested = false
        for (job in jobs) {
            val emp = employeeById(job.employeeId) ?: continue
            queue.add(job)
            if (job.tag != "master_plan" && job.tag != "master_final" &&
                job.tag != "approval_check" && job.tag != "login_check" &&
                !job.tag.startsWith("profile_")) {
                setBlock(emp.id, emp.name + " — in line...")
            }
        }
        if (queue.isEmpty()) return false
        saveOutbox()
        refreshActionStates()
        processNext()
        return true
    }

    // ---------- Pakki queue (outbox) ----------
    // Bacha hua message phone me save rahe: app band/background ho
    // jaye to wapas khulne par khud jaye. Jo order Muse chat me
    // ja chuka tha (sentAck) woh dobara khud nahi jayega — duplicate
    // kaam na ho, woh "Phir bhejo" se user ke kehne par jayega.
    private fun isPersistable(job: Job): Boolean =
        !job.probeOnly && job.tag != "approval_check" &&
            job.tag != "login_check" &&
            !job.tag.startsWith("profile_")

    private fun saveOutbox() {
        try {
            val all = LinkedHashMap<String, Job>()
            for (job in activeJobs.values) all[job.id] = job
            for (job in queue) all[job.id] = job
            for (job in retryPendingJobs) all[job.id] = job
            val jobs = all.values.filter { isPersistable(it) }
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            if (jobs.isEmpty()) {
                prefs.edit().remove(KEY_OUTBOX).apply()
                return
            }
            val arr = org.json.JSONArray()
            for (job in jobs) {
                arr.put(org.json.JSONObject()
                    .put("id", job.id)
                    .put("employeeId", job.employeeId)
                    .put("order", job.order)
                    .put("tag", job.tag)
                    .put("fileName", job.fileName)
                    .put("fileMime", job.fileMime)
                    .put("filePath", job.filePath)
                    .put("fileSize", job.fileSize)
                    .put("attempts", job.attempts)
                    .put("sentAck", job.sentAck)
                    .put("state", job.state))
            }
            val meta = org.json.JSONObject()
                .put("jobs", arr)
                .put("flowStage", flowStage)
                .put("needsManager", bossNeedsManager)
                .put("managerTask", bossManagerTask)
                .put("workOrder", bossWorkOrder)
                .put("workSessionId", bossWorkSessionId)
                .put("planWorkers",
                    org.json.JSONArray(bossPlanWorkers))
            prefs.edit().putString(KEY_OUTBOX, meta.toString())
                .apply()
        } catch (e: Exception) { }
    }

    private fun clearOutbox() {
        try {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .remove(KEY_OUTBOX).apply()
        } catch (e: Exception) { }
    }

    private fun restoreOutbox() {
        if (updateDownloading) {
            handler.postDelayed({ restoreOutbox() }, 5000)
            return
        }
        val raw = try {
            getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(KEY_OUTBOX, null)
        } catch (e: Exception) { null } ?: return
        try {
            val meta = org.json.JSONObject(raw)
            val arr = meta.optJSONArray("jobs") ?: return
            val restored = mutableListOf<Job>()
            val alreadySent = mutableListOf<Job>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val empId = o.optString("employeeId")
                if (employeeById(empId) == null) continue
                val job = Job(empId, o.optString("order"),
                    probeOnly = false,
                    tag = o.optString("tag", "direct"),
                    fileName = o.optString("fileName"),
                    fileMime = o.optString("fileMime"),
                    filePath = o.optString("filePath"),
                    fileSize = o.optLong("fileSize", 0L),
                    id = o.optString("id").ifEmpty {
                        java.util.UUID.randomUUID().toString() },
                    attempts = o.optInt("attempts", 0),
                    sentAck = o.optBoolean("sentAck", false),
                    state = o.optString("state", "queued"))
                if (job.sentAck) alreadySent.add(job)
                else restored.add(job)
            }
            clearOutbox()
            if (restored.isEmpty() && alreadySent.isEmpty()) return
            val savedFlow = meta.optString("flowStage", "none")
            if (savedFlow == "boss_working" ||
                savedFlow == "boss_manager" ||
                savedFlow == "working" ||
                savedFlow == "planning" ||
                savedFlow == "finalizing") {
                flowStage = if (restored.any {
                        it.tag == "manager" }) "boss_manager"
                    else savedFlow
                bossNeedsManager =
                    meta.optBoolean("needsManager", false)
                bossManagerTask = meta.optString("managerTask")
                bossWorkOrder = meta.optString("workOrder")
                bossWorkSessionId =
                    meta.optString("workSessionId")
                val pw = meta.optJSONArray("planWorkers")
                if (pw != null) {
                    bossPlanWorkers = (0 until pw.length())
                        .map { pw.optString(it) }
                        .filter { it.isNotEmpty() }
                }
            }
            for (job in alreadySent) {
                failedJobs.removeAll {
                    it.employeeId == job.employeeId &&
                        it.tag == job.tag }
                failedJobs.add(job)
                val emp = employeeById(job.employeeId)
                appendBossMessage("system",
                    (emp?.name ?: "Worker") +
                        " ko order pehle ja chuka tha, reply " +
                        "baki reh gaya (app band ho gaya tha). " +
                        "Dobara bhejna hai to neeche " +
                        "\"Phir bhejo\" dabao — khud dobara " +
                        "nahi bheja, duplicate kaam na ho.")
            }
            if (restored.isNotEmpty()) {
                for (job in restored) {
                    job.state = "queued"
                    job.counted = false
                    if (job.tag == "worker")
                        workerReplies.remove(job.employeeId)
                }
                appendBossMessage("system",
                    "App band hone se bacha hua " +
                        restored.size +
                        " message mila — khud phir bhej raha hu.")
                statusView.text = "Bacha hua message phir " +
                    "bhej raha hu..."
                enqueue(restored)
            }
            refreshBossActions()
        } catch (e: Exception) {
            clearOutbox()
        }
    }

    // Fail hue message ek button se phir bhejo.
    private fun resendFailedJobs() {
        if (failedJobs.isEmpty()) return
        val ready = failedJobs.filter { job ->
            val emp = employeeById(job.employeeId)
            emp != null && !emp.paused &&
                emp.status != STATUS_LOGIN_NAHI
        }
        if (ready.isEmpty()) {
            statusView.text = "Worker ready nahi hai — login " +
                "karo ya resume karo, phir \"Phir bhejo\" dabao."
            refreshBossActions()
            return
        }
        failedJobs.removeAll(ready.toSet())
        for (job in ready) {
            job.attempts = 0
            job.sentAck = false
            job.counted = false
            job.retried = false
            job.state = "queued"
            if (job.tag == "worker")
                workerReplies.remove(job.employeeId)
            if (job.tag == "manager") managerReply = ""
        }
        flowStage = when {
            ready.any { it.tag == "manager" } -> "boss_manager"
            ready.any { it.tag == "worker" } -> {
                bossPlanWorkers = ready
                    .filter { it.tag == "worker" }
                    .map { it.employeeId }
                "boss_working"
            }
            else -> flowStage
        }
        stopRequested = false
        bossStopRequested = false
        appendBossMessage("system",
            "Phir bhej raha hu: " + ready.mapNotNull {
                employeeById(it.employeeId)?.name }
                .joinToString(", ") +
                ". Order Muse chat me dikhne par pakka " +
                "sent aayega.")
        if (!enqueue(ready)) {
            failedJobs.addAll(ready)
            flowStage = "none"
            appendBossMessage("boss",
                "Phir bhi nahi gaya. Thodi der baad " +
                    "\"Phir bhejo\" dabao.")
        }
        refreshBossActions()
    }

    // Ek try fail ho to khud dobara: kul 3 try (badi file par 2),
    // beech me ruk kar. Order ja chuka ho (sentAck) to dobara
    // kabhi khud nahi — duplicate kaam hoga.
    private fun scheduleRetry(emp: Employee, job: Job,
                              reason: String): Boolean {
        if (stopRequested || job.sentAck || job.probeOnly ||
            job.tag == "approval_check" ||
            job.tag == "login_check" ||
            job.tag.startsWith("profile_")) return false
        val maxAttempts =
            if (job.fileSize > 2 * 1024 * 1024) 2 else 3
        if (job.attempts >= maxAttempts) return false
        val delayMs = job.attempts * 4000L
        job.state = "retry_wait"
        evictGateway(emp.id)
        retryPendingJobs.add(job)
        val line = emp.name + " — message nahi gaya (" +
            reason + "). Khud dobara try " +
            (job.attempts + 1) + "/" + maxAttempts +
            " kar raha hu, tumhe kuch dabana nahi hai."
        statusView.text = line
        setBlock(emp.id, line)
        if (flowStage == "boss_working" ||
            flowStage == "boss_manager") {
            appendBossMessage("system", line)
            if (::bossStatusLabel.isInitialized)
                bossStatusLabel.text = line
        }
        updateBossProgress(line)
        saveOutbox()
        val gen = retryGen
        handler.postDelayed({
            if (gen != retryGen || stopRequested) return@postDelayed
            retryPendingJobs.remove(job)
            job.state = "queued"
            queue.addFirst(job)
            saveOutbox()
            processNext()
        }, delayMs)
        return true
    }

    // STOP TURANT: queue saaf, chal raha intezaar cancel, app usi
    // pal free. Jo order ja chuka woh Muse page par chal sakta hai,
    // wapas nahi aayega — lekin app uska intezaar nahi karegi.
    private fun stopFlow() {
        if (!busy && queue.isEmpty() && activeJobs.isEmpty()) {
            if (batchRunning) {
                batchRunning = false
                batchPaused = false
                statusView.text = "Batch stopped. " + batchDoneCount +
                    "/" + batchLines.size + " orders were done."
                notifyUser("Batch stopped", batchDoneCount.toString() + "/" +
                    batchLines.size + " orders done, the rest stopped.")
                refreshBatchUi()
                return
            }
            statusView.text = "Nothing is running right now."
            return
        }
        stopRequested = true
        retryGen++
        retryPendingJobs.clear()
        clearOutbox()
        queue.clear()
        activeTokens.clear()
        for ((_, wd) in activeWatchdogs) handler.removeCallbacks(wd)
        activeWatchdogs.clear()
        watchdog?.let { handler.removeCallbacks(it) }
        watchdog = null
        // Upload chal raha ho to Muse side ka aadha tukda saaf
        // karo, phir page band karo. App turant free hai; page
        // saaf hone ke liye kuch second peeche zinda rehta hai,
        // naya kaam naye page par chalega.
        for (empId in activeJobs.keys.toList()) {
            val wv = activeWebViews[empId]
            gatewayReady.remove(empId)
            gatewayCache.remove(empId)
            if (wv != null) {
                try {
                    wv.evaluateJavascript(
                        "window.__museUploadAbort && " +
                            "window.__museUploadAbort();", null)
                } catch (e: Exception) { }
                handler.postDelayed({
                    try {
                        hiddenHolder.removeView(wv)
                        wv.destroy()
                    } catch (e: Exception) { }
                }, 4000)
            }
        }
        uploadStates.clear()
        activeJobs.clear()
        activeWebViews.clear()
        busy = false
        currentJob = null
        gatewayWebView = null
        batchRunning = false
        batchPaused = false
        if (flowStage.startsWith("boss_") || flowStage == "planning" ||
            flowStage == "working" || flowStage == "finalizing") {
            flowStage = "none"
            if (activeTaskOpen) {
                updateActiveTask("stopped — you stopped it",
                    workerReplies.entries.joinToString("\n\n") { (id, r) ->
                        (employeeById(id)?.name ?: "Worker") +
                            "'s reply:\n" + r
                    }, terminal = true)
            }
        }
        statusView.text = "Stopped. Jo order ja chuka tha woh wapas " +
            "nahi aayega, lekin app turant free hai."
        refreshActionStates()
        refreshBossActions()
        updateBossProgress("")
    }

    private fun evictGateway(employeeId: String) {
        gatewayReady.remove(employeeId)
        gatewayCache.remove(employeeId)?.let {
            hiddenHolder.removeView(it)
            it.destroy()
        }
    }

    private fun cacheGateway(emp: Employee, webView: WebView) {
        gatewayCache.remove(emp.id)
        gatewayCache[emp.id] = webView
        gatewayReady.add(emp.id)
        while (gatewayCache.size > 3) {
            val oldest = gatewayCache.keys.firstOrNull {
                it != emp.id && it !in activeJobs
            } ?: break
            evictGateway(oldest)
        }
    }

    // Dispatcher: alag-alag employee ke kaam EK SAATH chalein (max 3),
    // taaki sab Muse ka reply jaldi aaye, ek-ek karke intezaar na ho.
    // Ek hi employee ke do kaam ek saath nahi chalenge.
    private fun processNext() {
        while (queue.isNotEmpty() && activeJobs.size < 3) {
            val idx = queue.indexOfFirst { it.employeeId !in activeJobs }
            if (idx < 0) break
            val job = queue.elementAt(idx)
            queue.remove(job)
            val emp = employeeById(job.employeeId)
            if (emp == null) continue
            startJob(emp, job)
        }
        busy = activeJobs.isNotEmpty() || queue.isNotEmpty() ||
            retryPendingJobs.isNotEmpty()
        if (!busy) currentJob = null
        refreshActionStates()
        refreshBossActions()
        updateBossProgress()
        if (activeJobs.isEmpty() && queue.isEmpty() &&
            retryPendingJobs.isEmpty()) {
            onQueueDrained()
            updateBossProgress()
        }
    }

    private fun startJob(emp: Employee, job: Job) {
        job.attempts++
        job.state = "sending"
        saveOutbox()
        busy = true
        currentJob = job
        currentToken++
        val token = currentToken
        activeJobs[emp.id] = job
        activeTokens[token] = emp.id
        saveOutbox()
        statusView.text = if (batchRunning) {
            "Batch " + (batchDoneCount + 1) + "/" + batchLines.size +
                " — " + emp.name + " is receiving the order..."
        } else {
            emp.name + ": starting..."
        }
        if (job.tag != "approval_check" && job.tag != "login_check" &&
            !job.tag.startsWith("profile_")) {
            setBlock(emp.id, emp.name + " — starting...")
        }
        updateBossProgress()
        val wd = Runnable {
            if (activeTokens[token] == emp.id) {
                evictGateway(emp.id)
                if (!job.sentAck &&
                    scheduleRetry(emp, job,
                        "jawab nahi aaya, time khatm")) {
                    finishCurrent(emp, "")
                } else {
                    if (isPersistable(job)) {
                        failedJobs.removeAll {
                            it.employeeId == emp.id &&
                                it.tag == job.tag }
                        failedJobs.add(job)
                    }
                    finishCurrent(emp, emp.name + " — failed\n" +
                        if (job.tag.startsWith("profile_"))
                            "Profile fetch time khatm (45 second). " +
                                "Internet/sign-in check karke phir tap karo."
                        else if (job.sentAck)
                            "Order Muse chat me gaya tha, " +
                                "lekin reply time par nahi aaya. " +
                                "Boss chat me \"Phir bhejo\" " +
                                "dabao to dobara jayega."
                        else "Message gaya hi nahi — time " +
                            "khatm. Internet check karke Boss " +
                            "chat me \"Phir bhejo\" dabao.")
                }
            }
        }
        activeWatchdogs[emp.id] = wd
        // Badi file tukdo me jane me time legi: size ke hisab se
        // intezaar, 100 MB par bhi beech me band na ho.
        val fileWaitMs = if (job.fileSize > 2 * 1024 * 1024)
            (job.fileSize / (1024 * 1024)) * 20 * 1000L else 0L
        handler.postDelayed(wd, when {
            job.tag.startsWith("profile_") -> 45 * 1000L
            job.probeOnly || job.tag == "approval_check" ||
                job.tag == "login_check" -> 2 * 60 * 1000L
            // Bhejna + reply: 11 minute, badi file par aur zyada.
            else -> 11 * 60 * 1000L + fileWaitMs
        })

        val cached = gatewayCache[emp.id]
        if (cached != null && emp.id in gatewayReady) {
            gatewayWebView = cached
            activeWebViews[emp.id] = cached
            cached.addJavascriptInterface(Bridge(emp.id, token), "AndroidBridge")
            injectGateway(emp, job, token, cached, cached = true)
            return
        }
        val webView = createWebView(emp, hiddenHolder)
        if (webView == null) {
            activeJobs.remove(emp.id)
            activeTokens.remove(token)
            activeWatchdogs.remove(emp.id)?.let {
                handler.removeCallbacks(it) }
            emp.status = STATUS_UNKNOWN
            saveEmployees()
            refreshList()
            if (job.tag == "approval_check") {
                approvalStates[emp.id] =
                    "not checked — separate account cannot be created"
                refreshApprovalList()
            } else {
                setBlock(emp.id, emp.name + " — failed\nA separate " +
                    "account cannot be created on this phone. " +
                    "Update the phone's browser part.")
            }
            if (job.tag == "worker") {
                workerReplies[emp.id] = "Failed — separate account " +
                    "cannot be created on this phone."
            }
            if (job.tag == "manager") {
                managerReply = "Failed — separate account cannot " +
                    "be created on this phone."
            }
            if (isPersistable(job)) {
                failedJobs.removeAll {
                    it.employeeId == emp.id && it.tag == job.tag }
                failedJobs.add(job)
            }
            if (activeTaskOpen && job.tag != "approval_check" &&
                !job.probeOnly && !job.counted) {
                taskFailCount++
                job.counted = true
            }
            return
        }
        gatewayWebView = webView
        activeWebViews[emp.id] = webView
        webView.addJavascriptInterface(Bridge(emp.id, token), "AndroidBridge")
        var injected = false
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                flushCookies(emp)
                if (!injected && activeTokens[token] == emp.id &&
                    url.startsWith(GATEWAY_PAGE)) {
                    injected = true
                    injectGateway(emp, job, token, webView)
                }
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame &&
                    activeTokens[token] == emp.id) {
                    evictGateway(emp.id)
                    if (!job.sentAck &&
                        scheduleRetry(emp, job,
                            "Muse tak pahuch nahi paya")) {
                        finishCurrent(emp, "")
                    } else {
                        if (isPersistable(job)) {
                            failedJobs.removeAll {
                                it.employeeId == emp.id &&
                                    it.tag == job.tag }
                            failedJobs.add(job)
                        }
                        finishCurrent(emp, emp.name +
                            " — failed\n" +
                            "Could not reach Muse. " +
                            "Boss chat me \"Phir bhejo\" dabao.")
                    }
                }
            }
        }
        webView.loadUrl(GATEWAY_PAGE)
    }

    // Badi file (2 MB se upar, 100 MB tak) cache se tukdo me
    // WebView ko do; har tukda Muse workspace me likha jata hai,
    // ack aane par agla tukda. Progress % aur MB dono dikhte hain.
    // Stop dabte hi ye thread ruk jata hai.
    private fun uploadFileChunks(employeeId: String, token: Int) {
        val emp = employeeById(employeeId) ?: return
        val job = activeJobs[employeeId] ?: return
        val state = uploadStates[token] ?: return
        fun evalJs(js: String) {
            runOnUiThread {
                activeWebViews[employeeId]
                    ?.evaluateJavascript(js, null)
            }
        }
        fun fail(msg: String) {
            evalJs("window.__museUploadFinish && " +
                "window.__museUploadFinish(false, " +
                JSONObject.quote(msg) + ");")
        }
        try {
            val file = java.io.File(job.filePath)
            if (!file.exists() || file.length() == 0L) {
                fail("File phone par nahi mili. File phir se " +
                    "lagao aur try karo.")
                return
            }
            val total = file.length()
            val chunkBytes = 384 * 1024
            val pieces = ((total + chunkBytes - 1) / chunkBytes)
                .toInt()
            java.io.FileInputStream(file).use { inp ->
                val buf = ByteArray(chunkBytes)
                var sent = 0L
                for (i in 0 until pieces) {
                    if (stopRequested ||
                        activeTokens[token] != employeeId) return
                    var filled = 0
                    while (filled < chunkBytes) {
                        val read = inp.read(buf, filled,
                            chunkBytes - filled)
                        if (read < 0) break
                        filled += read
                    }
                    if (filled == 0) break
                    val b64 = Base64.encodeToString(buf, 0, filled,
                        Base64.NO_WRAP)
                    state.ackFor = -1
                    evalJs("window.__museUploadChunk && " +
                        "window.__museUploadChunk(" + i + ", " +
                        pieces + ", " + JSONObject.quote(b64) + ");")
                    val deadline = System.currentTimeMillis() +
                        120 * 1000L
                    while (state.ackFor != i) {
                        if (stopRequested ||
                            activeTokens[token] != employeeId) return
                        if (System.currentTimeMillis() > deadline) {
                            fail("File upload ruk gaya tukde " +
                                (i + 1) + "/" + pieces +
                                " par (jawab nahi aaya). File " +
                                "nahi gayi. Internet check karke " +
                                "phir try karo.")
                            return
                        }
                        Thread.sleep(200)
                    }
                    if (!state.ackOk) {
                        fail("File upload fail hua tukde " +
                            (i + 1) + "/" + pieces + " par: " +
                            state.ackError.ifEmpty { "no reply" } +
                            ". File nahi gayi. Phir try karo.")
                        return
                    }
                    sent += filled
                    val pct = (sent * 100 / total).toInt()
                    val msg = "Uploading file " + pct + "% (" +
                        fileSizeText(sent) + " / " +
                        fileSizeText(total) + ")..."
                    runOnUiThread {
                        if (activeTokens[token] != employeeId)
                            return@runOnUiThread
                        statusView.text = emp.name + ": " + msg
                        if (::bossStatusLabel.isInitialized)
                            bossStatusLabel.text =
                                emp.name + ": " + msg
                        updateBossProgress(emp.name + ": " + msg)
                        setBlock(employeeId,
                            emp.name + " — " + msg)
                    }
                }
            }
            if (stopRequested ||
                activeTokens[token] != employeeId) return
            evalJs("window.__museUploadFinish && " +
                "window.__museUploadFinish(true, \"\");")
        } catch (e: Exception) {
            fail("File upload fail hua: " +
                (e.message ?: "no reason given") +
                ". File nahi gayi. Phir try karo.")
        } finally {
            uploadStates.remove(token)
        }
    }

    private fun injectGateway(emp: Employee, job: Job, token: Int,
                              webView: WebView,
                              cached: Boolean = false) {
        val bundle = gatewayBundle ?: try {
            assets.open("gateway.js").bufferedReader().use { it.readText() }
                .also { gatewayBundle = it }
        } catch (e: Exception) {
            finishCurrent(emp, emp.name + " — failed\nA part of the app was " +
                "not found. Install the new version of the app and try.")
            return
        }
        statusView.text = emp.name + ": " + when {
            job.tag == "approval_check" -> "Checking approvals..."
            job.tag == "login_check" -> "Checking sign-in..."
            job.tag.startsWith("profile_") -> "Working on profile file..."
            else -> "Sending order..."
        }
        val mode = when {
            job.tag == "approval_check" -> "approval"
            job.tag == "profile_read" -> "profile_read"
            job.tag == "profile_write" -> "profile_write"
            job.tag == "profile_list" -> "profile_list"
            job.probeOnly -> "probe"
            else -> "send"
        }
        // 2 MB tak file seedha order ke saath, usse badi tukdo me
        // upload hokar file_ref banegi (100 MB tak).
        val inlineB64 = if (job.filePath.isNotEmpty() &&
            job.fileSize in 1..(2L * 1024 * 1024)) {
            try {
                Base64.encodeToString(
                    java.io.File(job.filePath).readBytes(),
                    Base64.NO_WRAP)
            } catch (e: Exception) { "" }
        } else ""
        val script = ORDER_SCRIPT
            .replace("%ORDER%", JSONObject.quote(job.order))
            .replace("%SESSION%", JSONObject.quote(emp.sessionId ?: ""))
            .replace("%MODE%", JSONObject.quote(mode))
            .replace("%FILE_NAME%", JSONObject.quote(job.fileName))
            .replace("%FILE_MIME%", JSONObject.quote(job.fileMime))
            .replace("%FILE_B64%", JSONObject.quote(inlineB64))
            .replace("%FILE_SIZE%", job.fileSize.toString())
            .replace("%PROFILE_PATH%", JSONObject.quote(job.profilePath))
            .replace("%PROFILE_CONTENT%", JSONObject.quote(job.profileContent))
            // Preflight har baar: cached page ho tab bhi login/
            // connect pehle check, phir order. Galat haal par
            // order bhejna hi nahi.
            .replace("%SKIP_PROBE%", "false")
        if (cached) {
            webView.evaluateJavascript(script, null)
        } else {
            webView.evaluateJavascript(bundle) {
                if (activeTokens[token] == emp.id) {
                    cacheGateway(emp, webView)
                    webView.evaluateJavascript(script, null)
                }
            }
        }
    }

    private fun handleResult(employeeId: String, json: String) {
        val emp = employeeById(employeeId) ?: return
        val job = activeJobs[employeeId] ?: currentJob
        lastOutcomeOk = false
        lastOutcomeReply = ""
        try {
            val obj = JSONObject(json)
            if (obj.optBoolean("ok")) {
                emp.status = STATUS_LOGIN_HAI
                if (obj.optBoolean("approvalCheck")) {
                    approvalStates[emp.id] = approvalStateText(obj)
                    refreshApprovalList()
                    if (approvalStates[emp.id]?.contains("stuck", true) == true) {
                        notifyUser("Approval seems stuck",
                            emp.name + "'s work is stuck. In the app, open the page from the Approval " +
                                "tab and tap Allow.")
                    }
                    finishCurrent(emp, "")
                } else if (obj.optBoolean("profile")) {
                    handleProfileResult(emp, obj)
                    suppressDrainStatus = true
                    finishCurrent(emp, "")
                } else if (obj.optBoolean("probeOnly")) {
                    statusView.text = emp.name + " — signed in. Now you can send " +
                        "an order, or tap Open."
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
                                "Choice/approval seems stuck: " +
                                opts.joinToString(" / ") +
                                " — open the page from the Approval list and check."
                            approvalStates[emp.id] =
                                "choice/approval seems stuck: " +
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
                            notifyUser("Approval/choice is stuck",
                                emp.name + " gave options: " +
                                    opts.joinToString(" / ") +
                                    ". Reply in the app or open the page and tap Allow.")
                        }
                    }
                    lastOutcomeOk = true
                    if (job != null) failedJobs.removeAll {
                        it.id == job.id }
                    if (activeTaskOpen && job?.tag != "approval_check") {
                        taskOkCount++
                        job?.counted = true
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
                            lastOutcomeReply = "(text reply is empty, " +
                                "but a file has come — see below)"
                        }
                    }
                    if (job?.tag == "worker") {
                        workerReplies[emp.id] = lastOutcomeReply +
                            if (filesText.isEmpty()) "" else "\n\n" + filesText
                    }
                    if (job?.tag == "manager") {
                        managerReply = lastOutcomeReply +
                            if (filesText.isEmpty()) "" else "\n\n" + filesText
                    }
                    val block = when (job?.tag) {
                        "master_plan" -> emp.name +
                            " (Master) was making the plan — plan is below."
                        "master_final" -> emp.name +
                            " (Master) was joining the final answer — final answer is at the top." +
                            if (filesText.isEmpty()) "" else "\n\n" + filesText
                        else -> emp.name + "'s reply:\n\n" + lastOutcomeReply +
                            (if (filesText.isEmpty()) "" else "\n\n" + filesText) +
                            if (note.isNotEmpty()) "\n\nNote: " + note else ""
                    }
                    finishCurrent(emp, block)
                }
            } else {
                val step = obj.optString("step")
                if (step == "inject") evictGateway(emp.id)
                val probeStatus = obj.optInt("status", 0)
                val authFail = step == "probe" &&
                    probeStatus == 401
                if (obj.optBoolean("sentAck") && job != null)
                    job.sentAck = true
                if (!authFail && job != null && !job.sentAck &&
                    step != "approval" &&
                    scheduleRetry(emp, job, when (step) {
                        "probe" -> "login/connect check fail"
                        "inject" -> "Muse se judne wala hissa " +
                            "load nahi hua"
                        "upload" -> "file upload fail"
                        "send" -> "order Muse chat me dikha nahi"
                        else -> obj.optString("message")
                            .ifEmpty { "message nahi gaya" }
                    })) {
                    // Khud dobara try hoga; galat signed-out nahi,
                    // user ko kuch dabana nahi.
                    finishCurrent(emp, "")
                    return
                }
                if (authFail) emp.status = STATUS_LOGIN_NAHI
                if (job?.tag == "approval_check") {
                    approvalStates[emp.id] = if (authFail) {
                        "Not signed in — open page and sign in"
                    } else {
                        "Not checked — could not reach Muse. Try again."
                    }
                    refreshApprovalList()
                    finishCurrent(emp, "")
                    return
                }
                if (job != null && job.tag.startsWith("profile_")) {
                    val msg = if (authFail) {
                        emp.name + " is not signed in. Sign in first, " +
                            "then read or save the profile file."
                    } else if (step == "probe") {
                        "Could not reach Muse. Try again."
                    } else {
                        "Profile file work failed: " +
                            obj.optString("message")
                    }
                    profileFetching.remove(
                        emp.id + "|" + (job.profilePath))
                    val cacheNote = if (job.profilePath.isNotEmpty() &&
                        profileCacheGet(emp, job.profilePath) != null)
                        " Cache wala purana text dikh raha hai, " +
                            "baaki button chalte rahenge."
                    else " Baaki button chalte rahenge, phir tap karo."
                    if (::detailProfileStatus.isInitialized &&
                        selectedId == emp.id) {
                        detailProfileStatus.text = msg + cacheNote
                    }
                    statusView.text = msg
                    suppressDrainStatus = true
                    finishCurrent(emp, "")
                    return
                }
                if (job?.tag == "login_check") {
                    statusView.text = if (authFail) {
                        emp.name + " is not signed in. Tap Sign in."
                    } else {
                        "Could not reach Muse. Try again."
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
                    job?.counted = true
                }
                if (job?.tag == "worker") {
                    workerReplies[emp.id] = "Failed — " +
                        obj.optString("message")
                }
                if (job?.tag == "manager") {
                    managerReply = "Failed — " + obj.optString("message")
                }
                if (job != null && isPersistable(job)) {
                    failedJobs.removeAll {
                        it.employeeId == emp.id &&
                            it.tag == job.tag }
                    failedJobs.add(job)
                }
                finishCurrent(emp, emp.name + " — failed\n" +
                    "Exact wajah: " +
                    if (authFail)
                        "login nahi hai (Muse ne mana kiya). " +
                            "Neeche Open dabakar sign in karo, " +
                            "phir \"Phir bhejo\" dabao."
                    else if (step == "probe")
                        "Muse tak pahuch nahi paya (internet " +
                            "ya Muse band). Khud try kar liya, " +
                            "ab \"Phir bhejo\" dabao."
                    else obj.optString("message") +
                    "\n\nBoss chat me \"Phir bhejo\" dabao, " +
                    "wahi message dobara jayega.")
            }
        } catch (e: Exception) {
            if (job?.tag == "approval_check") {
                approvalStates[emp.id] = "not checked — open the page and check"
                refreshApprovalList()
                finishCurrent(emp, "")
                return
            }
            if (job != null && (job.tag.startsWith("profile_") ||
                    job.tag == "login_check")) {
                statusView.text = "Reply not understood. Try again."
                suppressDrainStatus = true
                finishCurrent(emp, "")
                return
            }
            if (activeTaskOpen && job != null && !job.probeOnly) {
                taskFailCount++
                job?.counted = true
            }
            if (job != null && !job.sentAck &&
                scheduleRetry(emp, job, "jawab samajh nahi aaya")) {
                finishCurrent(emp, "")
                return
            }
            if (job?.tag == "worker") workerReplies[emp.id] = "Failed — reply not understood"
            if (job?.tag == "manager") managerReply = "Failed — reply not understood"
            if (job != null && isPersistable(job)) {
                failedJobs.removeAll {
                    it.employeeId == emp.id && it.tag == job.tag }
                failedJobs.add(job)
            }
            finishCurrent(emp, emp.name + " — failed\n" +
                "Exact wajah: jawab samajh nahi aaya. Boss chat " +
                "me \"Phir bhejo\" dabao.")
        }
    }


    // Gateway ke sachhe signal se haalat: choice widget, session/turn
    // status, final jawab. Pakka approval card ka signal gateway me
    // nahi hai, isliye text me saaf likha hai of page par dikhega.
    // Answer ke saath aayi files of list. Preview app me nahi hai —
    // file Muse page par milegi, ye saaf likha jata hai.
    private fun filesTextFrom(obj: JSONObject): String {
        val arr = obj.optJSONArray("files") ?: return ""
        if (arr.length() == 0) return ""
        val sb = StringBuilder("Files received:\n")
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
        sb.append("Preview will not show in the app. To see the file, " +
            "open the employee's Muse page (Team tab → employee → Open).")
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
                return "choice/approval seems stuck: " + opts.joinToString(" / ") +
                    " — open the page and tap Allow/reply"
            }
        }
        val sessionStatus = obj.optString("sessionStatus")
        val turnStatus = obj.optString("turnStatus")
        val running = setOf("running", "in_progress", "queued", "pending",
            "started", "working")
        if (sessionStatus in running || turnStatus in running) {
            return "work is running or may be stuck on approval — " +
                "you will know for sure by opening the page"
        }
        if (!obj.optBoolean("hasSession")) {
            return "no chat yet — nothing stuck found"
        }
        if (obj.optBoolean("assistantFinal") || turnStatus == "completed" ||
            sessionStatus == "completed") {
            return "nothing stuck found — last reply is complete"
        }
        return "status not sure — open the page and check"
    }

    private fun finishCurrent(emp: Employee, blockText: String) {
        saveEmployees()
        val finishedJob = activeJobs.remove(emp.id) ?: currentJob
        if (finishedJob == null && emp.id !in activeWebViews) return
        if (activeTaskOpen && finishedJob != null && !finishedJob.probeOnly &&
            finishedJob.tag != "approval_check" && !finishedJob.counted &&
            blockText.contains("failed")) {
            taskFailCount++
            finishedJob.counted = true
        }
        activeWatchdogs.remove(emp.id)?.let { handler.removeCallbacks(it) }
        val doneTokens = activeTokens.filterValues { it == emp.id }.keys.toList()
        for (t in doneTokens) activeTokens.remove(t)
        val doneWebView = activeWebViews.remove(emp.id)
        doneWebView?.let {
            if (gatewayCache[emp.id] !== it) {
                hiddenHolder.removeView(it)
                it.destroy()
            }
        }
        if (gatewayWebView === doneWebView) gatewayWebView = null
        if (currentJob === finishedJob) {
            currentJob = activeJobs.values.firstOrNull()
        }
        busy = activeJobs.isNotEmpty() || queue.isNotEmpty()
        if (finishedJob?.tag != "approval_check" && blockText.isNotEmpty()) {
            setBlock(emp.id, blockText)
        }
        if (flowStage == "boss_manager" && finishedJob?.tag == "manager" &&
            blockText.isNotEmpty()) {
            appendBossMessage("system", "Manager " + emp.name +
                if (blockText.contains("failed")) " could not finish."
                else " finished the final file.")
            if (managerReply.isNotEmpty())
                appendBossMessage("worker:Manager " + emp.name,
                    managerReply)
        }
        if (flowStage == "boss_working" && finishedJob?.tag == "worker" &&
            blockText.isNotEmpty()) {
            val failed = blockText.contains("failed") ||
                blockText.contains("not understood")
            val waiting = bossPlanWorkers.filter {
                it !in workerReplies.keys }
                .mapNotNull { employeeById(it)?.name }
            appendBossMessage("system", emp.name +
                if (failed) " — reply did not come. Reason below."
                else " — reply received." +
                if (waiting.isEmpty()) " All worker replies are in."
                else " Waiting for: " + waiting.joinToString(", ") + ".")
            appendBossMessage("worker:" + emp.name,
                workerReplies[emp.id] ?: blockText)
            bossStatusLabel.text = emp.name +
                if (failed) " could not finish."
                else " finished." +
                if (waiting.isEmpty()) ""
                else " Waiting for " + waiting.joinToString(", ") + "."
        }
        saveEmployees()
        refreshList()
        processNext()
        saveOutbox()
        refreshBossActions()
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
            "The answer will appear here."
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
            statusView.text = "First write the big order, then tap \"Send to Master\"."
            return
        }
        val master = employeeById(masterId) ?: run {
            statusView.text = "Make an employee the Master first."
            return
        }
        if (master.paused) {
            statusView.text = "Master " + master.name + " is paused, " +
                "order will not be sent. Open their page in the Team tab and resume " +
                "them."
            return
        }
        if (master.status == STATUS_LOGIN_NAHI) {
            statusView.text = "Master " + master.name + " is not signed in. " +
                "Open their page in the Team tab and sign in, then give the order."
            return
        }
        val workers = workersOf(master)
        if (workers.isEmpty()) {
            statusView.text = "Apart from Master, no worker is ready " +
                "(signed in and not paused). Add another employee and sign in, " +
                "or resume a paused worker."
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
            "Image" -> "ORDER TYPE: Image. Write each task so that the " +
                "worker makes a real image and sends the file, not just text.\n\n"
            "Video" -> "ORDER TYPE: Video. Write each task so that the " +
                "worker makes a real video and sends the file, not just text.\n\n"
            else -> "ORDER TYPE: Chat.\n\n"
        }
        val prompt = "You are the master (boss). Below is the user's big order and " +
            "your workers list. Split the work among the workers.\n\n" +
            typeLine +
            "USER'S ORDER:\n" + order + "\n\nWORKERS:\n" + workerList + "\n\n" +
            "Give only JSON, no other text, no explanation. " +
            "Format must be exactly this:\n" +
            "{\"tasks\":[{\"employee\":\"WorkerName\",\"task\":\"small clear task given to them\"}]}\n" +
            "Rules: write the employee name exactly as in the list above; " +
            "give each worker at most one task; do not put a worker with no work in the " +
            "list; task should be small, clear and complete on its own; " +
            "write the task in the same language as the order."
        flowStage = "planning"
        statusView.text = "Master " + master.name + " is making the plan..."
        addTask("Master order", master.name + " (Master)", order, master.id,
            masterOrderType)
        if (enqueue(listOf(makeJob(master, prompt, tag = "master_plan",
                attachFile = true)))) {
            clearPendingFile()
        } else {
            flowStage = "none"
            updateActiveTask("failed — did not start", terminal = true)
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
        val sb = StringBuilder("Master's plan — who gets what work:\n")
        for ((empId, task) in plan) {
            val emp = employeeById(empId) ?: continue
            sb.append("\n• ").append(emp.name)
            if (emp.role.isNotEmpty()) sb.append(" (").append(emp.role).append(")")
            if (emp.paused) sb.append(" — PAUSED, will be skipped on confirm")
            sb.append(":\n").append(task).append("\n")
        }
        sb.append("\nIf the plan looks right, tap \"OK, assign the work\". " +
            "No work will be sent without confirming.")
        planView.text = sb.toString()
        fallbackButton.visibility = View.GONE
        planContainer.visibility = View.VISIBLE
        statusView.text = "Plan is ready. Check it and confirm or cancel."
    }

    private fun showPlanFailed(master: Employee, rawReply: String) {
        pendingPlan = null
        planView.text = "Master " + master.name + "'s plan was not understood, " +
            "so no work was split.\n\n" +
            "Master sent this:\n\n" + rawReply +
            "\n\nIf you want, tap \"Send same order to everyone\" — the same big order " +
            "will go to all workers and Master will join the final answer. Or change the order and " +
            "tap \"Send to Master\" again."
        fallbackButton.visibility = View.VISIBLE
        planContainer.visibility = View.VISIBLE
        updateActiveTask("plan not understood — waiting for your choice", rawReply)
        statusView.text = "Plan not understood. Tap the button below or try again."
    }

    private fun confirmPlan() {
        val plan = pendingPlan ?: run {
            statusView.text = "There is no plan to confirm."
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
            updateActiveTask("failed — all workers in the plan were paused",
                terminal = true)
            statusView.text = "All workers in the plan are paused, work was not " +
                "sent. Resume them first, then give the order again."
            notifyUser("Work not sent", "All workers in the plan were paused.")
            return
        }
        flowStage = "working"
        statusView.text = "Plan confirmed. Splitting the work..." +
            if (pausedInPlan > 0) " (" + pausedInPlan +
                " paused worker skipped)" else ""
        updateActiveTask("running — work split")
        if (!enqueue(jobs)) {
            flowStage = "none"
            updateActiveTask("failed — work not sent", terminal = true)
        }
    }

    private fun cancelPlan() {
        pendingPlan = null
        planContainer.visibility = View.GONE
        flowStage = "none"
        updateActiveTask("stopped — plan cancelled", "Plan cancelled. No work was sent.",
            terminal = true)
        statusView.text = "Plan cancelled. No work was sent."
        notifyUser("Work stopped", "Plan cancelled, no work was sent.")
    }

    private fun fallbackSendAll() {
        val master = employeeById(masterId) ?: return
        val workers = workersOf(master)
        if (workers.isEmpty() || masterOrder.isEmpty()) {
            statusView.text = "Worker or order not found. Tap \"Send to Master\" again."
            return
        }
        planContainer.visibility = View.GONE
        workerReplies.clear()
        flowStage = "working"
        val pausedWorkers = employees.count {
            it.id != master.id && it.paused && it.status != STATUS_LOGIN_NAHI
        }
        statusView.text = "Sending the same order to all workers..." +
            if (pausedWorkers > 0) " (" + pausedWorkers +
                " paused worker skipped)" else ""
        val jobs = workers.map { makeJob(it, masterOrder, tag = "worker",
            attachFile = true, orderType = masterOrderType) }
        updateActiveTask("running — same order sent to all workers")
        if (enqueue(jobs)) {
            clearPendingFile()
        } else {
            flowStage = "none"
            updateActiveTask("failed — work not sent", terminal = true)
        }
    }

    private fun sendFinalToMaster() {
        val masterCheck = employeeById(masterId)
        if (masterCheck != null && masterCheck.paused) {
            flowStage = "none"
            updateActiveTask("stopped — master is paused",
                workerReplies.entries.joinToString("\n\n") { (id, reply) ->
                    (employeeById(id)?.name ?: "Worker") + "'s reply:\n" + reply
                }, terminal = true)
            statusView.text = "Master " + masterCheck.name + " is paused, " +
                "final answer not joined. Worker replies are below."
            notifyUser("Work stopped", "Master is paused, final answer not joined.")
            return
        }
        val master = employeeById(masterId) ?: run {
            flowStage = "none"
            statusView.text = "Master not found, final answer not joined. Worker replies are below."
            return
        }
        val sb = StringBuilder()
        sb.append("You are the master (boss). The user's real order was:\n\n")
        sb.append(masterOrder).append("\n\nWorkers' replies:\n")
        for ((empId, reply) in workerReplies) {
            val emp = employeeById(empId)
            sb.append("\n--- ").append(emp?.name ?: "Worker")
            if (emp != null && emp.role.isNotEmpty()) {
                sb.append(" (").append(emp.role).append(")")
            }
            sb.append(" ---\n").append(reply).append("\n")
        }
        sb.append("\nNow join the final answer clearly in one place, in the same language " +
            "as the order. If a worker failed, try to complete their work yourself " +
            "or clearly say that part was not done. " +
            "At the end, also give a short account: who did what.")
        flowStage = "finalizing"
        statusView.text = "All replies received. Master " + master.name +
            " is joining the final answer..."
        if (!enqueue(listOf(makeJob(master, sb.toString(), tag = "master_final")))) {
            flowStage = "none"
            updateActiveTask("failed — final answer not joined",
                workerReplies.values.joinToString("\n\n"), terminal = true)
        }
    }

    // Queue khali hone par master flow ka agla kadam.
    private fun onQueueDrained() {
        if (retryPendingJobs.isNotEmpty() ||
            activeJobs.isNotEmpty() || queue.isNotEmpty()) return
        if (batchRunning && flowStage == "none") {
            onBatchOrderDone()
            return
        }
        when (flowStage) {
            "boss_working" -> {
                val okWorkers = workerReplies.entries.filter {
                    !it.value.startsWith("Failed") }
                val failedWorkers = workerReplies.entries.filter {
                    it.value.startsWith("Failed") }
                val missing = bossPlanWorkers.filter {
                    it !in workerReplies.keys }
                if (missing.isNotEmpty()) {
                    appendBossMessage("system",
                        "Abhi reply baki hai: " + missing
                            .mapNotNull {
                                employeeById(it)?.name }
                            .joinToString(", ") +
                            ". Manager ko abhi nahi bheja.")
                }
                if (bossNeedsManager && !bossStopRequested &&
                    !stopRequested && okWorkers.isNotEmpty() &&
                    failedWorkers.isEmpty() &&
                    missing.isEmpty()) {
                    appendBossMessage("system",
                        "Sab raw part aa gaye. Manager " +
                            (manager()?.name ?: "") +
                            " ko final assembly ke liye " +
                            "bhej raha hu.")
                    sendToManager()
                } else {
                    if (bossNeedsManager &&
                        failedWorkers.isNotEmpty()) {
                        appendBossMessage("system",
                            "Manager ko final ke liye nahi " +
                                "bheja — inka raw part nahi " +
                                "aaya: " + failedWorkers
                                .mapNotNull {
                                    employeeById(it.key)?.name }
                                .joinToString(", ") +
                                ". Neeche \"Phir bhejo\" " +
                                "dabao, reply aane par Boss " +
                                "ko phir bolo.")
                    }
                    bossFinalJoin()
                }
            }
            "boss_manager" -> bossFinalJoin()
            "planning" -> {
                flowStage = "none"
                val master = employeeById(masterId)
                if (stopRequested) {
                    updateActiveTask("stopped — you stopped it", terminal = true)
                    statusView.text = "Stopped. The plan will not move ahead."
                    notifyUser("Work stopped", "Master's plan was stopped.")
                    return
                }
                if (master == null) {
                    updateActiveTask("failed — master not found", terminal = true)
                    statusView.text = "Master not found. Try again."
                    notifyUser("Work failed", "Master not found.")
                    return
                }
                if (!lastOutcomeOk) {
                    updateActiveTask("failed — no plan from master", terminal = true)
                    statusView.text = "No plan came from Master. See the reason above, " +
                        "fix sign-in/internet and tap \"Send to Master\" again."
                    notifyUser("Work failed", "No plan came from Master.")
                    return
                }
                val plan = parsePlan(lastOutcomeReply, master)
                if (plan == null) showPlanFailed(master, lastOutcomeReply)
                else {
                    updateActiveTask("plan ready — waiting for confirm")
                    showPlanPreview(plan)
                }
            }
            "working" -> {
                if (stopRequested) {
                    flowStage = "none"
                    updateActiveTask("stopped — you stopped it",
                        workerReplies.entries.joinToString("\n\n") { (id, reply) ->
                            (employeeById(id)?.name ?: "Worker") + "'s reply:\n" + reply
                        }, terminal = true)
                    statusView.text = "Stopped. Replies already received are " +
                        "below; final answer was not joined."
                    notifyUser("Work stopped", "Worker work was stopped.")
                    return
                }
                if (workerReplies.isEmpty()) {
                    flowStage = "none"
                    updateActiveTask("failed — no worker reply received", terminal = true)
                    statusView.text = "No worker reply received. Try again."
                    notifyUser("Work failed", "No worker reply received.")
                    return
                }
                sendFinalToMaster()
            }
            "finalizing" -> {
                flowStage = "none"
                if (stopRequested) {
                    updateActiveTask("stopped — you stopped it",
                        workerReplies.values.joinToString("\n\n"), terminal = true)
                    statusView.text = "Stopped. Worker replies are below."
                    notifyUser("Work stopped", "Stopped before the final answer was joined.")
                    return
                }
                if (lastOutcomeOk) {
                    finalReplyText = lastOutcomeReply
                    val filesNote = tasks.firstOrNull { it.id == activeTaskId }
                        ?.filesText ?: ""
                    updateActiveTask(
                        if (taskFailCount > 0) "done — some part failed" else "done",
                        lastOutcomeReply, terminal = true)
                    finalBlock = "MASTER'S FINAL ANSWER:\n\n" + lastOutcomeReply +
                        if (filesNote.isEmpty()) "" else "\n\n" + filesNote
                    renderResults()
                    statusView.text = "Done! Final answer is at the top, " +
                        "below is each worker's reply with their name."
                    notifyUser("Work completed",
                        "Master's final answer is ready. See the Work tab in the app.")
                } else {
                    finalBlock = "MASTER'S FINAL ANSWER not joined (no reply from " +
                        "master). Below is each worker's reply — " +
                        "copy everything with \"Copy answer\"."
                    renderResults()
                    updateActiveTask("failed — final answer not joined",
                        workerReplies.entries.joinToString("\n\n") { (id, reply) ->
                            (employeeById(id)?.name ?: "Worker") + "'s reply:\n" + reply
                        }, terminal = true)
                    statusView.text = "Final answer not joined, but worker replies are below."
                    notifyUser("Work failed", "Final answer could not be combined; worker answers are in the app.")
                }
            }
            else -> {
                val activeKind = tasks.firstOrNull { it.id == activeTaskId }?.kind
                if (activeTaskOpen && (activeKind == "Direct order" ||
                        activeKind == "Order to everyone" || activeKind == "Follow-up")) {
                    val finalText = resultBlocks.values.joinToString("\n\n———\n\n")
                    when {
                        stopRequested -> {
                            updateActiveTask("stopped — you stopped it",
                                finalText, terminal = true)
                            notifyUser("Work stopped", "Order stopped.")
                        }
                        taskOkCount > 0 && taskFailCount > 0 -> {
                            updateActiveTask("done — some part failed",
                                finalText, terminal = true)
                            notifyUser("Work done, some failed",
                                "Some answers came, some did not. Check in the app.")
                        }
                        taskOkCount > 0 -> {
                            updateActiveTask("done", finalText, terminal = true)
                            notifyUser("Work completed",
                                "Answer is ready. See the Work tab in the app.")
                        }
                        else -> {
                            updateActiveTask("fail", finalText, terminal = true)
                            notifyUser("Work failed",
                                "No answer came. See the reason in the app.")
                        }
                    }
                }
                if (suppressDrainStatus) {
                    suppressDrainStatus = false
                } else {
                    statusView.text = if (stopRequested) {
                        "Stopped. The answers received so far are below."
                    } else {
                        "All done. Answer is below."
                    }
                }
            }
        }
        refreshSetupGuide()
    }

    private fun copyFinal() {
        if (finalReplyText.isBlank()) {
            statusView.text = "Final answer has not come yet. Give an order to the master first."
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Master's final answer", finalReplyText))
        statusView.text = "Final answer copied. Paste it wherever you like."
    }

    private fun copyResults() {
        val text = resultView.text.toString()
        if (text.isBlank() || text == "The answer will appear here.") {
            statusView.text = "Wait for the answer before copying."
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Muse's answer", text))
        statusView.text = "Answer copied. Paste it wherever you like."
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
            batchCheckLabel.text = "List check: " + valid.size + " correct orders, " +
                invalid + " wrong lines" +
                if (invalid > 0) " (empty " + emptyCount + ", too long " +
                    longCount + ", more than 100 " + overCount + ")" else "" +
                ". At most 100 orders will run."
        }
        if (showOnly) {
            statusView.text = if (valid.isEmpty()) {
                "No correct order. Write one order per line."
            } else {
                valid.size.toString() + " correct orders are ready. " +
                    "Tap \"Start batch\"."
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
            statusView.text = "File picker did not open. Try again."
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
            } ?: throw Exception("file did not open")
            if (bytes.size > 512 * 1024) {
                statusView.text = "List file is too big. Choose a smaller file."
                return
            }
            var text = String(bytes, Charsets.UTF_8)
            // CSV ho to har line jaisi hai waisi ek order mani jayegi.
            if (text.startsWith("\uFEFF")) text = text.substring(1)
            batchInput.setText(text)
            checkBatchList(showOnly = false)
            statusView.text = "List is in the box. Check it and " +
                "Tap \"Start batch\"."
        } catch (e: Exception) {
            statusView.text = "List file could not be read. Choose another file."
        }
    }

    private fun startBatch() {
        if (batchRunning) {
            statusView.text = "A batch is already running. First " +
                "finish or stop it."
            return
        }
        if (busy || updateDownloading) {
            statusView.text = "Work is running. Let it finish first."
            return
        }
        val (valid, invalid) = checkBatchList(showOnly = false)
        if (valid.isEmpty()) {
            statusView.text = "No correct order. Write one order per line."
            return
        }
        if (invalid > 0) {
            AlertDialog.Builder(this)
                .setTitle("Skip the wrong lines?")
                .setMessage(invalid.toString() + " wrong lines skipped, run " +
                    valid.size + " correct orders?")
                .setPositiveButton("Yes, run them") { _, _ -> beginBatch(valid) }
                .setNegativeButton("No, I'll fix them", null)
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
        statusView.text = "Batch started: total " + batchLines.size + " order."
        runNextBatchOrder()
    }

    private fun runNextBatchOrder() {
        if (!batchRunning) return
        if (batchPaused) {
            refreshBatchUi()
            statusView.text = "Batch is paused. " + batchDoneCount +
                "/" + batchLines.size + " done. Tap \"Resume batch\"."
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
                        if (master == null) "Master not selected"
                        else if (master.paused) "Master is paused"
                        else "Master is not signed in")
                    return
                }
                targets = listOf(master)
                targetName = master.name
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
                        "No employee is ready")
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
                        if (emp == null) "Employee not selected"
                        else if (emp.paused) emp.name + " is paused"
                        else emp.name + " is not signed in")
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
            updateActiveTask("failed — did not start", terminal = true)
            batchFailedLines.add(order)
            batchDoneCount++
            batchIndex++
            refreshBatchUi()
            handler.post { runNextBatchOrder() }
        }
    }

    private fun failBatchOrderWithoutSending(order: String, why: String) {
        addTask("Batch order", "—", order, "", selectedOrderType)
        updateActiveTask("fail — " + why, why + ". Order not sent.",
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
                updateActiveTask("stopped — you stopped it", finalText, terminal = true)
                batchDoneCount++
                batchIndex++
                finishBatch(stopped = true)
                return
            }
            taskOkCount > 0 && taskFailCount > 0 -> {
                updateActiveTask("done — some part failed", finalText,
                    terminal = true)
                batchOkCount++
                if (order.isNotEmpty()) batchFailedLines.add(order)
            }
            taskOkCount > 0 -> {
                updateActiveTask("done", finalText, terminal = true)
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
            statusView.text = "Batch is paused. " + batchDoneCount +
                "/" + batchLines.size + " done. Tap \"Resume batch\"."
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
            "Batch stopped. " + batchDoneCount + "/" + total +
                " orders done, " + failCount + " fail, " +
                batchSkippedPaused + " paused employees skipped."
        } else {
            "Batch finished: " + batchOkCount + "/" + total +
                " correct, " + failCount + " fail, " +
                batchSkippedPaused + " paused employees skipped."
        }
        notifyUser(
            if (stopped) "Batch stopped" else "Batch finished",
            batchOkCount.toString() + "/" + total + " correct, " +
                failCount + " fail.")
        refreshBatchUi()
    }

    private fun toggleBatchPause() {
        if (!batchRunning) {
            statusView.text = "Batch is not running."
            return
        }
        batchPaused = !batchPaused
        refreshBatchUi()
        if (batchPaused) {
            statusView.text = "Batch will pause — the running order will finish, " +
                "the rest will wait in line."
        } else {
            statusView.text = "Batch is running again."
            if (!busy) runNextBatchOrder()
        }
    }

    private fun stopBatchFromUi() {
        if (!batchRunning && !busy) {
            statusView.text = "Batch is not running."
            return
        }
        stopFlow()
    }

    private fun retryFailedBatch() {
        if (batchRunning || busy) {
            statusView.text = "Work is running. Let it finish first."
            return
        }
        if (batchFailedLines.isEmpty()) {
            statusView.text = "No failed orders."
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
                "Batch is paused: " + batchDoneCount + "/" +
                    batchLines.size + " done."
            batchRunning ->
                "Batch running: " + batchDoneCount + "/" +
                    batchLines.size + " done."
            batchLines.isNotEmpty() ->
                "Last batch: " + batchDoneCount + "/" + batchLines.size +
                    " done, " + batchOkCount + " correct."
            else -> "Batch is not running yet. Choose a list and start."
        }
        if (::batchPauseButton.isInitialized) {
            batchPauseButton.text =
                if (batchPaused) "Resume batch" else "Pause batch"
            batchPauseButton.isEnabled = batchRunning
            batchPauseButton.alpha = if (batchRunning) 1f else 0.45f
        }
        if (::batchFailedLabel.isInitialized) {
            batchFailedLabel.text = if (batchFailedLines.isEmpty()) ""
                else "Failed orders (" + batchFailedLines.size + "):\n" +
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
            statusView.text = "Pick an employee first."
            return null
        }
        if (updateDownloading) {
            statusView.text = "Update download ho raha hai, thoda ruko."
            return null
        }
        if (emp.status == STATUS_LOGIN_NAHI) {
            val msg = emp.name + " is not signed in. Sign in first, " +
                "then read/save the profile file."
            statusView.text = msg
            if (::detailProfileStatus.isInitialized) detailProfileStatus.text = msg
            return null
        }
        return emp
    }

    private fun profileCacheKey(emp: Employee, path: String) =
        "profile_cache_" + emp.id + "_" + path

    private fun profileCacheGet(emp: Employee, path: String): String? =
        getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString(profileCacheKey(emp, path), null)

    private fun profileCachePut(emp: Employee, path: String,
                                content: String) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(profileCacheKey(emp, path), content).apply()
    }

    // Background fetch: cache turant dikhe, peeche se taza aaye.
    // Screen/button kabhi band nahi hote.
    private fun profileRead() {
        val emp = profileEmployeeOrError() ?: return
        val path = detailProfilePath
        val cached = profileCacheGet(emp, path)
        if (cached != null) {
            detailProfileInput.setText(cached)
            detailProfileStatus.text = path +
                " cache se turant dikha raha hu, peeche se taza " +
                "la raha hu..."
        } else {
            detailProfileStatus.text = path +
                " peeche se la raha hu... baaki button chalte rahenge."
        }
        val key = emp.id + "|" + path
        if (key in profileFetching) return
        profileFetching.add(key)
        enqueue(listOf(Job(emp.id, "", probeOnly = false,
            tag = "profile_read", profilePath = path)))
    }

    private fun profileWrite() {
        val emp = profileEmployeeOrError() ?: return
        val content = detailProfileInput.text.toString()
        if (content.toByteArray(Charsets.UTF_8).size > 200 * 1024) {
            val msg = "Text is too big (over 200 KB). Make it smaller and save."
            statusView.text = msg
            detailProfileStatus.text = msg
            return
        }
        detailProfileStatus.text = detailProfilePath + " Saving to Muse..."
        enqueue(listOf(Job(emp.id, "", probeOnly = false, tag = "profile_write",
            profilePath = detailProfilePath, profileContent = content)))
    }

    private fun profileListSkills() {
        val emp = profileEmployeeOrError() ?: return
        val cached = profileCacheGet(emp, "workspace/custom-skills")
        if (cached != null) {
            renderSkillsList(cached.split("\n").filter { it.isNotEmpty() })
            detailProfileStatus.text =
                "Skills cache se turant dikha raha hu, peeche se " +
                    "taza la raha hu..."
        } else {
            detailProfileStatus.text =
                "Skills list peeche se la raha hu... baaki button " +
                    "chalte rahenge."
        }
        val key = emp.id + "|workspace/custom-skills"
        if (key in profileFetching) return
        profileFetching.add(key)
        enqueue(listOf(Job(emp.id, "", probeOnly = false,
            tag = "profile_list",
            profilePath = "workspace/custom-skills")))
    }

    private fun renderSkillsList(names: List<String>) {
        if (!::detailSkillsContainer.isInitialized) return
        detailSkillsContainer.removeAllViews()
        if (names.isEmpty()) {
            detailSkillsContainer.addView(label(
                "No skill found. Write a name below to save a new skill."))
        }
        for (name in names) {
            val b = button(name, track = false) {
                detailSkillInput.setText(name)
                detailProfileStatus.text = name +
                    " selected. Tap \"Read skill\"."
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

    private fun skillPathOrError(): String? {
        val name = detailSkillInput.text.toString().trim()
        val ok = name.isNotEmpty() && name != "." && name != ".." &&
            name.all { it.isLetterOrDigit() || it == '_' || it == '.' || it == '-' }
        if (!ok) {
            val msg = "Write a valid skill name (letters, numbers, _ . -), like my-skill."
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
        profileRead()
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
                profileFetching.remove(emp.id + "|" + path)
                profileCachePut(emp, path, content)
                if (::detailProfileInput.isInitialized &&
                    selectedId == emp.id && detailProfilePath == path) {
                    detailProfileInput.setText(content)
                }
                val msg = path + " taza aa gaya (" +
                    content.toByteArray(Charsets.UTF_8).size + " byte). " +
                    "Edit karke \"Save to Muse\" dabao."
                if (selectedId == emp.id) detailProfileStatus.text = msg
                statusView.text = emp.name + " of " + path + " read."
            }
            "profile_write" -> {
                val verified = obj.optBoolean("verified")
                val msg = if (verified) {
                    path + " saved to Muse and read back to " +
                        "confirm it too."
                } else {
                    path + " save sent, but could not confirm by reading back. " +
                        "Tap \"Read from Muse\" to check."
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
                profileFetching.remove(emp.id + "|" + path)
                profileCachePut(emp, path, names.joinToString("\n"))
                if (selectedId == emp.id) renderSkillsList(names)
                val msg = "Skills list taza aa gayi: " + names.size +
                    " skill."
                if (selectedId == emp.id) detailProfileStatus.text = msg
                statusView.text = emp.name + " of " + msg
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
            statusView.text = "Pick an employee first."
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
                    "This has no login, password or sign-in.\n" +
                    "If restoring creates a new employee, sign-in will be needed " +
                    "again.\n").toByteArray(Charsets.UTF_8))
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
            statusView.text = "Backup could not be created. Try again."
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
            statusView.text = "File picker did not open. Try again."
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
            } ?: throw Exception("file did not open")
            if (bytes.size > 5 * 1024 * 1024) {
                statusView.text = "Backup file is too big."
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
                statusView.text = "No data found in backup. Choose a correct ZIP/JSON."
                return
            }
            val obj = JSONObject(text)
            val empObj = obj.optJSONObject("employee")
            val name = empObj?.optString("name")?.trim() ?: ""
            if (empObj == null || name.isEmpty()) {
                statusView.text = "This does not look like a correct backup file."
                return
            }
            val existing = employees.firstOrNull {
                it.name.equals(name, ignoreCase = true)
            }
            if (existing != null) {
                AlertDialog.Builder(this)
                    .setTitle(name + " already exists")
                    .setMessage("What should I do with the backup data? Overwriting " +
                        "will change its handle/role/note and old work " +
                        "will be linked. Login will stay the same.")
                    .setPositiveButton("Overwrite existing") { _, _ ->
                        applyBackup(obj, existing, newName = null)
                    }
                    .setNegativeButton("Add with a new name") { _, _ ->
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
                    .setNeutralButton("Cancel", null)
                    .show()
            } else {
                applyBackup(obj, null, newName = name)
            }
        } catch (e: Exception) {
            statusView.text = "Backup could not be read. Choose a correct ZIP/JSON file."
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
            emp.name + " backup applied. " + added +
                " old tasks linked. Login is unchanged."
        } else {
            emp.name + " linked from backup. " + added +
                " old tasks linked. Now sign-in is needed again — " +
                "tap the big \"Sign in\"."
        }
    }

    // ---------- File jodna / final share-save ----------

    private fun fileSizeText(bytes: Long): String = when {
        bytes >= 1024 * 1024 ->
            String.format(java.util.Locale.US, "%.1f MB",
                bytes / 1048576.0)
        bytes >= 1024 -> (bytes / 1024).toString() + " KB"
        else -> bytes.toString() + " B"
    }

    // Boss zip khud nahi khol sakta: andar ki file list bata do,
    // asal zip worker/Manager ko jayegi.
    private fun zipEntryNames(path: String): String = try {
        val names = mutableListOf<String>()
        ZipInputStream(java.io.FileInputStream(path)).use { zip ->
            var e = zip.nextEntry
            while (e != null && names.size < 40) {
                names.add(e.name)
                e = zip.nextEntry
            }
        }
        names.joinToString(", ")
    } catch (e: Exception) { "" }

    private fun pickFile() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, REQ_PICK_FILE)
        } catch (e: Exception) {
            statusView.text = "File picker did not open: " +
                (e.message ?: "no reason given")
        }
    }

    private fun clearPendingFile(manual: Boolean = false) {
        pendingFileName = ""
        pendingFileMime = ""
        pendingFileB64 = ""
        pendingFileSize = 0
        pendingFilePath = ""
        pendingFileZipList = ""
        if (::fileLabel.isInitialized) {
            fileLabel.text = "File: none attached. (any type, up to 100 MB)"
        }
        refreshBossFileChip()
        if (manual) statusView.text = "Attached file removed."
    }

    private fun finalTextForExport(): String {
        if (finalReplyText.isNotBlank()) return finalReplyText
        val text = resultView.text.toString()
        return if (text.isBlank() || text == "The answer will appear here.") "" else text
    }

    private fun shareFinal() {
        val text = finalTextForExport()
        if (text.isBlank()) {
            statusView.text = "Wait for the answer before sharing."
            return
        }
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Muse Team final answer")
                putExtra(Intent.EXTRA_TEXT, text)
            }
            startActivity(Intent.createChooser(intent, "Share final answer"))
        } catch (e: Exception) {
            statusView.text = "Share page did not open: " +
                (e.message ?: "no reason given")
        }
    }

    private fun saveFinalTxt() {
        val text = finalTextForExport()
        if (text.isBlank()) {
            statusView.text = "Wait for the answer before saving."
            return
        }
        pendingSaveText = text
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/plain"
                putExtra(Intent.EXTRA_TITLE, "muse-team-final-answer.txt")
            }
            startActivityForResult(intent, REQ_SAVE_TXT)
        } catch (e: Exception) {
            statusView.text = "Save page did not open: " +
                (e.message ?: "no reason given")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        // MH ke Muse page ka document picker: chuni file Muse
        // chat ko do. Cancel par bhi callback ko jawab do, warna
        // + button us page par hamesha ke liye dead ho jayega.
        if (requestCode == REQ_WEB_FILE) {
            val callback = webFileCallback
            webFileCallback = null
            val uris = mutableListOf<Uri>()
            if (resultCode == RESULT_OK && data != null) {
                val clip = data.clipData
                if (clip != null) {
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i).uri?.let { uris.add(it) }
                    }
                }
                if (uris.isEmpty()) data.data?.let { uris.add(it) }
            }
            for (picked in uris) {
                try {
                    contentResolver.takePersistableUriPermission(
                        picked, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: Exception) { }
            }
            callback?.onReceiveValue(
                if (uris.isEmpty()) null else uris.toTypedArray())
            if (::signInStatus.isInitialized) {
                signInStatus.visibility = View.VISIBLE
                signInStatus.text = if (uris.isEmpty())
                    "No document chosen. Tap + Attach to try again."
                else "Document attached. Write your message " +
                    "and tap Send in Muse."
            }
            return
        }
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQ_PICK_FILE -> readPickedFile(uri)
            REQ_PICK_BATCH -> readBatchFile(uri)
            REQ_PICK_BACKUP -> readBackupFile(uri)
            REQ_SAVE_BACKUP -> {
                try {
                    val data = pendingBackupBytes
                        ?: throw Exception("backup is not ready")
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(data)
                    } ?: throw Exception("file did not open")
                    pendingBackupBytes = null
                    statusView.text = "Backup ZIP saved. It has no login " +
                        "or password."
                } catch (e: Exception) {
                    statusView.text = "Backup could not be saved. Try again."
                }
            }
            REQ_SAVE_TXT -> {
                try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(pendingSaveText.toByteArray(Charsets.UTF_8))
                    } ?: throw Exception("file did not open")
                    statusView.text = "Final answer saved to a .txt file."
                } catch (e: Exception) {
                    statusView.text = "File could not be saved: " +
                        (e.message ?: "no reason given")
                }
            }
        }
    }

    private fun readPickedFile(uri: Uri) {
        // File phone memory me poori nahi uthti: tukdo me app cache
        // me copy hoti hai, wahi se tukdo me worker ko jati hai.
        // Maximum limit 100 MB hai, file tukdo me jati hai.
        Thread {
            var cacheFile: java.io.File? = null
            try {
                var name = "file"
                var declaredSize = -1L
                contentResolver.query(uri, null, null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(
                                OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) name =
                                cursor.getString(idx) ?: name
                            val sIdx = cursor.getColumnIndex(
                                OpenableColumns.SIZE)
                            if (sIdx >= 0 && !cursor.isNull(sIdx))
                                declaredSize = cursor.getLong(sIdx)
                        }
                    }
            var mime = contentResolver.getType(uri) ?: ""
            if (mime.isEmpty() || mime == "application/octet-stream") {
                mime = when (name.substringAfterLast('.', "")
                        .lowercase()) {
                    "txt" -> "text/plain"
                    "md" -> "text/markdown"
                    "csv" -> "text/csv"
                    "json" -> "application/json"
                    "xml" -> "application/xml"
                    "html", "htm" -> "text/html"
                    "pdf" -> "application/pdf"
                    "zip" -> "application/zip"
                    "rar" -> "application/vnd.rar"
                    "7z" -> "application/x-7z-compressed"
                    "doc" -> "application/msword"
                    "docx" -> "application/vnd.openxmlformats-" +
                        "officedocument.wordprocessingml.document"
                    "xls" -> "application/vnd.ms-excel"
                    "xlsx" -> "application/vnd.openxmlformats-" +
                        "officedocument.spreadsheetml.sheet"
                    "ppt" -> "application/vnd.ms-powerpoint"
                    "pptx" -> "application/vnd.openxmlformats-" +
                        "officedocument.presentationml.presentation"
                    "png" -> "image/png"
                    "jpg", "jpeg" -> "image/jpeg"
                    "webp" -> "image/webp"
                    "gif" -> "image/gif"
                    "mp4" -> "video/mp4"
                    "mov" -> "video/quicktime"
                    "webm" -> "video/webm"
                    "mkv" -> "video/x-matroska"
                    "avi" -> "video/x-msvideo"
                    "mp3" -> "audio/mpeg"
                    "wav" -> "audio/wav"
                    "ogg" -> "audio/ogg"
                    "m4a" -> "audio/mp4"
                    "aac" -> "audio/aac"
                    "flac" -> "audio/flac"
                    "apk" -> "application/vnd.android.package-archive"
                    else -> if (mime.isEmpty())
                        "application/octet-stream" else mime
                }
            }
            if (declaredSize > MAX_FILE_BYTES) {
                    val msg = "File is too big (" +
                        fileSizeText(declaredSize) +
                        "). Up to 100 MB will go. Make it smaller " +
                        "or zip it, then attach again."
                    runOnUiThread {
                        statusView.text = msg
                        if (::bossContainer.isInitialized &&
                            bossContainer.visibility == View.VISIBLE)
                            appendBossMessage("system", msg)
                    }
                    return@Thread
                }
                val dir = java.io.File(cacheDir, "pending-upload")
                dir.mkdirs()
                // Purani cache file saaf (ek din se purani).
                val cutoff = System.currentTimeMillis() -
                    24 * 60 * 60 * 1000L
                dir.listFiles()?.forEach {
                    if (it.lastModified() < cutoff) it.delete()
                }
                cacheFile = java.io.File(dir,
                    java.util.UUID.randomUUID().toString() + ".bin")
                var total = 0L
                val input = contentResolver.openInputStream(uri)
                    ?: throw Exception("file did not open")
                input.use { inp ->
                    java.io.FileOutputStream(cacheFile).use { out ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            val read = inp.read(buf)
                            if (read < 0) break
                            total += read
                            if (total > MAX_FILE_BYTES) break
                            out.write(buf, 0, read)
                        }
                    }
                }
                if (total > MAX_FILE_BYTES) {
                    cacheFile.delete()
                    val shown = if (declaredSize > 0) declaredSize
                        else total
                    val msg = "File is too big (" +
                        fileSizeText(shown) +
                        "). Up to 100 MB will go. Make it smaller " +
                        "or zip it, then attach again."
                    runOnUiThread {
                        statusView.text = msg
                        if (::bossContainer.isInitialized &&
                            bossContainer.visibility == View.VISIBLE)
                            appendBossMessage("system", msg)
                    }
                    return@Thread
                }
                if (total == 0L) {
                    cacheFile.delete()
                    runOnUiThread {
                        statusView.text =
                            "File is empty. Choose another file."
                    }
                    return@Thread
                }
                // Badi image (2-12 MB) chhoti karke bhejo taaki
                // Muse inline limit par fail na ho. Usse badi
                // image asal file bankar worker ko jayegi.
                var sendFile: java.io.File = cacheFile
                    ?: throw Exception("file did not open")
                var sendSize = total
                if (mime.startsWith("image/") &&
                    total > 2 * 1024 * 1024 &&
                    total <= 12 * 1024 * 1024) {
                    try {
                        val bytes = sendFile.readBytes()
                        val bmp = android.graphics.BitmapFactory
                            .decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) {
                            var quality = 85
                            var out = java.io.ByteArrayOutputStream()
                            bmp.compress(
                                android.graphics.Bitmap
                                    .CompressFormat.JPEG, quality, out)
                            while (out.size() > 2 * 1024 * 1024 &&
                                quality > 40) {
                                quality -= 15
                                out = java.io.ByteArrayOutputStream()
                                bmp.compress(
                                    android.graphics.Bitmap
                                        .CompressFormat.JPEG,
                                    quality, out)
                            }
                            if (out.size() in 1..(2 * 1024 * 1024)) {
                                val small = java.io.File(dir,
                                    java.util.UUID.randomUUID()
                                        .toString() + ".jpg")
                                small.writeBytes(out.toByteArray())
                                sendFile.delete()
                                sendFile = small
                                sendSize = small.length()
                                mime = "image/jpeg"
                                if (!name.lowercase()
                                        .endsWith(".jpg"))
                                    name += ".jpg"
                            }
                        }
                    } catch (e: Exception) { }
                }
                // Boss ko badi file khud padhne nahi denge (limit
                // ghutegi): 4 MB tak ki padhne wali file hi Boss ko
                // jati hai, badi par naam/size/type + zip list.
                val bossReadable = mime.startsWith("image/") ||
                    mime.startsWith("text/") || mime in setOf(
                        "application/pdf", "application/json",
                        "audio/wav", "audio/mpeg", "audio/ogg",
                        "audio/aac", "audio/flac", "audio/mp4",
                        "video/mp4", "video/mpeg",
                        "video/quicktime", "video/webm")
                val bossB64 = if (bossReadable &&
                    sendSize <= 4 * 1024 * 1024) {
                    Base64.encodeToString(sendFile.readBytes(),
                        Base64.NO_WRAP)
                } else ""
                val zipList = if (name.lowercase().endsWith(".zip"))
                    zipEntryNames(sendFile.absolutePath) else ""
                val finalName = name.take(120)
                val finalMime = mime
                val finalPath = sendFile.absolutePath
                runOnUiThread {
                    pendingFileName = finalName
                    pendingFileMime = finalMime
                    pendingFileSize = sendSize
                    pendingFileB64 = bossB64
                    pendingFilePath = finalPath
                    pendingFileZipList = zipList
                    fileLabel.text = "File attached: " +
                        pendingFileName + " (" +
                        fileSizeText(sendSize) +
                        ") — will go with the next order."
                    refreshBossFileChip()
                    statusView.text = if (bossB64.isNotEmpty())
                        "File attached. Now write and send the order."
                    else "File attached. Boss will get the name, " +
                        "size and type" +
                        if (zipList.isNotEmpty())
                            " and the list inside the zip" else "" +
                        " — the real file will go to the worker " +
                        "and Manager with the plan."
                    if (bossB64.isEmpty() &&
                        ::bossContainer.isInitialized &&
                        bossContainer.visibility == View.VISIBLE)
                        appendBossMessage("system",
                            statusView.text.toString())
                }
            } catch (e: Exception) {
                try { cacheFile?.delete() } catch (x: Exception) { }
                runOnUiThread {
                    statusView.text = "File could not be read: " +
                        (e.message ?: "no reason given") +
                        ". Choose another file."
                }
            }
        }.start()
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
            if (manual) statusView.text = "Update is downloading, wait."
            return
        }
        if (manual) statusView.text = "Checking for update..."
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
                            "Update check failed (status " + code + "). " +
                                "Check internet and try again."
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
                            "App is up to date. No update available."
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (manual) statusView.text =
                        "Update check failed: " + (e.message ?: "internet problem") +
                            ". Try again."
                }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private fun showUpdateDialog(
        latestCode: Long, latestName: String, apkUrl: String, note: String
    ) {
        val message = "New version " + latestName + " is ready." +
            if (note.isNotEmpty()) "\n\n" + note else ""
        AlertDialog.Builder(this)
            .setTitle("Update available")
            .setMessage(message + "\n\nLogin and employees will stay after updating.")
            .setPositiveButton("Update now") { _, _ ->
                startUpdateDownload(latestCode, apkUrl)
            }
            .setNegativeButton("Later", null)
            .show()
    }

    private fun startUpdateDownload(latestCode: Long, apkUrl: String) {
        if (busy) {
            statusView.text = "An order is being sent; let it finish first, then update."
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !packageManager.canRequestPackageInstalls()
        ) {
            AlertDialog.Builder(this)
                .setTitle("Install permission needed")
                .setMessage(
                    "To install the update, you must give this app permission. " +
                        "Tap \"Give permission\", there for this app turn " +
                        "\"Allow\" on, then come back and tap " +
                        "\"Check for update\" again.")
                .setPositiveButton("Allow") { _, _ ->
                    try {
                        startActivity(Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + packageName)))
                    } catch (e: Exception) {
                        statusView.text = "Settings did not open. Go to phone Settings and " +
                            "give this app install permission."
                    }
                }
                .setNegativeButton("Later", null)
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
                .setDescription("Downloading new version")
                .setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(
                    this, Environment.DIRECTORY_DOWNLOADS,
                    "app-update-" + latestCode + ".apk")
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            updateDownloadId = manager.enqueue(request)
            updateDownloading = true
            refreshActionStates()
            statusView.text = "Downloading update... 0%"
            registerUpdateReceiver()
            pollUpdateProgress(manager)
        } catch (e: Exception) {
            updateDownloading = false
            refreshActionStates()
            statusView.text = "Update download did not start: " +
                (e.message ?: "no reason given") + ". Try again."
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
                            statusView.text = "Downloading update... " +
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
            statusView.text = "Update could not be downloaded. Check internet and tap " +
                "\"Check for update\" again."
            return
        }
        statusView.text = "Update downloaded. Install page is opening."
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            statusView.text = "Install page did not open: " +
                (e.message ?: "no reason given") +
                ". Install from the app-update file in Downloads."
        }
    }

    override fun onDestroy() {
        unregisterUpdateReceiver()
        for (id in gatewayCache.keys.toList()) evictGateway(id)
        super.onDestroy()
    }

    override fun onPause() {
        flushCookies(null)
        for (emp in employees) flushCookies(emp)
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::apiKeysContainer.isInitialized &&
            apiKeysContainer.visibility == View.VISIBLE) {
            closeApiKeys()
        } else if (::bossMenuContainer.isInitialized &&
            bossMenuContainer.visibility == View.VISIBLE) {
            closeBossMenu()
        } else if (::bossContainer.isInitialized &&
            bossContainer.visibility == View.VISIBLE) {
            closeBossChat()
        } else if (signInContainer.visibility == View.VISIBLE &&
            signInWebView != null) {
            val webView = signInWebView
            if (webView != null && webView.canGoBack()) webView.goBack()
            else closeSignIn()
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
        private const val REQ_WEB_FILE = 4107
        private const val KEY_NOTIF_ON = "notif_on"
        private const val KEY_NOTIF_ASKED = "notif_asked"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_THEME = "theme_id"
        private const val KEY_TAB = "current_tab"
        private const val KEY_APPROVAL_STATES = "approval_states"
        private const val KEY_APPROVAL_TIME = "approval_time"
        private const val KEY_GEMINI_PREFIX = "gemini_key_"
        private const val KEY_GEMINI_STATE_PREFIX = "gemini_key_state_"
        private const val KEY_GEMINI_LIMIT_PREFIX = "gemini_limit_"
        private const val KEY_GEMINI_MODEL = "gemini_last_model"
        private const val KEY_GEMINI_REASON_PREFIX = "gemini_key_reason_"
        private const val KEY_GEMINI_SLOT = "gemini_last_slot"
        private const val KEY_BOSS_CHAT = "boss_chat_v1"
        private const val KEY_BOSS_CHATS = "boss_chats_v2"
        private const val KEY_BOSS_ACTIVE = "boss_active_chat"
        private const val KEY_BOSS_MODE = "boss_model_mode"
        private const val KEY_MANAGER = "manager_id"
        private const val KEY_OUTBOX = "pending_jobs_v1"
        private const val KEYSTORE_ALIAS = "muse_team_gemini_keys"
        private val GEMINI_MODELS = listOf(
            "gemini-3.8-flash", "gemini-3.6-flash",
            "gemini-3.5-flash-lite", "gemini-3.1-flash-lite",
            "gemini-2.5-flash", "gemini-2.5-flash-lite")
        // Aam chat ke liye tez model pehle, best baad me.
        private val GEMINI_FAST_MODELS = listOf(
            "gemini-3.1-flash-lite", "gemini-3.5-flash-lite",
            "gemini-2.5-flash-lite", "gemini-3.6-flash",
            "gemini-2.5-flash", "gemini-3.8-flash")
        private const val NOTIF_CHANNEL = "kaam_khabar"
        private const val MAX_FILE_BYTES = 100L * 1024 * 1024
        private const val STATUS_UNKNOWN = "unknown"
        private const val STATUS_LOGIN_HAI = "login_hai"
        private const val STATUS_LOGIN_NAHI = "login_nahi"
        private const val MUSE_HOME = "https://muse.ai/"
        private const val GATEWAY_PAGE = "https://muse.ai/robots.txt"
        private const val VERSION_JSON_URL =
            "https://raw.githubusercontent.com/indianequipments092-commits/" +
                "muse4ai_for_mobile/main/mobile/version.json"


        private const val GUIDE_TEXT =
            "WHAT THE BOSS DOES\n" +
            "• Understands your order and makes a plan card.\n" +
            "• Splits work: workers make raw parts, the Manager " +
            "makes one final file.\n" +
            "• Shows each worker's real reply and gives the final " +
            "account.\n" +
            "• Answers normal questions directly, short and clear.\n\n" +
            "WHAT THE BOSS DOES NOT DO\n" +
            "• No image, video, file, render or ffmpeg — Muse " +
            "workers and the Manager make everything.\n" +
            "• Never says \"sent\" before you tap \"Send plan to " +
            "workers\" and the real order goes.\n" +
            "• Cannot tap Allow/approval — only you can.\n" +
            "• Never asks for API keys or passwords in chat.\n\n" +
            "BOSS, MANAGER, WORKERS\n" +
            "BOSS (Gemini) is only the brain: plan, order, check. The " +
            "Boss has no ffmpeg or tools and cannot make or join files. " +
            "WORKERS make raw parts (script, voice, image, scene). " +
            "MANAGER is one Muse worker you choose (Team, tap worker, " +
            "\"Make Manager\") — the Manager has the tools, all raw " +
            "parts go to the Manager, who edits/renders/joins them " +
            "into ONE final file.\n\n" +
            "WORKFLOW\n" +
            "1) Tap BOSS and tell your work (attach a file if needed). " +
            "2) Boss makes a plan — worker raw parts plus a separate " +
            "MANAGER final-assembly step. 3) Tap \"Send plan to " +
            "workers\". 4) Workers make raw parts. 5) Raw parts go to " +
            "the Manager: \"edit/render all these parts and make one " +
            "final file\". 6) Boss checks and gives the final answer " +
            "and account in the same chat. If no Manager is chosen, " +
            "file work will not start until you choose one. Normal " +
            "questions get a direct Boss answer, no plan.\n\n" +
            "API KEYS\n" +
            "Settings has one API Keys button. Inside are 10 Gemini key " +
            "slots — add one key from each mail. Get a free key from " +
            "Google AI Studio (aistudio.google.com). Never send a key in " +
            "chat. Keys stay only on this phone, locked with the phone " +
            "keystore, and never go in a backup. The best model runs " +
            "first; when a limit finishes, the app switches to the next " +
            "best model and the next ready key by itself.\n\n" +
            "TEAM TAB\n" +
            "BOSS is at the top. Below are workers — one worker means one " +
            "Muse account, sign-ins stay separate. Signed-in workers show " +
            "\"Open\", not signed in shows \"Sign in\". Tap a card for " +
            "the worker page. Inside any worker's Muse account, " +
            "tap + Attach at the top (or Muse's own + in the chat) " +
            "to attach a document to that worker's chat.\n\n" +
            "WORK TAB\n" +
            "Only the work list: running, done and failed work. Tap any " +
            "work for detail, follow-up or Run again. Batch (many orders " +
            "in one list, up to 100) and Library (search and filter) are " +
            "in closed sections. New work starts in Boss chat.\n\n" +
            "APPROVAL TAB\n" +
            "If any work is waiting for Allow, it shows here in one list. " +
            "Open the page and tap Allow yourself — the app cannot Allow " +
            "on its own.\n\n" +
            "WORKER PAGE\n" +
            "Identity section has role, handle (@name) and note. In the " +
            "Muse profile file section you can read and edit the real " +
            "Identity/Soul/Memory and Skills. Backup makes a ZIP and " +
            "restores it — sign-in, password and API keys never go in " +
            "the backup. In the Danger section you can pause or remove " +
            "a worker. A paused worker gets no work.\n\n" +
            "THEME AND UPDATE\n" +
            "Settings: Light or Dark theme (it changes at once), " +
            "check for " +
            "updates, turn notifications on or off in More. You get a " +
            "notification when work finishes, fails, stops or waits " +
            "for approval.\n\n" +
            "COUNT\n" +
            "The today's work count on the worker page is the app's " +
            "count, not Muse's quota."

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
              var fileSize = %FILE_SIZE%;
              var profilePath = %PROFILE_PATH%;
              var profileContent = %PROFILE_CONTENT%;
              var skipProbe = %SKIP_PROBE%;
              function send(o) { AndroidBridge.onResult(JSON.stringify(o)); }
              function progress(m) { AndroidBridge.onProgress(m); }
              var sentProof = false;
              function normText(t) {
                return String(t || '').replace(/\s+/g, ' ')
                  .trim().toLowerCase();
              }
              function turnMatches(turn, base) {
                if (!turn || !turn.user) return false;
                var prompt = normText(turn.user.prompt ||
                  turn.user.text);
                var want = normText(orderText);
                var at = Number(turn.user.atMs || 0);
                if (want && prompt === want &&
                    (!base.at || at > base.at ||
                     at >= base.sendStart - 5000)) return true;
                if (base.count >= 0 && at > base.at &&
                    at >= base.sendStart - 5000) return true;
                return false;
              }
              async function findSentTurn(sessionId, base) {
                try {
                  var h = await window.__msg.history(sessionId, 200);
                  if (h.status !== 200 || !h.history ||
                      !h.history.turns) return null;
                  var turns = h.history.turns;
                  for (var i = turns.length - 1; i >= 0; i--) {
                    if (i >= base.count &&
                        turnMatches(turns[i], base))
                      return turns[i];
                    if (base.count < 0 &&
                        turnMatches(turns[i], base))
                      return turns[i];
                  }
                  // Naya turn baseline ke baad aaya ho to wahi
                  // hamara hai, chahe text thoda badla ho.
                  if (base.count >= 0 &&
                      turns.length > base.count)
                    return turns[turns.length - 1];
                } catch (e) {}
                return null;
              }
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
                var start = await window.__msg.pfsReadStart(path, maxBytes, 12000);
                if (!start || !start.fid) {
                  var st = start ? start.status : null;
                  if (st === 404) {
                    throw new Error('file not found: ' + path +
                      ' (it may not exist yet)');
                  }
                  throw new Error('could not open file: ' + path +
                    (st ? ' (status ' + st + ')' : ''));
                }
                if (start.length && start.length > maxBytes) {
                  try { window.__msg.fileDone(start.fid); } catch (e) {}
                  throw new Error('file is too large (over 200 KB): ' + path);
                }
                var bytes = [];
                for (var i = 0; i < 50; i++) {
                  var piece = await window.__msg.fileNext(start.fid, 12000);
                  if (piece && piece.b64) {
                    var bin = atob(piece.b64);
                    for (var j = 0; j < bin.length; j++) {
                      bytes.push(bin.charCodeAt(j));
                    }
                    if (bytes.length > maxBytes) {
                      try { window.__msg.fileDone(start.fid); } catch (e) {}
                      throw new Error('file is too large (over 200 KB): ' + path);
                    }
                  }
                  if (!piece || piece.done) break;
                  if (piece.reset) {
                    throw new Error('file stopped while reading: ' + path);
                  }
                }
                try { window.__msg.fileDone(start.fid); } catch (e) {}
                return bytesToText(bytes);
              }
              (async function () {
                try {
                  if (!window.__msg) {
                    send({ ok: false, step: 'inject', message: 'The part that connects to Muse did not load' });
                    return;
                  }
                  if (!skipProbe || mode === 'probe') {
                    var probe = await window.__msg.probe();
                    if (!probe.ok) {
                      send({ ok: false, step: 'probe', status: probe.status,
                             message: probe.message || 'sign-in check failed' });
                      return;
                    }
                  }
                  if (mode === 'probe') {
                    send({ ok: true, probeOnly: true });
                    return;
                  }
                  if (mode === 'profile_read') {
                    progress('Reading profile file...');
                    var content = await readProfileFile(profilePath);
                    send({ ok: true, profile: true, profileMode: 'profile_read',
                           path: profilePath, content: content });
                    return;
                  }
                  if (mode === 'profile_write') {
                    progress('Saving profile file...');
                    var enc = textToB64(profileContent);
                    if (enc.byteLen > 200 * 1024) {
                      send({ ok: false, step: 'profile',
                             message: 'text is too large (over 200 KB)' });
                      return;
                    }
                    var makeParent = profilePath.indexOf('workspace/custom-skills/') === 0;
                    var wr = await window.__msg.pfs('write', {
                      path: profilePath, b64: enc.b64,
                      append: false, makeParent: makeParent
                    });
                    if (!wr || !wr.ok) {
                      send({ ok: false, step: 'profile',
                             message: 'could not save: ' +
                               ((wr && wr.message) || (wr && wr.code) || 'no reason given') });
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
                    progress('Loading skills list...');
                    var lr = await window.__msg.pfs('list', { path: profilePath });
                    if (!lr || !lr.ok) {
                      if (lr && lr.code === 'not_found') {
                        send({ ok: true, profile: true, profileMode: 'profile_list',
                               path: profilePath, entries: [] });
                        return;
                      }
                      send({ ok: false, step: 'profile',
                             message: 'could not load skills list: ' +
                               ((lr && lr.message) || (lr && lr.code) || 'no reason given') });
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
                  progress('Login/connect check ho gaya. ' +
                    'Sending order...');
                  var sessionId = givenSession || crypto.randomUUID();
                  var base = { count: -1, at: 0,
                    sendStart: Date.now() };
                  if (givenSession) {
                    try {
                      var bh = await window.__msg.history(
                        givenSession, 200);
                      if (bh.status === 200 && bh.history &&
                          bh.history.turns) {
                        base.count = bh.history.turns.length;
                        if (base.count > 0) {
                          var bt = bh.history.turns[
                            base.count - 1];
                          base.at = Number(
                            (bt.user && bt.user.atMs) || 0);
                        }
                      }
                    } catch (e) {}
                  } else {
                    base.count = 0;
                  }
                  base.sendStart = Date.now();
                  try { await window.__msg.subscribe(sessionId); } catch (e) {}
                  var items = [{ type: 'text', text: orderText }];
                  if (fileSize > 2 * 1024 * 1024) {
                    // Badi file (100 MB tak): phone app tukde
                    // bhejta hai, har tukda workspace .part file
                    // me judta hai, size check, rename, file_ref.
                    var uuid = crypto.randomUUID();
                    var part = 'workspace/user/files/.upload-' +
                      uuid + '.part';
                    var safe = (fileName || 'file')
                      .replace(/[^A-Za-z0-9._-]/g, '_')
                      .replace(/\.{2,}/g, '_').slice(0, 120) ||
                      'file';
                    var finalPath = 'workspace/user/files/' + safe;
                    var upErr = '';
                    var upDone = new Promise(function (res) {
                      window.__museUploadFinish = function (ok, err) {
                        if (!ok && !upErr) upErr = err ||
                          'File upload fail hua. File nahi gayi. ' +
                          'Phir try karo.';
                        res();
                      };
                    });
                    window.__museUploadChunk = async function (
                        idx, pieces, b64) {
                      try {
                        var wr2 = await window.__msg.fs('write', {
                          path: part, data_base64: b64,
                          overwrite: idx === 0,
                          append: idx !== 0,
                          create_parent: idx === 0 });
                        if (!wr2 || !wr2.ok) {
                          AndroidBridge.onUploadAck(idx, false,
                            (wr2 && wr2.error) || 'no reply');
                        } else {
                          AndroidBridge.onUploadAck(idx, true, '');
                        }
                      } catch (e) {
                        AndroidBridge.onUploadAck(idx, false,
                          String((e && e.message) || e));
                      }
                    };
                    window.__museUploadAbort = async function () {
                      upErr = 'Stopped.';
                      try { await window.__msg.fs('delete',
                        { path: part, recursive: false }); }
                      catch (e) {}
                      if (window.__museUploadFinish)
                        window.__museUploadFinish(false, 'Stopped.');
                    };
                    progress('Uploading file 0%...');
                    AndroidBridge.onUploadReady();
                    await upDone;
                    window.__museUploadChunk = null;
                    if (!upErr) {
                      var st2 = await window.__msg.fs('stat',
                        { path: part });
                      if (!st2 || !st2.ok ||
                          st2.size !== fileSize) {
                        upErr = 'File upload size mismatch (' +
                          ((st2 && st2.size) || '?') + '/' +
                          fileSize + ' bytes). File nahi gayi. ' +
                          'Phir try karo.';
                      }
                    }
                    if (!upErr) {
                      var rn2 = await window.__msg.fs('rename', {
                        source: part, destination: finalPath,
                        create_parent: true, overwrite: true });
                      if (!rn2 || !rn2.ok) {
                        upErr = 'File upload pura nahi hua: ' +
                          ((rn2 && rn2.error) || 'no reply') +
                          '. File nahi gayi. Phir try karo.';
                      }
                    }
                    if (upErr) {
                      try { await window.__msg.fs('delete',
                        { path: part, recursive: false }); }
                      catch (e) {}
                      send({ ok: false, step: 'upload',
                        sentAck: false, message: upErr });
                      return;
                    }
                    progress('File uploaded. Sending order...');
                    items.push({ type: 'file_ref',
                      mime_type: fileMime ||
                        'application/octet-stream',
                      path: finalPath,
                      filename: fileName || 'file' });
                  } else if (fileB64) {
                    items.push({
                      type: fileMime.indexOf('image/') === 0 ?
                        'image' : 'file',
                      mime_type: fileMime ||
                        'application/octet-stream',
                      data_base64: fileB64,
                      filename: fileName || 'file'
                    });
                  }
                  var sent = await window.__msg.send(
                    sessionId,
                    items,
                    'muse4ai-mobile'
                  );
                  // Pakka sent tabhi jab order Muse chat
                  // history me dikhe. Sirf enqueue/ack par
                  // sent nahi bolenge.
                  var ack = null;
                  var proofTurn = null;
                  var proofStart = Date.now();
                  while (Date.now() - proofStart < 90000) {
                    if (!ack) {
                      var a = window.__msg.ack(sent.stream);
                      if (a.done) ack = a;
                    }
                    if (ack && ack.ack && ack.ack.sessionId)
                      sessionId = ack.ack.sessionId;
                    proofTurn = await findSentTurn(
                      sessionId, base);
                    if (proofTurn) break;
                    if (ack && ack.status &&
                        ack.status !== 200) break;
                    await sleep(1000);
                  }
                  if (!proofTurn) {
                    send({ ok: false, step: 'send',
                      sentAck: false,
                      status: ack ? ack.status : null,
                      message: 'Order Muse chat me dikha ' +
                        'nahi' + (ack && ack.status ?
                        ' (status ' + ack.status + ')' : '') +
                        '. Message gaya nahi mana jayega.' });
                    return;
                  }
                  sentProof = true;
                  try {
                    AndroidBridge.onSent(sessionId);
                  } catch (e) {}
                  progress('Order pakka sent. ' +
                    'Waiting for reply...');
                  var lastText = '';
                  var lastFiles = [];
                  var waitStart = Date.now();
                  var seenReply = false;
                  for (var j = 0; Date.now() - waitStart < 600000; j++) {
                    var turn = await findSentTurn(sessionId, base);
                    if (turn) {
                      var files = turnFiles(turn);
                      if (files.length) lastFiles = files;
                      if (turn.assistant && turn.assistant.text) {
                        if (!seenReply) {
                          seenReply = true;
                          progress('Reply is coming...');
                        }
                        lastText = turn.assistant.text;
                      }
                      var terminal = ['completed', 'failed', 'cancelled',
                        'canceled', 'error'].indexOf(turn.status) >= 0;
                      var doneTurn = (turn.assistant &&
                          turn.assistant.final) ||
                        (terminal && (lastText || files.length));
                      if (doneTurn && (lastText || files.length)) {
                        var ch = [];
                        if (turn.choices) {
                          turn.choices.forEach(function (c) {
                            (c.options || []).forEach(function (o) { ch.push(o); });
                          });
                        }
                        send({ ok: true, sessionId: sessionId, reply: lastText,
                               sentAck: true,
                               choices: ch, files: files });
                        return;
                      }
                      if (terminal && !lastText && !files.length) {
                        send({ ok: false, step: 'wait',
                               sessionId: sessionId, sentAck: true,
                               message: 'Order gaya tha, Muse ' +
                                 'ka kaam khatm hua (' +
                                 turn.status +
                                 ') lekin reply nahi aaya' });
                        return;
                      }
                    }
                    await sleep(j < 8 ? 700 : (j < 24 ? 1200 : 2000));
                  }
                  if (lastText || lastFiles.length) {
                    send({ ok: true, sessionId: sessionId, reply: lastText,
                           sentAck: true, files: lastFiles,
                           note: 'reply received, but the final status did not arrive in time' });
                  } else {
                    send({ ok: false, step: 'wait',
                           sessionId: sessionId, sentAck: true,
                           message: 'Order Muse chat me gaya ' +
                             'tha, lekin 10 minute me reply ' +
                             'nahi aaya' });
                  }
                } catch (e) {
                  var msg = String((e && e.message) || e);
                  var stepName = (mode && mode.indexOf('profile_') === 0)
                    ? 'profile' : 'exception';
                  send({ ok: false, step: stepName,
                         sentAck: sentProof, message: msg });
                }
              })();
            })();
        """.trimIndent()
    }
}
