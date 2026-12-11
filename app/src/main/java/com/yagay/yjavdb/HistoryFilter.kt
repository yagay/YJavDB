package com.yagay.yjavdb

internal enum class HistoryPresence { ANY, YES, NO;
    fun matches(flag: Boolean) = this == ANY || (this == YES && flag) || (this == NO && !flag)
}

internal fun historyMatches(flags: ResourceFlags, owned: HistoryPresence, ltx: HistoryPresence): Boolean =
    owned.matches(flags.owned) && ltx.matches(flags.ltx)

/** Membership only: no sorting, random state, or mutation. */
internal fun filterHistory(pages: List<Page>, flags: Map<String, ResourceFlags>,
    owned: HistoryPresence, ltx: HistoryPresence): List<Page> =
    pages.filter { page ->
        if (workKey(page.url) == null) owned == HistoryPresence.ANY && ltx == HistoryPresence.ANY
        else historyMatches(flags[page.url] ?: ResourceFlags(), owned, ltx)
    }
