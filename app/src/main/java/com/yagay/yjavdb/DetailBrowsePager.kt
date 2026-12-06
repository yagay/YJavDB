package com.yagay.yjavdb

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Only the settled destination can trigger navigation. Neighbour pages are inert placeholders. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DetailBrowsePager(session:DetailBrowseSession,selected:MovieCard,crossPage:Boolean,
    pending:Boolean,error:String?,onSelect:(Int)->Unit,onRetry:()->Unit,modifier:Modifier=Modifier,
    content:@Composable (MovieCard)->Unit){
    val index=session.indexOf(selected.url).coerceAtLeast(0)
    val extra=session.next(crossPage)!=null
    val count=session.entries.size+if(extra)1 else 0
    val pager=rememberPagerState(initialPage=index){count.coerceAtLeast(1)}
    val latestSelect by rememberUpdatedState(onSelect)
    val scope=rememberCoroutineScope()
    LaunchedEffect(pager){
        snapshotFlow{pager.settledPage}.distinctUntilChanged().collect{latestSelect(it)}
    }
    Column(modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick={scope.launch{pager.animateScrollToPage((pager.currentPage-1).coerceAtLeast(0))}},
                enabled=pager.currentPage>0){Icon(Icons.Default.ChevronLeft,"上一部")}
            Text(if(pager.currentPage>=session.entries.size)"下一页" else "${pager.currentPage+1} / ${session.entries.size}",
                Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,
                color=MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick={scope.launch{pager.animateScrollToPage((pager.currentPage+1).coerceAtMost(count-1))}},
                enabled=pager.currentPage<count-1){Icon(Icons.Default.ChevronRight,"下一部")}
        }
        HorizontalPager(state=pager,modifier=Modifier.weight(1f).fillMaxWidth(),
            beyondViewportPageCount=0,userScrollEnabled=count>1){position->
            val movie=session.entries.getOrNull(position)?.movie
            when{
                movie==null->Column(Modifier.fillMaxSize().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.Center){
                    if(pending){CircularProgressIndicator();Spacer(Modifier.height(12.dp))}
                    Text(error?:if(pending)"正在读取下一页列表…" else "继续浏览下一页")
                    if(error!=null)TextButton(onClick=onRetry){Text(if(error.contains("可继续下一页"))"继续下一页" else "重试")}
                }
                workKey(movie.url)==workKey(selected.url)->key(movie.url){content(movie)}
                else->Column(Modifier.fillMaxSize().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.Center){
                    Text(movie.code.ifBlank{movie.title},style=MaterialTheme.typography.titleLarge)
                    if(movie.code.isNotBlank())Text(movie.title,style=MaterialTheme.typography.bodyMedium)
                    Text("滑动停稳后加载详情",style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
