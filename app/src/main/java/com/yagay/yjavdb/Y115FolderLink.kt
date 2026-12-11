package com.yagay.yjavdb

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ActivityNotFoundException
import android.os.BadParcelableException
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Primitive-only authenticated launch protocol; never sends a magnet download intent. */
internal object Y115FolderLink {
    private tailrec fun activityFor(context: Context): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> if (context.baseContext === context) null else activityFor(context.baseContext)
        else -> null
    }
    suspend fun open(context: Context, hash: String, diagnostics: CatalogDiagnostics?) {
        val key = Btih.normalize(hash) ?: return
        var stage = 1
        try {
            diagnostics?.event("folder_link_click")
            val result = withContext(Dispatchers.IO) {
                context.contentResolver.call(Y115Mirror.URI,"locate_magnet_folder_v3",key,null)
            }
            if (result == null || result.getInt("protocol",0) != 3 && result.getString("status") == "ready") {
                diagnostics?.event("folder_link_protocol_missing")
                Toast.makeText(context,"请同时更新Y115至支持目录定位V3的版本",Toast.LENGTH_LONG).show()
                return
            }
            val status = result.getString("status")
            if (status != "ready") {
                Toast.makeText(context,when(status) {
                    "disabled" -> "请先在Y115启用磁力索引联动"
                    "invalid" -> "磁力标识无效"
                    else -> "请更新Y115至支持目录定位V3的版本"
                },Toast.LENGTH_LONG).show()
                diagnostics?.event("folder_link_unavailable")
                return
            }
            stage = 2
            val ticket = result.getString("ticket")?.takeIf { it.matches(Regex("[0-9a-f-]{73}")) }
                ?: error("Invalid ticket")
            diagnostics?.event("folder_link_capability_ready","protocol" to 3)
            stage = 3
            val intent = Intent("com.yagay.y115.action.LOCATE_MAGNET_FOLDER")
                .setClassName(Y115Mirror.PACKAGE,"github.zerorooot.nap511.y115.MagnetFolderLocatorActivity")
                .putExtra("locator_ticket",ticket)
            // Always open in the current foreground Activity task, even when Compose
            // passes a themed ContextWrapper. A new task loses the caller back stack.
            val activity = activityFor(context) ?: error("Foreground activity required")
            check(!activity.isFinishing && !activity.isDestroyed)
            activity.startActivity(intent)
            diagnostics?.event("folder_link_same_task")
            diagnostics?.event("folder_link_launch_sent")
            stage = 4
            val received = withTimeoutOrNull(5000L) {
                var confirmed = false
                while (!confirmed) {
                    delay(250)
                    val state = withContext(Dispatchers.IO) {
                        context.contentResolver.call(Y115Mirror.URI,"locate_magnet_folder_status_v3",ticket,null)
                            ?.getString("status")
                    }
                    when(state) {
                        "created","resumed","located","not_found","lookup_failed","directory_requested" -> confirmed = true
                        "expired" -> return@withTimeoutOrNull false
                    }
                }
                true
            } == true
            if(received) diagnostics?.event("folder_link_locator_received")
            else {
                diagnostics?.event("folder_link_resume_timeout")
                Toast.makeText(context,"Y115未确认接收定位请求，请重试",Toast.LENGTH_LONG).show()
            }
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) {
            val code = when(e) {
                is SecurityException -> 1
                is ActivityNotFoundException -> 2
                is BadParcelableException -> 3
                is IllegalArgumentException -> 4
                is IllegalStateException -> 5
                else -> 6
            }
            diagnostics?.event("folder_link_failed","stage" to stage,"errorType" to code)
            Toast.makeText(context,if(stage==1) "无法获取Y115定位凭证，请更新两个应用"
                else if(stage==3) "无法启动Y115定位页面，请检查系统权限"
                else "Y115目录定位请求失败，请查看诊断日志",Toast.LENGTH_LONG).show()
        }
    }
}
