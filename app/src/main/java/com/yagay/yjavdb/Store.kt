package com.yagay.yjavdb

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Page(val url: String, val title: String, val visitedAt: Long, val cover: String = "", val code: String = "")
data class Magnet(val uri: String, val label: String, val size: String, val pageUrl: String = "", val name: String = "", val date: String = "")

data class VisitTimes(val first: Long, val previous: Long?, val latest: Long)

class Store(context: Context) : SQLiteOpenHelper(context, "catalog.db", null, 10) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE bookmarks(url TEXT PRIMARY KEY,title TEXT NOT NULL,added INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE history(url TEXT PRIMARY KEY,title TEXT NOT NULL,visited INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE magnets(uri TEXT PRIMARY KEY,label TEXT NOT NULL,size TEXT,page_url TEXT,added INTEGER NOT NULL)")
        upgradeTo2(db)
        upgradeTo3(db)
        upgradeTo4(db)
        upgradeTo5(db)
        upgradeTo6(db)
        upgradeTo7(db)
        upgradeTo8(db)
        upgradeTo9(db)
        upgradeTo10(db)
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) upgradeTo2(db)
        if (oldVersion < 3) upgradeTo3(db)
        if (oldVersion < 4) upgradeTo4(db)
        if (oldVersion < 5) upgradeTo5(db)
        if (oldVersion < 6) upgradeTo6(db)
        if (oldVersion < 7) upgradeTo7(db)
        if (oldVersion < 8) upgradeTo8(db)
        if (oldVersion < 9) upgradeTo9(db)
        if (oldVersion < 10) upgradeTo10(db)
    }
    private fun upgradeTo2(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS work_evidence(work_key TEXT NOT NULL, hash TEXT NOT NULL, ltx INTEGER NOT NULL DEFAULT 0, observed INTEGER NOT NULL, PRIMARY KEY(work_key,hash))")
        db.execSQL("CREATE INDEX IF NOT EXISTS work_evidence_hash ON work_evidence(hash)")
        db.execSQL("CREATE TABLE IF NOT EXISTS work_metadata(work_key TEXT PRIMARY KEY, cover TEXT NOT NULL, code TEXT NOT NULL)")
    }
    private fun upgradeTo3(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS resource_observation(work_key TEXT PRIMARY KEY, checked INTEGER NOT NULL, positive INTEGER NOT NULL)")
    }
    private fun upgradeTo4(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS resource_observation_checked ON resource_observation(checked DESC, work_key)")
    }
    private fun upgradeTo5(db: SQLiteDatabase) {
        val columns = db.rawQuery("PRAGMA table_info(magnets)",null).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) }
        }
        if ("display_name" !in columns) db.execSQL("ALTER TABLE magnets ADD COLUMN display_name TEXT NOT NULL DEFAULT ''")
    }
    private fun upgradeTo6(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS owned_evidence(hash TEXT NOT NULL, location TEXT NOT NULL, confirmed INTEGER NOT NULL, PRIMARY KEY(hash,location))")
    }
    /** Permanent detail visits are independent of the ordinary history log. */
    private fun upgradeTo7(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS visited_work(work_key TEXT PRIMARY KEY NOT NULL, first_visited INTEGER NOT NULL)")
        val hasHistory = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='history'",null)
            .use { it.moveToFirst() }
        if (!hasHistory) return
        db.rawQuery("SELECT url,visited FROM history ORDER BY visited ASC",null).use { cursor ->
            while (cursor.moveToNext()) {
                val key = workKey(cursor.getString(0)) ?: continue
                insertVisited(db,key,cursor.getLong(1))
            }
        }
    }
    private fun upgradeTo8(db: SQLiteDatabase) {
        val columns = db.rawQuery("PRAGMA table_info(magnets)",null).use { cursor ->
            buildSet { while(cursor.moveToNext()) add(cursor.getString(1)) }
        }
        if ("source_date" !in columns) db.execSQL("ALTER TABLE magnets ADD COLUMN source_date TEXT NOT NULL DEFAULT ''")
    }
    private fun upgradeTo9(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS history_order ON history(visited DESC,url DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS bookmarks_order ON bookmarks(added DESC,url DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS magnets_order ON magnets(added DESC,uri DESC)")
    }
    private fun upgradeTo10(db: SQLiteDatabase) {
        val columns = db.rawQuery("PRAGMA table_info(visited_work)", null).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) }
        }
        if ("last_visited" !in columns) db.execSQL("ALTER TABLE visited_work ADD COLUMN last_visited INTEGER NOT NULL DEFAULT 0")
        if ("previous_visited" !in columns) db.execSQL("ALTER TABLE visited_work ADD COLUMN previous_visited INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE visited_work SET last_visited=COALESCE((SELECT MAX(h.visited) FROM history h WHERE instr(h.url,visited_work.work_key)>0),first_visited) WHERE last_visited=0")
    }
    internal fun visitTimes(): Map<String, VisitTimes> = readableDatabase.rawQuery(
        "SELECT work_key,first_visited,previous_visited,last_visited FROM visited_work",null
    ).use { c -> buildMap {
        while(c.moveToNext()) put(c.getString(0), VisitTimes(c.getLong(1),
            c.getLong(2).takeIf { it>0 }, c.getLong(3)))
    } }
    private fun insertVisited(db: SQLiteDatabase,key: String,at: Long) {
        val values = ContentValues().apply { put("work_key",key); put("first_visited",at) }
        db.insertWithOnConflict("visited_work",null,values,SQLiteDatabase.CONFLICT_IGNORE)
    }
    internal fun loadOwnedEvidence(): Map<String, Set<String>> {
        val entries = linkedMapOf<String,MutableSet<String>>()
        readableDatabase.rawQuery("SELECT hash,location FROM owned_evidence",null).use { cursor ->
            while (cursor.moveToNext()) entries.getOrPut(cursor.getString(0)) { linkedSetOf() }.add(cursor.getString(1))
        }
        return entries.mapValues { it.value.toSet() }
    }
    internal fun writeOwnedEvidence(values: Map<String, Set<String>>) {
        if (values.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            values.forEach { (hash,locations) ->
                val normalized = Btih.normalize(hash)
                if (normalized != null) locations.filter { it in setOf("saved","played","temp","downloaded") }.forEach { location ->
                    val cv = ContentValues().apply {
                        put("hash",normalized); put("location",location); put("confirmed",System.currentTimeMillis())
                    }
                    db.insertWithOnConflict("owned_evidence",null,cv,SQLiteDatabase.CONFLICT_IGNORE)
                }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    internal fun pruneObservations(now: Long) {
        val cutoff = now - 168L * 3_600_000L
        writableDatabase.delete("resource_observation", "checked<=? OR checked>?", arrayOf(cutoff.toString(),now.toString()))
    }
    internal fun loadObservations(): Map<String, ResourceObservation> = readableDatabase.rawQuery(
        "SELECT work_key,checked,positive FROM resource_observation",null).use { cursor ->
        buildMap { while (cursor.moveToNext()) put(cursor.getString(0),ResourceObservation(cursor.getLong(1),cursor.getInt(2)!=0)) }
    }
    internal fun recordObservation(key: String, value: ResourceObservation) {
        val values = ContentValues().apply { put("work_key",key); put("checked",value.at); put("positive",if (value.positive) 1 else 0) }
        writableDatabase.insertWithOnConflict("resource_observation",null,values,SQLiteDatabase.CONFLICT_REPLACE)
        writableDatabase.execSQL("DELETE FROM resource_observation WHERE work_key IN (SELECT work_key FROM resource_observation ORDER BY checked DESC, work_key LIMIT -1 OFFSET 2000)")
    }
    internal fun writeResourceObservation(key: String, evidence: WorkEvidence?, stamp: ResourceObservation) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (evidence != null) writeEvidence(key,evidence)
            recordObservation(key,stamp)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    internal fun clearObservations() { writableDatabase.delete("resource_observation",null,null) }
    internal fun loadEvidence(): Map<String, WorkEvidence> {
        val hashes = linkedMapOf<String, MutableSet<String>>()
        val ltx = linkedMapOf<String, MutableSet<String>>()
        readableDatabase.rawQuery("SELECT work_key,hash,ltx FROM work_evidence", null).use { cursor ->
            while (cursor.moveToNext()) {
                val key = cursor.getString(0)
                val hash = cursor.getString(1)
                hashes.getOrPut(key) { linkedSetOf() }.add(hash)
                if (cursor.getInt(2) != 0) ltx.getOrPut(key) { linkedSetOf() }.add(hash)
            }
        }
        return hashes.mapValues { (key, values) -> WorkEvidence(values.toSet(), ltx[key].orEmpty().toSet()) }
    }
    internal fun writeEvidence(key: String, evidence: WorkEvidence) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (hash in evidence.hashes) {
                val values = ContentValues().apply {
                    put("work_key", key); put("hash", hash); put("ltx", if (hash in evidence.ltx) 1 else 0)
                    put("observed", System.currentTimeMillis())
                }
                db.insertWithOnConflict("work_evidence", null, values, SQLiteDatabase.CONFLICT_IGNORE)
                if (hash in evidence.ltx) db.execSQL("UPDATE work_evidence SET ltx=1 WHERE work_key=? AND hash=?", arrayOf(key,hash))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    internal fun writeEvidenceBatch(values: Map<String,WorkEvidence>) {
        if (values.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            values.forEach { (key,evidence) -> writeEvidence(key,evidence) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun rememberMetadata(card: MovieCard) {
        val key = workKey(card.url) ?: return
        if (card.cover.isBlank() && card.code.isBlank()) return
        val db = writableDatabase
        val values = ContentValues().apply {
            put("work_key", key); put("cover", card.cover); put("code", card.code)
        }
        db.insertWithOnConflict("work_metadata", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        if (card.cover.isNotBlank()) db.execSQL("UPDATE work_metadata SET cover=? WHERE work_key=?", arrayOf(card.cover,key))
        if (card.code.isNotBlank()) db.execSQL("UPDATE work_metadata SET code=? WHERE work_key=?", arrayOf(card.code,key))
    }
    private fun metadata(pages: List<Page>): List<Page> {
        val keys = pages.mapNotNull { workKey(it.url) }.distinct()
        if (keys.isEmpty()) return pages
        val entries = HashMap<String, Pair<String, String>>()
        keys.chunked(100).forEach { batch ->
            val placeholders = batch.joinToString(",") { "?" }
            readableDatabase.rawQuery("SELECT work_key,cover,code FROM work_metadata WHERE work_key IN ($placeholders)", batch.toTypedArray()).use {
                while (it.moveToNext()) entries[it.getString(0)] = it.getString(1) to it.getString(2)
            }
        }
        return pages.map { page ->
            entries[workKey(page.url)]?.let { page.copy(cover = it.first, code = it.second) } ?: page
        }
    }

    private fun put(table: String, urlColumn: String, url: String, title: String, timeColumn: String) {
        val v = ContentValues().apply { put(urlColumn, url); put("title", title.take(300)); put(timeColumn, System.currentTimeMillis()) }
        writableDatabase.insertWithOnConflict(table, null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun history(url: String, title: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // Commit the permanent mark and the ordinary history entry together.
            val now = System.currentTimeMillis()
            workKey(url)?.let { key ->
                insertVisited(db,key,now)
                db.execSQL("UPDATE visited_work SET previous_visited=CASE WHEN last_visited>0 AND last_visited<? THEN last_visited ELSE previous_visited END, last_visited=MAX(last_visited,?) WHERE work_key=?",
                    arrayOf(now,now,key))
            }
            put("history", "url", url, title, "visited")
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun bookmark(url: String, title: String) = put("bookmarks", "url", url, title, "added")
    fun hasBookmark(url: String): Boolean = readableDatabase.rawQuery("SELECT 1 FROM bookmarks WHERE url=?", arrayOf(url)).use { it.moveToFirst() }
    fun removeBookmark(url: String) { writableDatabase.delete("bookmarks", "url=?", arrayOf(url)) }
    /** No TTL, pruning or dependence on the ordinary history table. */
    internal fun visitedWorks(): Set<String> = readableDatabase.rawQuery("SELECT work_key FROM visited_work",null).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }
    fun removeHistory() { writableDatabase.delete("history", null, null) }
    fun removeMagnets() { writableDatabase.delete("magnets", null, null) }
    fun pages(table: String): List<Page> {
        require(table == "history" || table == "bookmarks")
        val timestamp = if (table == "history") "visited" else "added"
        // Read the complete local index in bounded, stable keyset batches.
        // The secondary URL key prevents dropped rows with equal timestamps.
        return buildList {
            var last: Page? = null
            while (true) {
                val anchor = last
                val where = if (anchor == null) "" else " WHERE ($timestamp < ? OR ($timestamp = ? AND url < ?))"
                val args = anchor?.let { arrayOf(it.visitedAt.toString(),it.visitedAt.toString(),it.url) }
                val batch = readableDatabase.rawQuery("SELECT url,title,$timestamp FROM $table$where ORDER BY $timestamp DESC,url DESC LIMIT 100",args).use { cursor ->
                    buildList { while(cursor.moveToNext()) add(Page(cursor.getString(0),cursor.getString(1),cursor.getLong(2))) }
                }
                addAll(metadata(batch))
                if (batch.size < 100) break
                last = batch.last()
            }
        }
    }
    fun page(table: String, url: String): Page? {
        require(table == "history" || table == "bookmarks")
        val timestamp = if (table == "history") "visited" else "added"
        val row = readableDatabase.rawQuery("SELECT url,title,$timestamp FROM $table WHERE url=?",arrayOf(url)).use { cursor ->
            if(cursor.moveToFirst()) Page(cursor.getString(0),cursor.getString(1),cursor.getLong(2)) else null
        }
        return row?.let { metadata(listOf(it)).single() }
    }
    fun saveMagnet(item: Magnet) {
        val sourceDate = MagnetTools.sourceDate(item.date).ifBlank {
            readableDatabase.rawQuery("SELECT source_date FROM magnets WHERE uri=?",arrayOf(item.uri)).use {
                if(it.moveToFirst()) it.getString(0).orEmpty() else ""
            }
        }
        val cv = ContentValues().apply {
            put("source_date",sourceDate)
            put("uri", item.uri); put("label", item.label.take(300)); put("size", item.size.take(100));
            put("display_name", MagnetTools.displayNameOrNull(item).orEmpty())
            put("page_url", item.pageUrl); put("added", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("magnets", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }
    private fun readMagnet(cursor: android.database.Cursor) = Magnet(cursor.getString(0),cursor.getString(1),cursor.getString(2).orEmpty(),cursor.getString(3).orEmpty(),cursor.getString(4).orEmpty(),cursor.getString(5).orEmpty())
    fun magnet(uri: String): Magnet? = readableDatabase.rawQuery(
        "SELECT uri,label,size,page_url,display_name,source_date FROM magnets WHERE uri=?",arrayOf(uri)
    ).use { if(it.moveToFirst()) readMagnet(it) else null }
    fun magnets(): List<Magnet> = buildList {
        var last: Pair<Long,String>? = null
        while(true) {
            val anchor = last
            val where = if(anchor == null) "" else " WHERE (added < ? OR (added = ? AND uri < ?))"
            val args = anchor?.let { arrayOf(it.first.toString(),it.first.toString(),it.second) }
            var count = 0
            readableDatabase.rawQuery("SELECT uri,label,size,page_url,display_name,source_date,added FROM magnets$where ORDER BY added DESC,uri DESC LIMIT 100",args).use { cursor ->
                while(cursor.moveToNext()) {
                    add(readMagnet(cursor))
                    last = cursor.getLong(6) to cursor.getString(0)
                    count++
                }
            }
            if(count < 100) break
        }
    }
}
