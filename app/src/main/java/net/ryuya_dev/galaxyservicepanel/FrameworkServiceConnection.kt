package net.ryuya_dev.galaxyservicepanel

import android.content.Context
import android.util.Log
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.atomic.AtomicBoolean

/** 設定アプリ側で API 102 のサービス接続だけを受け付ける。 */
object FrameworkServiceConnection {
    private const val TAG = "OneUIModsBinder"
    private val registered = AtomicBoolean()
    private val worker by lazy {
        BackgroundExecutors.serial("XposedServiceMetadata", daemon = true)
    }

    fun register(context: Context) {
        if (!registered.compareAndSet(false, true)) return
        val applicationId = context.packageName
        XposedServiceHelper.registerListener(
            object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(service: XposedService) {
                    // Vector の配信応答を遅らせないように、接続情報は別スレッドで取得する。
                    worker.execute {
                        try {
                            val api = service.apiVersion
                            val framework = service.frameworkName
                            val version = service.frameworkVersionCode
                            Log.i(
                                TAG,
                                "CONNECTED $applicationId api=$api framework=$framework version=$version",
                            )
                        } catch (error: RuntimeException) {
                            Log.w(TAG, "METADATA_UNAVAILABLE $applicationId", error)
                        }
                    }
                }

                override fun onServiceDied(service: XposedService) {
                    Log.w(TAG, "DISCONNECTED $applicationId")
                }
            },
        )
    }
}
