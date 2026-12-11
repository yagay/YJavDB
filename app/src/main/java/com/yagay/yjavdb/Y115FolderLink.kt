package com.yagay.yjavdb

import android.app.PendingIntent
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
            val result = withContext(Dispatchers.IO) {
                context.contentResolver.call(Y115Mirror.URI,"locate_magnet_folder_v1",key,null)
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
            pending.send()
            diagnostics?.event("folder_link_open")
        } catch(e: CancellationException) { throw e }
        catch(e: Exception) {
            diagnostics?.event("folder_link_failed")
            Toast.makeText(context,"无法打开Y115文件夹，请检查安装版本及联动设置",Toast.LENGTH_LONG).show()
        }
    }
}
