(function () {
  'use strict';
  const here = new URL(location.href);
  const clip = value => String(value || '').replace(/\s+/g,' ').trim().slice(0,100);
  const cleanName = value => clip(value).replace(/[^a-zA-Z0-9_:-]/g,'');
  const safeRoute = path => {
    const parts = String(path || '/').split('/').filter(Boolean);
    return parts.length ? '/' + cleanName(parts[0]) + (parts.length > 1 ? '/…' : '') : '/';
  };
  const safeTarget = raw => {
    if (!raw || /^\s*(?:#|javascript:)/i.test(raw)) return null;
    try {
      const url = new URL(raw,here.href);
      if (url.origin !== here.origin || url.username || url.password) return {external:true};
      return {route:safeRoute(url.pathname),queryKeys:Array.from(new Set(Array.from(url.searchParams.keys()).map(cleanName).filter(Boolean)))};
    } catch (_) { return null; }
  };
  const privateArea = 'form,input,textarea,[contenteditable],.user-menu,.account-menu,.profile,.avatar,[data-user-id],.movie-list,.movie-box,.video-item,article,.comment,footer';
  const route = safeRoute(here.pathname);
  if (/^\/(?:login|sign_in|sign-up|register|users|account|profile|settings|v|video|videos)(?:\/|$)/i.test(here.pathname))
    return JSON.stringify({schema:1,route,excluded:true,controls:[]});
  const controls = [];
  const groupIds = new Map();
  const candidates = document.querySelectorAll('nav a,header a,.navbar a,.tabs a,.filter a,.filters a,.filter-panel a,.filter-buttons a,.movie-list-filter a,.sort a,.sort-options a,.buttons a,a.button,button,[role="button"],[role="tab"],[role="menuitem"],select,summary,[data-href],[data-url]');
  const groupSelector = 'nav,header,.navbar,.tabs,[role="tablist"],.filter,.filters,.filter-panel,.filter-buttons,.movie-list-filter,.sort,.sort-options,.buttons,[role="menu"],fieldset,details';
  for (const node of candidates) {
    if (node.closest(privateArea)) continue;
    const raw = node.getAttribute('href') || node.getAttribute('data-href') || node.getAttribute('data-url');
    if (raw && /(?:login|logout|sign[_-]?in|account|profile|users|password|token|session|auth)/i.test(raw)) continue;
    const group = node.closest(groupSelector);
    if (!groupIds.has(group)) groupIds.set(group,groupIds.size+1);
    const classes = Array.from(node.classList || []).map(cleanName).filter(Boolean).slice(0,16);
    const groupClasses = Array.from(group?.classList || []).map(cleanName).filter(Boolean).slice(0,16);
    const target = safeTarget(raw);
    controls.push({
      order:controls.length,
      group:groupIds.get(group),
      groupTag:cleanName(group?.tagName),
      groupClasses,
      tag:cleanName(node.tagName),
      role:cleanName(node.getAttribute('role')),
      classes,
      selected:node.matches('.active,.is-active,.selected,.is-selected,[aria-selected="true"],[aria-current="page"],[aria-pressed="true"]'),
      disabled:node.matches(':disabled,[aria-disabled="true"]'),
      action:target?'link':node.hasAttribute('onclick')?'onclick':node.tagName==='SELECT'?'select':'other',
      target,
      optionCount:node.tagName==='SELECT'?node.options.length:undefined
    });
  }
  return JSON.stringify({schema:1,route,queryKeys:Array.from(new Set(Array.from(here.searchParams.keys()).map(cleanName).filter(Boolean))),candidateCount:candidates.length,groupCount:groupIds.size,controls});
})();