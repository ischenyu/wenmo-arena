package top.wenmo.arena.feature.auth

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.activity.ComponentActivity
import top.wenmo.arena.BuildConfig

/**
 * OAuth 登录页：内嵌 WebView 打开服务端 /api/auth/oauth/start，走 Casdoor（天空岛通行证）。
 * 拦截 /oauth/callback?code=... 取一次性换票码返回给登录页，由 AuthViewModel 调用
 * /api/auth/oauth/exchange 换取游戏 JWT；失败时拦截 /login?oauth_error=... 并转成中文提示。
 */
class OAuthActivity : ComponentActivity() {

    private var mWebView: WebView? = null
    private var mHandled = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mStartUrl = intent.getStringExtra(EXTRA_START_URL)
        if (mStartUrl.isNullOrBlank()) {
            finish()
            return
        }
        val mRoot = FrameLayout(this)
        val mWeb = WebView(this)
        mWeb.settings.javaScriptEnabled = true
        mWeb.settings.domStorageEnabled = true
        mWeb.settings.loadWithOverviewMode = true
        mWeb.settings.useWideViewPort = true
        mWeb.settings.javaScriptCanOpenWindowsAutomatically = true
        // 追加应用标识，便于登录服务区分 WebView；不改变浏览器 UA，避免被第三方登录拒绝
        mWeb.settings.userAgentString = mWeb.settings.userAgentString + " WenmoArenaAndroid/${BuildConfig.VERSION_NAME}"
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(mWeb, true)

        val mProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        mRoot.addView(
            mWeb,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        mRoot.addView(
            mProgress,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(3), Gravity.TOP)
        )
        setContentView(mRoot)
        mWebView = mWeb

        mWeb.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return handleUrl(request.url?.toString().orEmpty())
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (handleUrl(url)) return
                mProgress.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView, url: String) {
                mProgress.visibility = View.GONE
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    finishWithError("无法连接登录服务，请检查网络后重试")
                }
            }
        }
        mWeb.loadUrl(mStartUrl)
    }

    /** 拦截回调/错误跳转；返回 true 表示已接管，不再继续加载 */
    private fun handleUrl(mUrl: String): Boolean {
        if (mHandled) return true
        if (mUrl.isBlank()) return false
        val mUri = Uri.parse(mUrl)
        val mApiHost = Uri.parse(BuildConfig.API_BASE_URL).host
        if (mUri.host != mApiHost) return false
        val mPath = mUri.path ?: return false
        if (mPath == "/oauth/callback") {
            val mCode = mUri.getQueryParameter("code")
            if (!mCode.isNullOrBlank()) {
                finishWithCode(mCode)
            } else {
                finishWithError("登录回调缺少凭证，请重试")
            }
            return true
        }
        if (mPath == "/login") {
            val mOauthError = mUri.getQueryParameter("oauth_error")
            if (!mOauthError.isNullOrBlank()) {
                finishWithError(oauthErrorMessage(mOauthError))
                return true
            }
        }
        return false
    }

    private fun finishWithCode(mCode: String) {
        if (mHandled) return
        mHandled = true
        setResult(RESULT_OK, Intent().putExtra(EXTRA_CODE, mCode))
        finish()
    }

    private fun finishWithError(mMessage: String) {
        if (mHandled) return
        mHandled = true
        setResult(RESULT_CANCELED, Intent().putExtra(EXTRA_ERROR, mMessage))
        finish()
    }

    private fun dp(mValue: Int): Int = (mValue * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        mWebView?.apply {
            stopLoading()
            loadUrl("about:blank")
            destroy()
        }
        mWebView = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_START_URL = "start_url"
        const val EXTRA_CODE = "oauth_code"
        const val EXTRA_ERROR = "oauth_error"

        fun createIntent(mContext: Context): Intent {
            val mBase = BuildConfig.API_BASE_URL.trimEnd('/')
            return Intent(mContext, OAuthActivity::class.java).putExtra(
                EXTRA_START_URL,
                "$mBase/api/auth/oauth/start?redirect=%2F"
            )
        }

    }
}
