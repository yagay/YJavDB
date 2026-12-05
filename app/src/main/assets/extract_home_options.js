(function () {
  'use strict';
  const here = new URL(location.href);
  const clean = x => String(x || '').replace(/\s+/g,' ').trim();
  const tabs = [], filters = [], sorting = [];
  const seen = new Set();
  let unrecognized = 0;
  // List-page controls only. Never infer destinations for JS-only buttons.
  const selector = '.tabs a[href], [role="tablist"] a[href], .filter a[href], .filters a[href], .filter-panel a[href], .filter-buttons a[href], .movie-list-filter a[href], .sort a[href], .sort-options a[href], .buttons a[href], a.button[href]';
  document.querySelectorAll(selector).forEach(node => {
    if (node.closest('header,.navbar,footer,.pagination,.movie-list .item,.movie-box,article,.tag-category')) return;
    const title = clean(node.textContent || node.getAttribute('aria-label') || node.getAttribute('title'));
    const raw = node.getAttribute('href');
    if (!title || !raw || /^\s*#/.test(raw)) return;
    let url;
    try { url = new URL(raw, here.href); } catch (_) { return; }
    if (url.protocol !== 'https:' || url.hostname !== here.hostname || url.username || url.password ||
        url.pathname !== here.pathname || url.hash) return;
    // Ignore pagination-only and unrelated menu links. The selected state is read from the actual DOM.
    const selected = node.matches('.is-active,.active,.selected,.is-selected,.is-info,.is-link,[aria-selected="true"],[aria-current="page"]') ||
      !!node.closest('li.is-active,li.active');
    const inTabs = !!node.closest('.tabs,[role="tablist"]');
    const inSort = !!node.closest('.sort,.sort-options,.sort-list') || /^(sorted by|sort by|排序|按.*排序)/i.test(title);
    const layout = /^(large cover|small cover|大封面|小封面|大圖|小圖)$/i.test(title);
    if (layout) return; // Native layout preference, not a navigation action.
    const changed = new Set([...here.searchParams.keys(),...url.searchParams.keys()]);
    for (const key of [...changed]) if (JSON.stringify(here.searchParams.getAll(key)) === JSON.stringify(url.searchParams.getAll(key))) changed.delete(key);
    if (changed.size && [...changed].every(k => /^(page|p)$/i.test(k))) return;
    if (!inTabs && !inSort && !changed.size && !selected) { unrecognized++; return; }
    const group = inTabs ? tabs : inSort ? sorting : filters;
    const key = JSON.stringify([inTabs?'tab':inSort?'sort':'filter',title,url.href]);
    if (seen.has(key)) return;
    seen.add(key);
    group.push({title,url:url.href,selected});
  });
  return JSON.stringify({url:here.href,tabs,filters,sorting,unrecognized});
})();