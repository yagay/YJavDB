(function () {
  'use strict';
  const current = new URL(location.href);
  const safe = raw => {
    if (!raw || /^\s*#/.test(raw)) return '';
    try {
      const u = new URL(raw, current.href);
      if (u.protocol !== 'https:' || u.username || u.password || u.hostname !== current.hostname ||
          u.pathname !== current.pathname || u.href === current.href) return '';
      return u.href;
    } catch (_) { return ''; }
  };
  const pick = selector => {
    const node = document.querySelector(selector);
    return node && !node.hasAttribute('disabled') && node.getAttribute('aria-disabled') !== 'true'
      ? safe(node.getAttribute('href')) : '';
  };
  const pages = [], seen = new Set();
  document.querySelectorAll('.pagination a[href], nav[aria-label="Pagination"] a[href], .pager a[href]').forEach(node => {
    const title = String(node.textContent || '').trim();
    if (!/^\d+$/.test(title)) return;
    const url = safe(node.getAttribute('href'));
    if (url && !seen.has(url)) { seen.add(url); pages.push({title,url}); }
  });
  return JSON.stringify({url:current.href, pages,
    next:pick('a[rel="next"], .pagination-next[href], .pagination .next a[href]'),
    previous:pick('a[rel="prev"], .pagination-previous[href], .pagination .prev a[href]')});
})();