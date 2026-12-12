package com.yagay.yjavdb

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.UUID

/** Explicitly enabled by the user; only the installed Y115 package/UID may access snapshots. */
class CatalogBackupProvider:ContentProvider(){
    private val app get()=checkNotNull(context).applicationContext
    private val prefs get()=app.getSharedPreferences("cloud_backup_bridge",0)
    private val directory get()=File(app.cacheDir,"backup_ipc").apply{mkdirs()}
    override fun onCreate()=true
    private fun authorize(){
        val caller=callingPackage
        check(caller=="com.yagay.y115"&&caller in app.packageManager.getPackagesForUid(Binder.getCallingUid()).orEmpty()){"Unauthorized backup caller"}
        check(prefs.getBoolean("enabled",false)){"请在YJavDB设置中开启云备份授权"}
    }
    override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor {
        authorize()
        require(uri.authority=="com.yagay.yjavdb.backup")
        val identity=Binder.clearCallingIdentity()
        try{
            if(uri.path=="/export"&&mode=="r"){
                val file=File.createTempFile("snapshot-", ".json",directory)
                try{
                    file.writeBytes(CatalogBackupData.export(app))
                    return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
                }finally{file.delete()}
            }
            val token=uri.lastPathSegment.orEmpty()
            require(uri.path=="/restore/$token"&&mode=="w"&&validToken(token))
            val file=File(directory,"restore-$token")
            require(file.isFile&&System.currentTimeMillis()-file.lastModified() in 0..300000L)
            return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE)
        }finally{Binder.restoreCallingIdentity(identity)}
    }
    override fun call(method:String,arg:String?,extras:Bundle?):Bundle{
        authorize()
        val identity=Binder.clearCallingIdentity()
        try{
            return when(method){
                "begin_restore"->{
                    directory.listFiles()?.filter{it.name.startsWith("restore-")&&System.currentTimeMillis()-it.lastModified()>300000L}?.forEach{it.delete()}
                    val token=UUID.randomUUID().toString()
                    check(File(directory,"restore-$token").createNewFile())
                    Bundle().apply{putString("token",token)}
                }
                "commit_restore"->{
                    val token=arg.orEmpty();require(validToken(token))
                    val file=File(directory,"restore-$token")
                    require(file.isFile&&System.currentTimeMillis()-file.lastModified() in 0..300000L)
                    try{
                        require(file.length() in 1..CatalogBackupData.MAX_BYTES.toLong())
                        val count=CatalogBackupData.restore(app,file.readBytes())
                        app.contentResolver.notifyChange(Uri.parse("content://com.yagay.yjavdb.backup/changed"),null)
                        Bundle().apply{putInt("restored",count)}
                    }finally{file.delete()}
                }
                else->throw UnsupportedOperationException()
            }
        }finally{Binder.restoreCallingIdentity(identity)}
    }
    private fun validToken(value:String)=value.matches(Regex("[0-9a-f-]{36}"))
    override fun getType(uri:Uri)="application/json"
    override fun query(uri:Uri,projection:Array<out String>?,selection:String?,selectionArgs:Array<out String>?,sortOrder:String?):Cursor?=null
    override fun insert(uri:Uri,values:ContentValues?):Uri?=throw UnsupportedOperationException()
    override fun delete(uri:Uri,selection:String?,selectionArgs:Array<out String>?):Int=throw UnsupportedOperationException()
    override fun update(uri:Uri,values:ContentValues?,selection:String?,selectionArgs:Array<out String>?):Int=throw UnsupportedOperationException()
}

@Composable
internal fun CatalogCloudBackupSettings(){
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("cloud_backup_bridge",0)}
    var enabled by remember{mutableStateOf(prefs.getBoolean("enabled",false))}
    var error by remember{mutableStateOf("")}
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        ListItem(headlineContent={Text("允许Y115备份与恢复")},
            supportingContent={Text("允许读取本地永久历史、收藏、磁力索引和部分界面设置。不会导出登录Cookie。")},
            trailingContent={Switch(enabled,{enabled=it;prefs.edit().putBoolean("enabled",it).apply()})})
        Button(onClick={
            runCatching{context.startActivity(Intent().setClassName("com.yagay.y115",
                "github.zerorooot.nap511.y115.CloudBackupActivity"))}
                .onFailure{error="请安装支持统一备份中心的Y115"}
        },enabled=enabled,modifier=Modifier.fillMaxWidth()){Text("打开统一云端备份中心")}
        Text("云端备份由Y115使用当前115账号执行。恢复采用合并，完成后重新进入应用查看。",style=MaterialTheme.typography.bodySmall)
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
    }
}
