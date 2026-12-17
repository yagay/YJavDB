package com.yagay.yjavdb

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoreMigrationTest {
    private lateinit var context: Context
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    private val other = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    private val url = "https://javdb.com/v/example"
    @Before fun setup() {
        context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("catalog.db")
        context.getSharedPreferences("work_magnet_index_v1", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @After fun cleanup() {
        context.deleteDatabase("catalog.db")
        context.getSharedPreferences("work_magnet_index_v1", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @Test fun upgradesVersionOneWithoutDeletingExistingData() {
        val legacy = object : SQLiteOpenHelper(context, "catalog.db", null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE bookmarks(url TEXT PRIMARY KEY,title TEXT NOT NULL,added INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE history(url TEXT PRIMARY KEY,title TEXT NOT NULL,visited INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE magnets(uri TEXT PRIMARY KEY,label TEXT NOT NULL,size TEXT,page_url TEXT,added INTEGER NOT NULL)")
            }
            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Unexpected legacy migration")
        }
        legacy.writableDatabase.apply {
            execSQL("INSERT INTO bookmarks VALUES(?,?,?)", arrayOf(url,"saved",1))
            execSQL("INSERT INTO history VALUES(?,?,?)", arrayOf(url,"visited",2))
            execSQL("INSERT INTO magnets VALUES(?,?,?,?,?)", arrayOf("magnet:?xt=urn:btih:$hash","sample","1 MB",url,3))
        }
        legacy.close()
        Store(context).use { store ->
            assertEquals(10,store.writableDatabase.version)
            assertEquals("saved",store.pages("bookmarks").single().title)
            assertEquals("visited",store.pages("history").single().title)
            assertEquals(setOf("/v/example"),store.visitedWorks())
            assertEquals("sample",store.magnets().single().label)
            store.rememberMetadata(MovieCard(url,"saved","CODE","https://example.org/cover.jpg"))
            assertEquals("CODE",store.pages("bookmarks").single().code)
        }
    }
    @Test fun preferenceEvidenceMigrationIsIdempotentAndKeepsLtxSubset() {
        val prefs = context.getSharedPreferences("work_magnet_index_v1", Context.MODE_PRIVATE)
        prefs.edit().putStringSet("/v/example",setOf(hash))
            .putStringSet("ltx:/v/example",setOf(hash,other)).commit()
        Store(context).use { store ->
            migrateWorkEvidence(context,store)
            migrateWorkEvidence(context,store)
            assertEquals(WorkEvidence(setOf(hash),setOf(hash)),store.loadEvidence()["/v/example"])
            store.writeEvidence("/v/example", WorkEvidence(setOf(hash,other),emptySet()))
            assertEquals(WorkEvidence(setOf(hash,other),setOf(hash)),store.loadEvidence()["/v/example"])
        }
        assertTrue(prefs.getBoolean("sqlite_migrated_v2",false))
    }
    @Test fun versionThreeObservationStoragePreservesEvidenceOnClear() {
        Store(context).use { store ->
            store.writeEvidence("/v/example",WorkEvidence(setOf(hash),setOf(hash)))
            val value = ResourceObservation(1000,true)
            store.recordObservation("/v/example",value)
            assertEquals(value,store.loadObservations()["/v/example"])
            store.clearObservations()
            assertTrue(store.loadObservations().isEmpty())
            assertEquals(setOf(hash),store.loadEvidence()["/v/example"]?.ltx)
        }
    }
    @Test fun upgradeFromVersionTwoKeepsEvidence() {
        Store(context).use { store ->
            store.writeEvidence("/v/example",WorkEvidence(setOf(hash),setOf(hash)))
            store.writableDatabase.execSQL("DROP TABLE resource_observation")
            store.writableDatabase.version = 2
        }
        Store(context).use { store ->
            assertEquals(10,store.writableDatabase.version)
            assertEquals(setOf(hash),store.loadEvidence()["/v/example"]?.ltx)
            assertTrue(store.loadObservations().isEmpty())
        }
    }
    @Test fun upgradeFromThreeAndPruneOnlyObservations() {
        val now = 2_000_000_000L
        Store(context).use { store ->
            store.writeEvidence("/v/example",WorkEvidence(setOf(hash),setOf(hash)))
            store.recordObservation("/v/example",ResourceObservation(now-169L*3_600_000L,true))
            store.recordObservation("/v/recent",ResourceObservation(now-1000,false))
            store.writableDatabase.execSQL("DROP INDEX resource_observation_checked")
            store.writableDatabase.version = 3
        }
        Store(context).use { store ->
            assertEquals(10,store.writableDatabase.version)
            store.pruneObservations(now)
            assertEquals(setOf("/v/recent"),store.loadObservations().keys)
            assertEquals(setOf(hash),store.loadEvidence()["/v/example"]?.ltx)
        }
    }
    @Test fun upgradeFromFiveAndKeepOwnedEvidenceAfterReopenAndClear() {
        Store(context).use { store ->
            store.writeEvidence("/v/example",WorkEvidence(setOf(hash),setOf(hash)))
            store.writableDatabase.execSQL("DROP TABLE owned_evidence")
            store.writableDatabase.version = 5
        }
        Store(context).use { store ->
            assertEquals(10,store.writableDatabase.version)
            store.writeOwnedEvidence(mapOf(hash to setOf("saved")))
            store.writeOwnedEvidence(mapOf(hash to setOf("played","invalid")))
            store.recordObservation("/v/example",ResourceObservation(1000,true))
            store.clearObservations()
            store.pruneObservations(System.currentTimeMillis())
        }
        Store(context).use { store ->
            assertEquals(setOf("saved","played"),store.loadOwnedEvidence()[hash])
            assertEquals(setOf(hash),store.loadEvidence()["/v/example"]?.ltx)
            assertTrue(store.loadObservations().isEmpty())
        }
    }
    @Test fun visitedWorksIncludesOlderHistoryAndSurvivesCacheClear() {
        Store(context).use { store ->
            for (i in 0..510) store.history("https://javdb.com/v/item$i","visited")
            store.history("https://javdb.com/tags","category")
            store.history("https://javdb.com/v/item0?page=1","same")
            assertEquals(511,store.visitedWorks().size)
            assertEquals(513,store.pages("history").size)
            store.clearObservations()
        }
        Store(context).use { store ->
            val appearance=VisitedAppearance(store.visitedWorks())
            assertTrue(appearance.visited("https://javdb.com/v/item0"))
            assertEquals(0.65f,appearance.imageAlpha("https://javdb.com/v/item0"),0.001f)
            assertFalse(appearance.visited("https://javdb.com/tags"))
            assertFalse(appearance.copy(enabled=false).visited("https://javdb.com/v/item0"))
            assertEquals(1f,appearance.imageAlpha("https://javdb.com/v/new"),0f)
        }
    }
    @Test fun completeLocalIndexHandlesEqualTimestampsAndMoreThan500Rows() {
        Store(context).use { store ->
            val db = store.writableDatabase
            db.beginTransaction()
            try {
                for(i in 0 until 1105) {
                    val u = "https://javdb.com/v/row$i"
                    db.execSQL("INSERT INTO history VALUES(?,?,?)",arrayOf(u,"history",1L))
                    db.execSQL("INSERT INTO bookmarks VALUES(?,?,?)",arrayOf(u,"saved",1L))
                    db.execSQL("INSERT INTO magnets(uri,label,size,page_url,added) VALUES(?,?,?,?,?)",arrayOf("uri$i","sample","1 MB",u,1L))
                    db.execSQL("INSERT INTO work_metadata VALUES(?,?,?)",arrayOf("/v/row$i","cover","code$i"))
                }
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
            val history = store.pages("history")
            assertEquals(1105,history.size)
            assertEquals(1105,history.map { it.url }.toSet().size)
            assertTrue(history.all { it.code.isNotBlank() })
            assertEquals(1105,store.pages("bookmarks").size)
            assertEquals(1105,store.magnets().size)
            assertEquals("code0",store.page("history","https://javdb.com/v/row0")?.code)
        }
    }
    @Test fun upgradeFromSixMigratesAllHistoryAndMarksSurviveHistoryDeletion() {
        Store(context).use { store ->
            store.writableDatabase.execSQL("DROP TABLE visited_work")
            store.writableDatabase.version = 6
            store.writableDatabase.execSQL("INSERT INTO history VALUES(?,?,?)",arrayOf(url,"old",1L))
            store.writableDatabase.execSQL("INSERT INTO history VALUES(?,?,?)",arrayOf(url+"?page=1","same",2L))
            store.writableDatabase.execSQL("INSERT INTO history VALUES(?,?,?)",arrayOf("https://javdb.com/tags","list",3L))
        }
        Store(context).use { store ->
            assertEquals(10,store.writableDatabase.version)
            assertEquals(setOf("/v/example"),store.visitedWorks())
            store.history("https://javdb.com/v/new","new")
            store.history("https://javdb.com/v/new","again")
            store.removeHistory()
            store.clearObservations()
            store.pruneObservations(System.currentTimeMillis())
            assertTrue(store.pages("history").isEmpty())
        }
        Store(context).use { store ->
            assertEquals(setOf("/v/example","/v/new"),store.visitedWorks())
            assertTrue(VisitedAppearance(store.visitedWorks()).visited(url))
        }
    }
    @Test fun upgradeFromSevenAndKeepSavedSourceDate() {
        val uri="magnet:?xt=urn:btih:$hash"
        Store(context).use { store ->
            store.saveMagnet(Magnet(uri,"sample","1 MB"))
            // Reconstruct the exact v7 schema using SQL supported by older SQLite
            // engines as well as Robolectric. DROP COLUMN requires SQLite 3.35+.
            store.writableDatabase.apply {
                beginTransaction()
                try {
                    execSQL("ALTER TABLE magnets RENAME TO magnets_v8_fixture")
                    execSQL("CREATE TABLE magnets(uri TEXT PRIMARY KEY,label TEXT NOT NULL,size TEXT,page_url TEXT,added INTEGER NOT NULL,display_name TEXT NOT NULL DEFAULT '')")
                    execSQL("INSERT INTO magnets(uri,label,size,page_url,added,display_name) SELECT uri,label,size,page_url,added,display_name FROM magnets_v8_fixture")
                    execSQL("DROP TABLE magnets_v8_fixture")
                    version=7
                    setTransactionSuccessful()
                } finally { endTransaction() }
            }
        }
        Store(context).use { store ->
            assertEquals(10,store.writableDatabase.version)
            assertEquals("",store.magnets().single().date)
            assertEquals(uri,store.magnets().single().uri)
            assertEquals("sample",store.magnets().single().label)
            assertEquals("1 MB",store.magnets().single().size)
            store.saveMagnet(Magnet(uri,"sample","1 MB",date="2026-12-06"))
            store.saveMagnet(Magnet(uri,"sample","1 MB"))
        }
        Store(context).use { store -> assertEquals("2026-12-06",store.magnets().single().date) }
    }
    @Test fun upgradeFromFourKeepsSavedNamesAndMetadata() {
        val old = object : SQLiteOpenHelper(context,"catalog.db",null,4) {
            override fun onCreate(db: SQLiteDatabase) {
                // V4 already contained the history and bookmark tables from V1.
                db.execSQL("CREATE TABLE bookmarks(url TEXT PRIMARY KEY,title TEXT NOT NULL,added INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE history(url TEXT PRIMARY KEY,title TEXT NOT NULL,visited INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE magnets(uri TEXT PRIMARY KEY,label TEXT NOT NULL,size TEXT,page_url TEXT,added INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE work_metadata(work_key TEXT PRIMARY KEY, cover TEXT NOT NULL, code TEXT NOT NULL)")
                db.execSQL("CREATE TABLE work_evidence(work_key TEXT NOT NULL, hash TEXT NOT NULL, ltx INTEGER NOT NULL DEFAULT 0, observed INTEGER NOT NULL, PRIMARY KEY(work_key,hash))")
                db.execSQL("CREATE INDEX work_evidence_hash ON work_evidence(hash)")
                db.execSQL("CREATE TABLE resource_observation(work_key TEXT PRIMARY KEY, checked INTEGER NOT NULL, positive INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX resource_observation_checked ON resource_observation(checked DESC, work_key)")
            }
            override fun onUpgrade(db: SQLiteDatabase,oldVersion: Int,newVersion: Int) = error("unexpected")
        }
        val uri = "magnet:?xt=urn:btih:$hash&dn=Sample%20File"
        old.writableDatabase.execSQL("INSERT INTO magnets VALUES(?,?,?,?,?)",arrayOf(uri,"copy","1 MB",url,1))
        old.writableDatabase.execSQL("INSERT INTO history VALUES(?,?,?)",arrayOf(url,"visited",2L))
        old.writableDatabase.execSQL("INSERT INTO bookmarks VALUES(?,?,?)",arrayOf(url,"saved",3L))
        old.close()
        Store(context).use { store ->
            assertEquals(10,store.writableDatabase.version)
            assertEquals("visited",store.pages("history").single().title)
            assertEquals("saved",store.pages("bookmarks").single().title)
            assertEquals(setOf("/v/example"),store.visitedWorks())
            val indexes = store.readableDatabase.rawQuery("SELECT name FROM sqlite_master WHERE type='index'",null).use { cursor ->
                buildSet { while(cursor.moveToNext()) add(cursor.getString(0)) }
            }
            assertTrue(indexes.containsAll(setOf("history_order","bookmarks_order","magnets_order")))
            assertEquals("Sample File",MagnetTools.displayName(store.magnets().single()))
            store.saveMagnet(Magnet(uri,"LTX","1 MB",url,"Sample File"))
            assertEquals("Sample File",store.magnets().single().name)
            assertEquals("LTX",store.magnets().single().label)
        }
    }
}
