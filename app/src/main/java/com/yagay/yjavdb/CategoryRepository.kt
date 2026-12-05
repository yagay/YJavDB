package com.yagay.yjavdb

internal fun homeOptionLabel(title: String): String = when (title.trim().lowercase()) {
    "all" -> "全部"
    "censored" -> "有码"
    "uncensored" -> "无码"
    "western" -> "欧美"
    "anime" -> "动画"
    "sorted by magnet updated date", "sort by magnet updated date" -> "磁力更新时间"
    "sorted by released date", "sort by released date" -> "发行日期"
    "sorted by release date", "sort by release date" -> "发行日期"
    "sorted by rating", "sort by rating" -> "评分"
    else -> title
}

/** Combine both page extractors without losing the hierarchy or original destinations. */
internal fun homeFilterGroups(options: HomeOptions?, fallback: SiteFilters?): List<FilterGroup> {
    val homeItems = options?.filters.orEmpty() + options?.sorting.orEmpty()
    val parsed = fallback?.groups.orEmpty().map { group ->
        group.copy(links = group.links.map { link ->
            val matches = homeItems.filter { it.url == link.url && homeOptionLabel(it.title) == homeOptionLabel(link.title) }
            if (matches.isEmpty()) link else link.copy(selected = matches.any { it.selected }, disabled = matches.all { it.disabled })
        })
    }
    fun supplement(items: List<HomeOption>, role: GroupRole): List<FilterGroup> =
        items.groupBy { it.group to it.path }.mapNotNull { (key, candidates) ->
            val covered = parsed.filter { it.role == role && (key.second.isEmpty() || it.categoryPath() == key.second) }
                .flatMap { it.links }.map { homeOptionLabel(it.title) to it.url }.toSet()
            val values = candidates.filterNot { (homeOptionLabel(it.title) to it.url) in covered }
            if (values.isEmpty()) return@mapNotNull null
            val path = key.second.ifEmpty { listOf(if (role == GroupRole.SORT) "排序" else "筛选 ${key.first + 1}") }
            FilterGroup(path.last(), values.map {
                FilterLink(homeOptionLabel(it.title), it.url, it.selected,
                    kind = if (role == GroupRole.SORT) ControlKind.SORT else ControlKind.LINK,
                    disabled = it.disabled)
            }, path, "home:${role.name}:${key.first}:${path.joinToString("/")}", role)
        }
    return parsed.map { group ->
        if (group.role != GroupRole.SORT) group else group.copy(links = group.links.map {
            it.copy(title = homeOptionLabel(it.title))
        })
    } + supplement(options?.filters.orEmpty(), GroupRole.FILTER) + supplement(options?.sorting.orEmpty(), GroupRole.SORT)
}

internal object CategoryRepository {
    fun groups(snapshot: PageSnapshot?): List<FilterGroup> {
        if (snapshot == null) return emptyList()
        val source = if (snapshot.kind == PageKind.HOME) homeFilterGroups(snapshot.home, snapshot.filters)
            else snapshot.filters?.groups.orEmpty()
        return source.map { group ->
            group.copy(links = group.links.filter { valid(it.url) }.distinctBy { it.title to it.url })
        }.filter { it.links.isNotEmpty() }
    }
    fun canOpen(snapshot: PageSnapshot?, source: String, target: String): Boolean =
        snapshot?.url == source && SitePolicy.filterAllowed(source, target, groups(snapshot))
}
