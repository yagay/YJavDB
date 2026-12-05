(function () {
  'use strict';
  const clean = value => String(value || '').replace(/\s+/g, ' ').trim();
  const allowed = raw => {
    if (!raw || /^\s*(#|javascript:)/i.test(raw)) return '';
    try {
      const u = new URL(raw, location.href);
      if (u.protocol !== 'https:' || u.username || u.password ||
          !(u.hostname === 'javdb.com' || u.hostname.endsWith('.javdb.com'))) return '';
      // Exclude actions and individual records; retain original navigation query parameters.
      if (/^\/(?:v\/|logout(?:\/|$)|sign[_-]?out(?:\/|$)|(?:users|accounts)\/(?:sign_out|logout)(?:\/|$))/i.test(u.pathname)) return '';
      return u.href;
    } catch (_) { return ''; }
  };
  const nav = 'header, nav, .navbar, .menu, [role="navigation"]';
  const facets = '.tabs, .categories, .category, .filters, .filter, .filter-list, .filter-group, .tags, .tag-list, .tag-group, .facets, .facet, .taxonomy, .classification, .dropdown-menu, .panel, .breadcrumb, [data-category], [data-filter], [role="tablist"], [role="menu"]';
  const scope = nav + ', ' + facets;
  const selector = scope.split(', ').map(s => s + ' a[href]').join(', ');
  const matches = (el, s) => !!(el && el.matches && el.matches(s));
  const closest = (el, s) => el && el.closest ? el.closest(s) : null;
  const attr = (el, name) => el && el.getAttribute ? el.getAttribute(name) : '';
  const heading = el => {
    if (!el) return '';
    const named = clean(attr(el, 'aria-label') || attr(el, 'data-label') || attr(el, 'data-title') || attr(el, 'title'));
    if (named) return named;
    const labelled = attr(el, 'aria-labelledby');
    if (labelled && document.getElementById) {
      const node = document.getElementById(labelled);
      if (node && clean(node.textContent)) return clean(node.textContent);
    }
    const children = Array.from(el.children || []);
    const node = children.find(c => matches(c, 'h1,h2,h3,h4,h5,h6,legend,.heading,.title,.label,.filter-title,.category-title,.dropdown-trigger,.menu-label,summary'));
    if (node) return clean(node.textContent);
    if (matches(el, 'li,.dropdown,.navbar-item,.menu-item')) {
      const trigger = children.find(c => matches(c, 'a,button'));
      if (trigger) return clean(trigger.textContent || attr(trigger, 'aria-label'));
    }
    return '';
  };
  const links = [], seen = new Set();
  let examined = 0, rejected = 0, duplicates = 0;
  document.querySelectorAll(selector).forEach(anchor => {
    examined++;
    const url = allowed(attr(anchor, 'href'));
    const title = clean(anchor.textContent || attr(anchor, 'aria-label') || attr(anchor, 'title'));
    if (!url || !title) { rejected++; return; }
    const group = [closest(anchor, nav) ? '网站导航' : '页面分类'];
    const parents = [];
    for (let el = anchor.parentElement; el; el = el.parentElement) {
      if (matches(el, scope + ', .dropdown, .navbar-item, .menu-item, li, fieldset, details')) {
        const name = heading(el);
        if (name && name !== title && name.length <= 120) parents.unshift(name);
      }
    }
    parents.forEach(name => { if (!group.includes(name)) group.push(name); });
    const key = JSON.stringify([group, url]);
    if (seen.has(key)) { duplicates++; return; }
    seen.add(key);
    links.push({title, url, group});
  });
  return JSON.stringify({url: location.href, links, examined, rejected, duplicates});
})();
