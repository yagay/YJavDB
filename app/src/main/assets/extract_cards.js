(function () {
  'use strict';
  const sameSite = raw => {
    try {
      const u = new URL(raw, location.href);
      return u.protocol === 'https:' && (u.hostname === 'javdb.com' || u.hostname.endsWith('.javdb.com')) ? u.href : '';
    } catch (_) { return ''; }
  };
  const absoluteImage = raw => {
    try {
      if (!raw || /^(data:|blob:|javascript:|about:)/i.test(raw)) return '';
      const u = new URL(raw, location.href);
      return u.protocol === 'https:' ? u.href : '';
    } catch (_) { return ''; }
  };
  const firstSrcset = raw => (raw || '').split(',').map(s => s.trim().split(/\s+/)[0]).find(Boolean) || '';
  const pickImage = card => {
    const img = (card.querySelector('.cover img, .cover-image img, img') || card.querySelector('.cover-image'));
    if (!img) return '';
    const candidates = [
      img.getAttribute('data-original'), img.getAttribute('data-src'),
      img.getAttribute('data-lazy-src'), img.getAttribute('data-url'),
      firstSrcset(img.getAttribute('data-srcset')),
      firstSrcset(img.getAttribute('srcset')),
      img.currentSrc,
      img.getAttribute('src'),
      card.querySelector('source[srcset]')?.getAttribute('srcset') &&
        firstSrcset(card.querySelector('source[srcset]').getAttribute('srcset'))
    ];
    return candidates.map(absoluteImage).find(Boolean) || '';
  };
  // A page may contain several independent lists. Recommendations must never
  // be mixed with the primary, filterable results.
  const rootSelector = '.movie-list, #videos, .movies, .video-list, .video-grid, .grid-list';
  const cardSelector = '.movie-list a.box.item, .movie-list .item, .movie-list a[href*="/v/"], .is-user-page .movie-list .item, #videos a[href*="/v/"], #videos .item, .movies .item, .video-list a[href*="/v/"], .video-grid a[href*="/v/"], a.movie-box, .video-item, .grid-item a[href*="/v/"], .box.item[href*="/v/"]';
  const headingSelector = 'h1,h2,h3,h4,h5,h6,.section-title,.list-title,.heading,.title,[role="heading"]';
  const recommendationLabel = /(?:每[週周](?:精選|精选|推[薦荐])|本[週周](?:精選|精选|推[薦荐])|(?:每[週周]|本[週周]).{0,12}推[薦荐]|推[薦荐](?:影片|列表)|猜你喜[歡欢]|相關推[薦荐]|相关推荐|weekly\s*(?:pick|recommend|featured|selection)|recommend(?:ed|ation|ations)?|related\s*(?:items|videos)|suggested)/i;
  const recommendationMarker = /(?:^|[\s_-])(?:weekly|recommend(?:ed|ation|ations)?|related|suggested|carousel|swiper|featured)(?:$|[\s_-])/i;
  const mainLabel = /^(?:全部(?:影片|作品)?|所有(?:影片|作品)?|最新(?:影片|作品)?|搜尋結果|搜索结果|all(?:\s+(?:items|videos|movies))?|search\s+results|latest(?:\s+(?:items|videos|movies))?)$/i;
  const clean = text => String(text || '').replace(/\s+/g,' ').trim().replace(/[:：]$/, '');
  const marker = el => [el?.getAttribute?.('id'), el?.getAttribute?.('class'),
    el?.getAttribute?.('data-section'), el?.getAttribute?.('aria-label')].filter(Boolean).join(' ');
  const heading = el => {
    if (!el) return '';
    if (el.matches?.(headingSelector)) return clean(el.textContent);
    const child = Array.from(el.children || []).find(n => n.matches?.(headingSelector));
    return clean(child?.textContent);
  };
  const hidden = el => {
    for (let node = el; node && node !== document.body; node = node.parentElement) {
      if (node.hidden || node.getAttribute?.('aria-hidden') === 'true' ||
          node.classList?.contains('is-hidden')) return true;
    }
    return false;
  };
  const recommendation = el => {
    for (let node = el; node && node !== document.body; node = node.parentElement) {
      if (recommendationMarker.test(marker(node))) return true;
    }
    return false;
  };
  // Associate a heading with the list itself or its immediately preceding
  // sibling. Do not read a broad ancestor's text (it may contain both lists).
  const sectionLabel = root => {
    if (!root) return '';
    let node = root;
    for (let level = 0; node && level < 3; level++, node = node.parentElement) {
      const parent = node.parentElement;
      // A shared wrapper can contain both recommendations and primary results.
      // Its heading must not be applied to each child list.
      if (level > 0 && node.querySelectorAll?.(rootSelector)?.length > 1) break;
      const label = clean(node.getAttribute?.('aria-label')) || heading(node);
      if (label) return label;
      const prior = node.previousElementSibling;
      // A preceding section containing its own list is not this list's heading.
      const preceding = prior && !prior.matches?.(rootSelector) && !prior.querySelector?.(rootSelector)
        ? heading(prior) : '';
      if (preceding) return preceding;
      if (!parent || parent === document.body) break;
    }
    return '';
  };
  const groups = new Map();
  const newGroup = root => {
    const label = sectionLabel(root);
    return {root, label, recommendation: recommendation(root) || recommendationLabel.test(label),
      primary: mainLabel.test(label), cards: [], seen: new Set()};
  };
  const groupFor = root => {
    if (!groups.has(root)) groups.set(root,newGroup(root));
    return groups.get(root);
  };
  // Register empty primary containers too; a zero-result filter should never
  // fall back to the recommendation list.
  document.querySelectorAll(rootSelector).forEach(root => {
    if (root.matches?.(rootSelector) && !hidden(root)) groupFor(root);
  });
  const cards = document.querySelectorAll(cardSelector);
  let hiddenCards = 0;
  let recommendationCards = 0;
  cards.forEach(card => {
    const anchor = card.matches('a[href]') ? card : card.querySelector('a[href*="/v/"], a[href]');
    const url = anchor ? sameSite(anchor.getAttribute('href')) : '';
    if (!url || !/\/(?:v|videos|video)\//i.test(url)) return;
    if (hidden(card)) { hiddenCards++; return; }
    const root = card.closest?.(rootSelector) || null;
    const group = groupFor(root);
    if (group.recommendation || recommendation(card)) { recommendationCards++; return; }
    if (group.seen.has(url)) return;
    group.seen.add(url);
    const img = card.querySelector('.cover img, .cover-image img, img');
    const title = (card.querySelector('.video-title, .title, .movie-title, .uid')?.textContent ||
      anchor.getAttribute('title') || img?.getAttribute('alt') || card.textContent || '')
      .replace(/\s+/g, ' ').trim();
    const code = (card.querySelector('.video-title strong, .uid')?.textContent ||
      title.match(/\b[A-Z]{2,8}[- ]?\d{2,7}\b/i)?.[0] || '').trim();
    // Only read explicit metadata already present inside one unambiguous
    // catalogue card. Never infer resources from its title or another card.
    const resourceAttributes = ['href','data-magnet','data-magnet-url','data-clipboard-text'];
    const localLinks = Array.from(card.querySelectorAll?.('a[href]') || []);
    const owners = new Set([url]);
    localLinks.forEach(link => {
      const candidate = sameSite(link.getAttribute('href'));
      if (candidate && /\/(?:v|videos|video)\//i.test(candidate)) owners.add(candidate);
    });
    const resources = [];
    if (owners.size === 1) {
      Array.from(card.querySelectorAll?.('[href], [data-magnet], [data-magnet-url], [data-clipboard-text]') || []).forEach(node => {
        if (resources.length >= 30 || hidden(node)) return;
        const uri = resourceAttributes.map(k => String(node.getAttribute(k) || '').trim())
          .find(v => /^magnet:\?/i.test(v) && /[?&]xt=urn:btih:/i.test(v));
        if (!uri || uri.length > 16384) return;
        const label = String(node.getAttribute('data-filename') || node.getAttribute('data-torrent-name') ||
          node.getAttribute('title') || node.innerText || node.textContent || '').trim().slice(0,240);
        resources.push({uri,label});
      });
    }
    group.cards.push({
      url, title: title.slice(0, 220), code: code.slice(0, 32),
      cover: pickImage(card), resources
    });
  });
  const here = new URL(location.href);
  const isHome = /^\/(?:censored|uncensored|western|fc2|anime)?\/?$/i.test(here.pathname);
  const eligible = Array.from(groups.values()).filter(group => !group.recommendation);
  // Nested wrappers are not independent lists when an inner list owns the cards.
  const independent = eligible.filter(group => !group.root || group.cards.length ||
    !eligible.some(other => other !== group && other.root && group.root.contains?.(other.root)));
  const primary = independent.filter(group => group.primary);
  const structured = independent.filter(group => group.root);
  const populated = independent.filter(group => group.cards.length);
  let selected = [];
  let source = 0; // 0 = no recognized primary results, 1 = explicit main heading,
                  // 2 = structured home list, 3 = generic result-list fallback.
  if (primary.length) { selected = primary; source = 1; }
  else if (isHome && structured.length) {
    // The site's recommendation block precedes the actual results. If both
    // lists are unlabelled, prefer the final structured list rather than mixing.
    const pagination = document.querySelector('.pagination, nav[aria-label="Pagination"], .pager');
    const preceding = pagination ? structured.filter(group =>
      (group.root.compareDocumentPosition?.(pagination) & 4) !== 0) : [];
    const candidates = preceding.length ? preceding : structured;
    selected = [candidates[candidates.length - 1]]; source = 2;
  } else if (populated.length) { selected = populated; source = 3; }
  const items = [], seen = new Set();
  selected.forEach(group => group.cards.forEach(item => {
    if (!seen.has(item.url)) { seen.add(item.url); items.push(item); }
  }));
  const next = document.querySelector('a[rel="next"], .pagination .next a[href], .pagination-next[href], .pagination-list a[aria-label="Next"]');
  const isMoviePage = /\/(?:v|videos|video)\//i.test(location.pathname || '');
  const blocked = /(?:captcha|cloudflare|verify|just a moment|驗證|验证|存取被拒|access denied)/i.test(
    String(document.title || '') + ' ' + String(document.body?.innerText || '').slice(0, 300)
  );
  return JSON.stringify({
    url: location.href, title: document.title.slice(0, 200),
    items, nextUrl: next ? sameSite(next.getAttribute('href')) : '',
    scanned: cards.length, listSource:source, listSections:groups.size, selectedSections:selected.length,
    recommendationCards, hiddenCards, missingCovers: items.filter(it => !it.cover).length,
    blocked, isMoviePage
  });
})();