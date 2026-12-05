(function () {
  'use strict';
  const regions = '.tabs,[role="tablist"],.filters,.filter,.filter-panel,.filter-buttons,.movie-list-filter,.sort,.sort-options,.buttons,a.button,.pagination,a[rel="next"],a[rel="prev"],.movie-list,.movie-box,.video-list,.video-grid,.grid-list,#videos,.movies,.weekly-recommendations,.recommendations';
  const key = '__yjavdbHomeChanges';
  if (!window[key]) {
    if (!document.documentElement || typeof MutationObserver !== 'function') return true;
    const state = {url: '', dirty: true};
    const element = node => node.nodeType === 1 ? node : node.parentElement;
    const within = node => Boolean(element(node)?.closest(regions));
    const contains = node => within(node) || Boolean(element(node)?.querySelector(regions));
    new MutationObserver(records => {
      if (records.some(record => within(record.target) ||
          [...record.addedNodes, ...record.removedNodes].some(contains))) state.dirty = true;
    }).observe(document.documentElement, {
      subtree: true, childList: true, characterData: true, attributes: true,
      attributeFilter: ['class', 'href', 'aria-selected', 'aria-pressed', 'aria-current',
        'aria-disabled', 'disabled', 'hidden', 'src', 'srcset', 'data-src', 'data-srcset', 'data-original']
    });
    window[key] = state;
  }
  const state = window[key];
  const changed = state.dirty || state.url !== location.href;
  state.url = location.href;
  state.dirty = false;
  return changed;
})();
