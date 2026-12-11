package com.yagay.yjavdb

import android.app.PendingIntent
import android.app.ActivityOptions
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import android.content.Context
import android.os.Build
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Requests only a read-only locator capability. Never sends a magnet download intent. */
internal object Y115FolderLink {
    suspend fun open(context: Context, hash: String, diagnostics: CatalogDiagnostics?) {
        val key = Btih.normalize(hash) ?: return
        try {
            diagnostics?.event("folder_link_click")
            val resumed = CompletableDeferred<Boolean>()
            val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
                override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                    if (resultCode == 1) resumed.complete(true)
                }
            }
            val request = Bundle().apply { putParcelable("receipt", receiver) }
            val result = withContext(Dispatchers.IO) {
                context.contentResolver.call(Y115Mirror.URI,"locate_magnet_folder_v1",key,request)
            } ?: error("Locator unavailable")
            val status = result.getString("status")
            if (status != "ready") {
                Toast.makeText(context, when(status) {
                    "disabled" -> "请先在Y115启用磁力索引联动"
                    "invalid" -> "磁力标识无效"
                    else -> "请将Y115更新到支持目录定位的版本"
                },Toast.LENGTH_SHORT).show()
                diagnostics?.event("folder_link_unavailable")
                return
            }
            @Suppress("DEPRECATION")
            val pending = if (Build.VERSION.SDK_INT >= 33)
                result.getParcelable("launch",PendingIntent::class.java)
            else result.getParcelable<PendingIntent>("launch")
            check(pending != null && pending.creatorPackage == Y115Mirror.PACKAGE)
            val protocol = result.getInt("protocol",1)
            diagnostics?.event("folder_link_capability_ready", "protocol" to protocol)
            // Explicitly delegate this foreground user click's activity-launch privilege.
            // SDK 35 uses the API 34 sender flag, also accepted on newer Android.
            val options = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic().apply {
                setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            }.toBundle() else null
            pending.send(context,0,null,null,null,null,options)
            diagnostics?.event("folder_link_launch_sent")
            if (protocol >= 2) {
                if (withTimeoutOrNull(5000L) { resumed.await() } == true) {
                    diagnostics?.event("folder_link_locator_resumed")
                } else {
                    diagnostics?.event("folder_link_resume_timeout")
                    Toast.makeText(context,"Y115未确认打开，请检查系统的跨应用启动权限或重试",Toast.LENGTH_LONG).show()
                }
            } else {
                diagnostics?.event("folder_link_unconfirmed_legacy")
            }
        } catch(e: CancellationException) { throw e }
        catch(e: Exception) {
            diagnostics?.event("folder_link_failed")
            Toast.makeText(context,"无法打开Y115文件夹，请检查安装版本及联动设置",Toast.LENGTH_LONG).show()
        }
    }
}
