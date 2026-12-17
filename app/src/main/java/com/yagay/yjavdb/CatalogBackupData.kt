package com.yagay.yjavdb

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject

/** Stable logical snapshot; no WebView, cookies, credentials, raw DB/WAL or caches. */
internal object CatalogBackupData {
    const val MAX_BYTES = 48 * 1024 * 1024
    private data class Table(val name:String,val columns:List<String>,val keys:List<String>,
        val latest:String?=null,val oldest:String?=null)
    private fun table(name:String,columns:String,keys:String,latest:String?=null,oldest:String?=null)=
        Table(name,columns.split(" "),keys.split(" "),latest,oldest)
    private val tables=listOf(
        table("history","url title visited","url","visited"),
        table("bookmarks","url title added","url","added"),
        table("magnets","uri label size page_url added display_name source_date","uri","added"),
        table("visited_work","work_key first_visited last_visited previous_visited","work_key",oldest="first_visited"),
        table("work_evidence","work_key hash ltx observed","work_key hash","observed"),
        table("work_metadata","work_key cover code","work_key"),
        table("owned_evidence","hash location confirmed","hash location",oldest="confirmed")
    )
    // Only these noncredential UI values are exported, never whole preference files.
    private val settings=mapOf(
        "list_display" to setOf("hide_visited","filter_ltx","filter_only_owned","filter_only_visited","auto_skip_hidden",
            "auto_skip_limit","visited_style","visited_opacity","detail_swipe","detail_cross_page","cover_columns","large_cover",
            "mobile_page","history_sort","history_random_seed"),
        "browse_resume_v1" to setOf("enabled","route")
    )
    fun export(context:Context):ByteArray = Store(context).use { store ->
        val db=store.writableDatabase
        val root=JSONObject().put("format",1).put("app","YJavDB")
        val data=JSONObject()
        db.beginTransaction()
        try{
            for(t in tables){
                val rows=JSONArray()
                db.query(t.name,t.columns.toTypedArray(),null,null,null,null,t.keys.joinToString(",")).use{c->
                    while(c.moveToNext()){
                        check(rows.length()<500000){"备份记录超出限制"}
                        val row=JSONArray()
                        t.columns.forEachIndexed{i,_->row.put(if(c.isNull(i))JSONObject.NULL else c.getString(i))}
                        rows.put(row)
                    }
                }
                data.put(t.name,rows)
            }
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
        val prefs=JSONObject()
        settings.forEach{(name,keys)->
            val all=context.getSharedPreferences(name,0).all
            val obj=JSONObject()
            keys.sorted().forEach{k->all[k]?.let{v->if(v is String||v is Number||v is Boolean)obj.put(k,v)}}
            prefs.put(name,obj)
        }
        root.put("tables",data).put("settings",prefs).toString().toByteArray(Charsets.UTF_8)
            .also{check(it.size<=MAX_BYTES){"备份超过大小限制"}}
    }
    fun restore(context:Context,bytes:ByteArray):Int {
        require(bytes.size in 1..MAX_BYTES)
        val root=JSONObject(bytes.toString(Charsets.UTF_8))
        require(root.getInt("format")==1&&root.getString("app")=="YJavDB")
        val data=root.getJSONObject("tables")
        var count=0
        Store(context).use{store->
            val db=store.writableDatabase
            db.beginTransaction()
            try{
                for(t in tables){
                    val rows=data.getJSONArray(t.name)
                    require(rows.length()<=500000)
                    for(i in 0 until rows.length()){
                        val row=rows.getJSONArray(i)
                        require(row.length()==t.columns.size || (t.name=="visited_work" && row.length()==2))
                        val v=ContentValues()
                        t.columns.forEachIndexed{j,k->
                            if(row.isNull(j)){require(k=="page_url");v.putNull(k)}
                            else{
                                val value=row.getString(j)
                                require(value.length<=65536)
                                if(k in setOf("visited","added","first_visited","last_visited","previous_visited","observed","confirmed")){
                                    val n=value.toLong();require(n>=0);v.put(k,n)
                                }else if(k=="ltx"){require(value=="0"||value=="1");v.put(k,value.toInt())}
                                else v.put(k,value)
                            }
                        }
                        if(t.name=="visited_work" && row.length()==2) { v.put("last_visited",v.getAsLong("first_visited")); v.put("previous_visited",0L) }
                        validate(t.name,v)
                        merge(db,t,v)
                        count++
                    }
                }
                db.setTransactionSuccessful()
            }finally{db.endTransaction()}
        }
        // Existing local settings win. A new installation receives missing values.
        val prefs=root.optJSONObject("settings")
        settings.forEach{(name,keys)->
            val target=context.getSharedPreferences(name,0);val editor=target.edit()
            val obj=prefs?.optJSONObject(name)
            keys.forEach{k->if(!target.contains(k)&&obj?.has(k)==true){
                when(val value=obj.get(k)){
                    is Boolean->editor.putBoolean(k,value)
                    is Int->if(k=="history_random_seed")editor.putLong(k,value.toLong())else editor.putInt(k,value)
                    is Long->if(k=="history_random_seed")editor.putLong(k,value)else if(value in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong())editor.putInt(k,value.toInt())
                    is String->if(value.length<=65536&&(k!="route"||valid(value)))editor.putString(k,value)
                }
            }}
            check(editor.commit())
        }
        return count
    }
    private fun validate(table:String,v:ContentValues){
        v.getAsString("url")?.let{require(valid(it))}
        v.getAsString("uri")?.let{require(MagnetTools.hash(it)!=null)}
        v.getAsString("hash")?.let{require(Btih.normalize(it)==it)}
        v.getAsString("work_key")?.let{require(it.startsWith("/v/")&&it.length<=2048)}
        v.getAsString("location")?.let{require(it in setOf("saved","played","temp","downloaded"))}
    }
    private fun merge(db:SQLiteDatabase,t:Table,v:ContentValues){
        val where=t.keys.joinToString(" AND "){"$it=?"}
        val args=t.keys.map{v.getAsString(it)}.toTypedArray()
        if(db.insertWithOnConflict(t.name,null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1L)return
        val latest=t.latest
        val oldest=t.oldest
        if(latest!=null){
            val incoming=v.getAsLong(latest)
            if(t.name=="work_evidence"){
                db.execSQL("UPDATE work_evidence SET observed=MAX(observed,?),ltx=MAX(ltx,?) WHERE $where",
                    arrayOf<Any>(incoming,v.getAsInteger("ltx"),*args))
            }else db.update(t.name,v,"$where AND $latest < ?",args+incoming.toString())
        }else if(oldest!=null){
            if(t.name=="visited_work") {
                db.execSQL("UPDATE visited_work SET first_visited=MIN(first_visited,?), last_visited=MAX(last_visited,?), previous_visited=MAX(previous_visited,?) WHERE $where",
                    arrayOf<Any>(v.getAsLong("first_visited"),v.getAsLong("last_visited"),v.getAsLong("previous_visited"),*args))
            } else db.execSQL("UPDATE ${t.name} SET $oldest=MIN($oldest,?) WHERE $where",arrayOf<Any>(v.getAsLong(oldest),*args))
        }else if(t.name=="work_metadata"){
            db.execSQL("UPDATE work_metadata SET cover=CASE WHEN cover='' THEN ? ELSE cover END,code=CASE WHEN code='' THEN ? ELSE code END WHERE $where",
                arrayOf<Any>(v.getAsString("cover"),v.getAsString("code"),*args))
        }
    }
}
