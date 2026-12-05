(function () {
  'use strict';
  const allowed = raw => {
    try {
      const u = new URL(raw, location.href);
      return raw && !/^\s*#/.test(raw) && !u.username && !u.password && u.protocol === 'https:' && (u.hostname === 'javdb.com' || u.hostname.endsWith('.javdb.com')) ? u.href : '';
    } catch (_) { return ''; }
  };
  const clean = value => String(value || '').replace(/\s+/g, ' ').trim();
  const groupSelector = 'li,.dropdown,.navbar-item,.menu-item,.submenu,.nav-group,.category-group,details,[data-category-group],[data-menu-group]';
  const parentPath = anchor => {
    const path = [];
    for (let el = anchor.parentElement; el; el = el.parentElement) {
      if (!el.matches?.(groupSelector)) continue;
      const children = Array.from(el.children || []);
      const heading = children.find(c => c !== anchor && c.matches?.('a,button,summary,.dropdown-trigger,.navbar-link,.menu-label,.group-title,.category-title,h2,h3,h4'));
      const title = clean(el.getAttribute?.('aria-label') || el.getAttribute?.('data-title') || heading?.textContent);
      if (title && title !== clean(anchor.textContent) && path[0] !== title) path.unshift(title);
    }
    return path;
  };
  const links = [], categories = [], seen = new Set(), categorySeen = new Set();
  const menuCandidates = new Map();
  const section = url => new URL(url).pathname.match(/^\/(tags|rankings|actors|series|makers)(?:\/|$)/)?.[1];
  const categoryNames = new Set([
    'censored', 'uncensored', 'western', '有码', '有碼', '无码', '無碼',
    '欧美', '歐美', 'fc2', 'anime', '最新', 'latest', 'newest'
  ]);
  const routeNameMismatch = (title, url) => {
    const path = new URL(url).pathname;
    const name = title.toLowerCase().trim();
    // Content/filter categories are not site sections and must never be
    // displayed under "网站其他栏目", especially when links resolve to actors.
    if (categoryNames.has(name)) return true;
    if (/^\/(?:actors|makers|directors|series|publishers)(?:\/|$)/.test(path)) {
      if (/^(?:censored|uncensored|western|latest|newest|有码|有碼|无码|無碼|欧美|歐美)/i.test(name)) return true;
    }
    return false;
  };
  document.querySelectorAll('header a[href], nav a[href], .navbar a[href], .navbar-menu a[href], [role="navigation"] a[href]')
    .forEach(anchor => {
      const url = allowed(anchor.getAttribute('href'));
      const title = (anchor.textContent || anchor.getAttribute('title') || '').replace(/\s+/g, ' ').trim();
      if (!url || !title) return;
      const path = parentPath(anchor);
      const key = JSON.stringify([path, title, url]);
      if (section(url) && (path.length || !routeNameMismatch(title, url))) {
        menuCandidates.set(key, {title, url, path});
      }
      if (routeNameMismatch(title, url)) {
        const dest = new URL(url);
        if (!/^\/(?:actors|makers|directors|series|publishers|video_codes|v|login|logout)(?:\/|$)/i.test(dest.pathname) &&
            (dest.pathname === '/' || /^\/(?:tags|rankings|categories)(?:\/|$)/i.test(dest.pathname)) &&
            !categorySeen.has(key)) {
          categorySeen.add(key);
          categories.push({title, url, path});
        }
        return;
      }
      if (seen.has(key) || url === location.href) return;
      seen.add(key);
      links.push({title, url, path});
    });
  const candidates = [...menuCandidates.values()];
  // A parent heading can be a button or summary with no navigable URL.
  // Keep its descendants; the native tree synthesizes only their structural parent nodes.
  const menu = candidates.filter(link => {
    if (!link.path.length) return true;
    const roots = candidates.filter(parent => !parent.path.length && parent.title === link.path[0]);
    return !roots.length || roots.some(parent => section(parent.url) === section(link.url));
  });
  return JSON.stringify({url: location.href, links, categories, menu});
})();
