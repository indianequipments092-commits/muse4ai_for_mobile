package com.muse4ai.mobiletest

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject

/**
 * Pehla mobile test (sirf itna):
 * 1. User WebView me Muse ki apni site par khud sign-in karta hai.
 *    App password kabhi nahi maangta, kabhi store nahi karta.
 * 2. "Test message bhejo" dabane par app https://muse.ai/robots.txt
 *    (desktop app wali halki same-origin page) kholta hai, usme desktop
 *    ka hi gateway bundle (assets/gateway.js, CI me desktop/src/page se
 *    banta hai) chalata hai, ek test message bhejta hai aur Muse ka
 *    jawab screen par dikhata hai.
 * Session/cookies sirf phone ke WebView me rehte hain.
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var statusView: TextView
    private lateinit var resultView: TextView
    private var pendingTest = false

    inner class Bridge {
        @JavascriptInterface
        fun onProgress(message: String) {
            runOnUiThread { statusView.text = message }
        }

        @JavascriptInterface
        fun onResult(json: String) {
            runOnUiThread { showResult(json) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }

        val title = TextView(this).apply {
            text = "Muse4AI Mobile Test"
            textSize = 20f
            setTextColor(Color.BLACK)
        }
        statusView = TextView(this).apply {
            text = "Step 1: neeche Muse khulega, apne account me sign-in karo.\n" +
                "Step 2: sign-in ho jaye to \"Test message bhejo\" dabao."
            textSize = 15f
            setTextColor(Color.DKGRAY)
            setPadding(0, 12, 0, 12)
        }

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val signInButton = Button(this).apply {
            text = "Sign-in page"
            setOnClickListener {
                pendingTest = false
                statusView.text = "Muse khul raha hai, sign-in karo."
                webView.loadUrl(MUSE_HOME)
            }
        }
        val testButton = Button(this).apply {
            text = "Test message bhejo"
            setOnClickListener {
                pendingTest = true
                resultView.text = ""
                statusView.text = "Test shuru ho raha hai..."
                webView.loadUrl(GATEWAY_PAGE)
            }
        }
        buttons.addView(
            signInButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        buttons.addView(
            testButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        resultView = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.BLACK)
            setPadding(0, 16, 0, 16)
            setTextIsSelectable(true)
        }
        val resultScroll = ScrollView(this).apply {
            addView(resultView)
        }

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.loadsImagesAutomatically = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    CookieManager.getInstance().flush()
                    if (pendingTest && url.startsWith(GATEWAY_PAGE)) {
                        pendingTest = false
                        runGatewayTest()
                    }
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    if (request.isForMainFrame) {
                        statusView.text =
                            "Page load nahi hua: ${error.description} (code ${error.errorCode})"
                    }
                }
            }
            addJavascriptInterface(Bridge(), "AndroidBridge")
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        root.addView(title)
        root.addView(statusView)
        root.addView(buttons)
        root.addView(
            resultScroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        root.addView(
            webView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 2f
            )
        )
        setContentView(root)

        webView.loadUrl(MUSE_HOME)
    }

    private fun runGatewayTest() {
        val bundle = try {
            assets.open("gateway.js").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            statusView.text = "Test ruk gaya."
            resultView.text = "gateway.js app ke andar nahi mila. " +
                "Ye file GitHub Actions build ke time desktop code se banti hai; " +
                "APK wahi se download karke install karo."
            return
        }
        statusView.text = "Gateway load ho raha hai..."
        webView.evaluateJavascript(bundle) {
            webView.evaluateJavascript(TEST_SCRIPT, null)
        }
    }

    private fun showResult(json: String) {
        try {
            val obj = JSONObject(json)
            if (obj.optBoolean("ok")) {
                statusView.text = "Test pass — Muse ka jawab aa gaya."
                val note = obj.optString("note")
                resultView.text = "Muse ka jawab:\n\n" + obj.optString("reply") +
                    if (note.isNotEmpty()) "\n\nNote: $note" else ""
            } else {
                statusView.text = "Test fail — neeche wajah hai, screenshot bhej dena."
                resultView.text = buildString {
                    append("Step: ").append(obj.optString("step")).append('\n')
                    if (obj.has("status") && !obj.isNull("status")) {
                        append("Status: ").append(obj.optString("status")).append('\n')
                    }
                    append("Wajah: ").append(obj.optString("message"))
                    append(
                        "\n\nAgar wajah sign-in ki hai, to pehle \"Sign-in page\" " +
                            "par sign-in pura karo, phir test dabao."
                    )
                }
            }
        } catch (e: Exception) {
            statusView.text = "Test ka result samajh nahi aaya."
            resultView.text = json
        }
    }

    override fun onPause() {
        CookieManager.getInstance().flush()
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    companion object {
        private const val MUSE_HOME = "https://muse.ai/"
        private const val GATEWAY_PAGE = "https://muse.ai/robots.txt"

        // Desktop ke window.__msg API par chalta hai (gatewayPage.ts).
        // Ek naya session id = nayi conversation (desktop httpRunner.ts jaisa).
        private val TEST_SCRIPT = """
            (function () {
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
                  progress('Connect ho gaya. Test message bhej raha hu...');
                  var sessionId = crypto.randomUUID();
                  try { await window.__msg.subscribe(sessionId); } catch (e) {}
                  var sent = await window.__msg.send(
                    sessionId,
                    [{ type: 'text', text: 'Hello, sirf test hai. Ek line me jawab do.' }],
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
                  progress('Message gaya. Jawab ka wait kar raha hu...');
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
