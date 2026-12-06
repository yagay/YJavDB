package com.yagay.yjavdb

/** Historical statistics only: these counts do not assert current cloud ownership. */
internal data class Y115IndexCounts(val total: Int, val saved: Int, val played: Int, val temp: Int, val at: Long,
    val liveTotal: Int = total, val historyTotal: Int = 0, val downloaded: Int = 0) {
    companion object {
        fun from(snapshot: Y115Snapshot): Y115IndexCounts {
            var saved = 0
            var played = 0
            var temp = 0
            for (locations in snapshot.entries.values) {
                if ("saved" in locations) saved++
                if ("played" in locations) played++
                if ("temp" in locations) temp++
            }
            val history = snapshot.historyEntries
            val all = snapshot.entries.keys + history.keys
            return Y115IndexCounts(all.size,saved,played,temp,snapshot.syncedAt,
                snapshot.entries.size,history.size,history.values.count { "downloaded" in it })
        }
    }
}
internal data class Y115MatchCounts(val scannedWorks: Int, val scannedHashes: Int,
    val ownedWorks: Int, val ownedHashes: Int, val ltxHashes: Int) {
    companion object {
        fun from(works: Map<String, WorkEvidence>, owned: Map<String, Set<String>>): Y115MatchCounts {
            val scanned = HashSet<String>()
            val matches = HashSet<String>()
            val ltx = HashSet<String>()
            var matchedWorks = 0
            for (work in works.values) {
                scanned.addAll(work.hashes)
                ltx.addAll(work.ltx)
                val confirmed = work.hashes.filter { owned[it].orEmpty().isNotEmpty() }
                if (confirmed.isNotEmpty()) {
                    matchedWorks++
                    matches.addAll(confirmed)
                }
            }
            return Y115MatchCounts(works.size,scanned.size,matchedWorks,matches.size,ltx.size)
        }
    }
}
