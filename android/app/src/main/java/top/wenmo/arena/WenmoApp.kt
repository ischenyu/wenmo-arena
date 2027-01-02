package top.wenmo.arena

import android.app.Application
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import top.wenmo.arena.di.AccountSession
import top.wenmo.arena.di.ServiceLocator
import top.wenmo.arena.notify.RoomNotifier
import top.wenmo.arena.report.ErrorReporter
import java.util.concurrent.TimeUnit

class WenmoApp : Application() {

    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
        ErrorReporter.install(this)
        ErrorReporter.flushAsync()
        RoomNotifier.init(this)
        AccountSession.ensureStarted()
        initImageLoader()
    }

    // 显式装配 Coil 的图片加载器：release 包开启 R8 后，ServiceLoader 自动发现 OkHttp 抓取器
    // 可能失效，这里直接指定，保证头像与主页背景图能正常下载。
    private fun initImageLoader() {
        SingletonImageLoader.setSafe { mContext ->
            val mClient = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
            ImageLoader.Builder(mContext)
                .components { add(OkHttpNetworkFetcherFactory(callFactory = { mClient })) }
                .build()
        }
    }
}
