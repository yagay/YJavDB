(function () {
  'use strict';
  const here = new URL(location.href);
  const clean = x => String(x || '').replace(/\s+/g,' ').trim();
  const tabs = [], filters = [], sorting = [];
  const seen = new Set();
  const groups = new Map();
  const pathFor = container => {
    const path = [];
    for (let el = container; el; el = el.parentElement) {
      if (!el.matches?.('.filter,.filters,.filter-panel,.filter-buttons,.movie-list-filter,.filter-group,.filter-section,.tag-group,.category-group,fieldset,details,[data-filter-group]')) continue;
      const heading = Array.from(el.children || []).find(c => c.matches?.('h2,h3,h4,h5,legend,summary,.title,.label,.group-title,.category-title'));
      const title = clean(el.getAttribute('aria-label') || el.getAttribute('data-title') || heading?.textContent);
      if (title && title !== path[0]) path.unshift(title);
    }
    return path;
  };
  const listingRoute = /^\/(?:censored|uncensored|western|fc2|anime)?\/?$/i;
  let unrecognized = 0;
  // List-page controls only. Never infer destinations for JS-only buttons.
  const selector = '.tabs a[href], [role="tablist"] a[href], .filter a[href], .filters a[href], .filter-panel a[href], .filter-buttons a[href], .movie-list-filter a[href], .sort a[href], .sort-options a[href], .buttons a[href], a.button[href], .filter button, .filters button, .filter-panel button, .filter-buttons button, .movie-list-filter button, .sort button, .sort-options button';
  document.querySelectorAll(selector).forEach(node => {
    if (node.closest('header,.navbar,footer,.pagination,.movie-list .item,.movie-box,article,.tag-category')) return;
    const title = clean(node.textContent || node.getAttribute('aria-label') || node.getAttribute('title'));
    const raw = node.getAttribute('href');
    if (!title) return;
    const tabGroup = node.closest('.tabs,[role="tablist"]');
    const sortGroup = node.closest('.sort,.sort-options,.sort-list');
    const inSort = !!sortGroup || /^(sorted by|sort by)|排序$/i.test(title);
    const layout = /^(large cover|small cover|大封面|小封面|大圖|小圖)$/i.test(title);
    if (layout) return;
    const selected = node.matches('.is-active,.active,.selected,.is-selected,.is-info,.is-link,[aria-selected="true"],[aria-current="page"]') ||
      !!node.closest('li.is-active,li.active');
    const hasTarget = !!raw && !/^\s*(?:#|javascript:)/i.test(raw);
    // Keep a selected non-navigable control for state display, never invent an action.
    if (!hasTarget && !selected) { unrecognized++; return; }
    let url;
    try { url = new URL(hasTarget ? raw : here.href, here.href); } catch (_) { return; }
    const crossListTab = tabGroup && listingRoute.test(here.pathname) && listingRoute.test(url.pathname);
    if (url.protocol !== 'https:' || url.origin !== here.origin || url.username || url.password ||
        (url.pathname !== here.pathname && !crossListTab) || url.hash) return;
    const inTabs = !!tabGroup && !inSort;
    const changed = new Set([...here.searchParams.keys(),...url.searchParams.keys()]);
    for (const key of [...changed]) if (JSON.stringify(here.searchParams.getAll(key)) === JSON.stringify(url.searchParams.getAll(key))) changed.delete(key);
    if (changed.size && [...changed].every(k => /^(page|p|layout|cover)$/i.test(k))) return;
    if (!inTabs && !inSort && !changed.size && !selected) { unrecognized++; return; }
    const group = inTabs ? tabs : inSort ? sorting : filters;
    const container = (inSort ? sortGroup || tabGroup : tabGroup) ||
      node.closest('.filter,.filters,.filter-panel,.filter-buttons,.movie-list-filter,.buttons') || node.parentElement;
    if (!groups.has(container)) groups.set(container, groups.size);
    const groupId = groups.get(container);
    const key = JSON.stringify([inTabs?'tab':inSort?'sort':'filter',groupId,title,url.href]);
    if (seen.has(key)) return;
    seen.add(key);
    const disabled = !hasTarget || node.matches(":disabled,[aria-disabled=true],.is-disabled") ||
      !!node.closest("[aria-disabled=true],li.is-disabled");
    group.push({title,url:url.href,selected,disabled,group:groupId,path:pathFor(container)});
  });
  return JSON.stringify({url:here.href,tabs,filters,sorting,unrecognized});
})();