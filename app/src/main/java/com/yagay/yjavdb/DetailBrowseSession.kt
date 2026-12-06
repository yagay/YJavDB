package com.yagay.yjavdb

/** Immutable sequence captured from the visible list, never from speculative detail reads. */
internal data class DetailBrowseEntry(val movie:MovieCard,val route:String?,val listIndex:Int)
internal data class DetailBrowseSession(val entries:List<DetailBrowseEntry>,val originTab:PageTab,
    val nextRoute:String?=null,val loadedRoutes:Set<String> = emptySet()) {
    fun indexOf(url:String):Int {
        val key=workKey(url)?:return -1
        return entries.indexOfFirst{workKey(it.movie.url)==key}
    }
    fun next(crossPage:Boolean):String? = nextRoute?.takeIf{crossPage&&it !in loadedRoutes}
    fun advanceEmpty(route:String,next:String?):DetailBrowseSession? {
        if(route!=nextRoute||route in loadedRoutes)return null
        return copy(nextRoute=validatedNext(route,next,loadedRoutes+route),loadedRoutes=loadedRoutes+route)
    }
    fun append(route:String,cards:List<MovieCard>,next:String?):DetailBrowseSession? {
        if(route!=nextRoute||route in loadedRoutes)return null
        val known=entries.mapNotNull{workKey(it.movie.url)}.toMutableSet()
        val added=cards.mapIndexedNotNull{idx,movie->
            val key=workKey(movie.url)?:return@mapIndexedNotNull null
            if(known.add(key))DetailBrowseEntry(movie,route,idx)else null
        }
        if(added.isEmpty())return null
        return copy(entries=entries+added,nextRoute=validatedNext(route,next,loadedRoutes+route),loadedRoutes=loadedRoutes+route)
    }
    companion object{
        fun create(cards:List<MovieCard>,origin:PageTab,route:String?=null,next:String?=null):DetailBrowseSession{
            val seen=mutableSetOf<String>()
            val entries=cards.mapIndexedNotNull{idx,movie->
                val key=workKey(movie.url)?:return@mapIndexedNotNull null
                if(seen.add(key))DetailBrowseEntry(movie,route,idx)else null
            }
            return DetailBrowseSession(entries,origin,route?.let{validatedNext(it,next,setOf(it))},setOfNotNull(route))
        }
        private fun validatedNext(route:String,next:String?,seen:Set<String>):String? =
            next?.takeIf{it !in seen && DefaultFilter.sameDestination(route,it)}
    }
}
