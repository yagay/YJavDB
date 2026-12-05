(function () {
  'use strict';
  const allowed = raw => {
    try {
      const url = new URL(raw, location.href);
      return raw && !/^\s*#/.test(raw) && !url.username && !url.password && url.protocol === 'https:' &&
        (url.hostname === 'javdb.com' || url.hostname.endsWith('.javdb.com')) ? url.href : '';
    } catch (_) { return ''; }
  };
  const clean = value => String(value || '').replace(/\s+/g, ' ').trim();
  // Preserve actual group headings from the DOM rather than inventing levels.
  const groupSelector = '.filter-panel,.filter-group,.filter-section,.filters,.filter,.tag-list,.tag-group,.tag-category,.category-group,.category-section,fieldset,details,[data-category-group],[data-filter-group],.buttons.has-addons,.dropdown-content,.tabs.is-toggle,.sort-options,.sort,.sort-list,.ranking-tabs,.movie-list-filter,.movie-filter,.filter-buttons,.movie-list-header,.filter-box,.filter-options';
  const directHeading = el => {
    const named = clean(el?.getAttribute?.('aria-label') || el?.getAttribute?.('data-title') || el?.getAttribute?.('data-label'));
    if (named) return named;
    const children = Array.from(el?.children || []);
    const heading = children.find(child => child.matches?.('h1,h2,h3,h4,h5,h6,legend,summary,.title,.label,.heading,.group-title,.category-title,strong'));
    return clean(heading?.textContent).replace(/[:：]$/, '');
  };
  // Keep named structural ancestors; unnamed layout wrappers never create levels.
  const ancestorPath = (el, ownTitle) => {
    const path = [];
    for (let parent = el.parentElement; parent; parent = parent.parentElement) {
      if (!parent.matches?.(groupSelector)) continue;
      const title = directHeading(parent);
      if (title && title !== ownTitle && path[0] !== title) path.unshift(title);
    }
    const title = clean(ownTitle) || '筛选';
    if (path[path.length - 1] !== title) path.push(title);
    return path;
  };
  const groups = [], formGroups = [], signatures = new Set();
  let inForm = false;
  const currentPath = new URL(location.href).pathname;
  const isTagPage = /^\/tags\/?$/.test(currentPath);
  const isEntityPath = path => /^\/(?:actors|directors|makers|publishers|series|video_codes)(?:\/|$)/.test(path);
  const isFilterTarget = raw => {
    const url = allowed(raw);
    if (!url) return false;
    const dest = new URL(url);
    // A tag or category control must never navigate to an actor or maker.
    if (isEntityPath(dest.pathname) || /\/(?:login|sign_in|logout)(?:\/|$)/.test(dest.pathname)) return false;
    return !isTagPage || /^\/tags\/?$/.test(dest.pathname);
  };
  const active = node => !!(
    node.classList?.contains('active') ||
    node.classList?.contains('is-active') ||
    node.classList?.contains('selected') ||
    node.classList?.contains('is-selected') ||
    node.getAttribute?.('aria-pressed') === 'true' ||
    node.getAttribute?.('aria-current') === 'page' ||
    node.getAttribute?.('aria-selected') === 'true' ||
    node.closest?.('li.is-active, li.selected, li.active, li.is-selected')
  );
  const add = (title, list, path = [clean(title) || '筛选'], kind = 'LINK', field = '') => {
    const links = [], seen = new Set();
    list.forEach(item => {
      const url = allowed(item.url);
      const name = clean(item.title);
      const identity = JSON.stringify([name, url]);
      if (!url || !name || seen.has(identity) || !isFilterTarget(url)) return;
      seen.add(identity);
      links.push({title:name, url, selected:!!item.selected, disabled:!!item.disabled, kind, id:JSON.stringify([path,field,item.value ?? name])});
    });
    if (!links.length) return;
    const signature = JSON.stringify([field || clean(title), kind, path, links.map(item => item.url).sort()]);
    if (signatures.has(signature)) return;
    signatures.add(signature);
    const group = {title:clean(title) || '筛选', id:JSON.stringify([kind,field || clean(title),path]), path, kind, role:kind === 'SORT' ? 'SORT' : 'FILTER', links};
    groups.push(group);
    if (inForm) formGroups.push(group);
  };
  const anchors = root => {
    const nodes = new Set(root.querySelectorAll('a[href]'));
    // A site's current choice may be a selected button or anchor without a URL.
    root.querySelectorAll?.('button.is-selected, a.is-selected:not([href]), [aria-pressed="true"], [aria-selected="true"]').forEach(node => nodes.add(node));
    return Array.from(nodes).map(a => {
      const selected = active(a);
      const raw = a.getAttribute('href');
      const target = allowed(raw);
      return {
        title: a.textContent || a.title || a.getAttribute('aria-label'),
        url: target || (selected ? location.href : ''),
        selected, disabled: !target || !!a.disabled || a.getAttribute('aria-disabled') === 'true' || !!a.classList?.contains('is-disabled'),
        owner: a.closest?.(groupSelector)
      };
    });
  };
  const containers = [
    '.filter-panel', '.filter-group', '.filter-section', '.filters', '.filter',
    '.tag-list', '.sort-options', '.sort', '.ranking-tabs',
    '.movie-list-filter', '.movie-filter', '.filter-buttons', '.sort-list',
    '.movie-list-header', '.filter-box', '.filter-options',
    '.buttons.has-addons', '.dropdown-content', '.tabs.is-toggle',
    '.tag-group', '.category-group', '.category-section', 'fieldset', 'details', '[data-category-group]', '[data-filter-group]'
  ].join(',');
  let anonymous = 0;
  document.querySelectorAll(containers).forEach(el => {
    if (el.closest('.movie-list .item, .movie-box, .video-item, header, nav, .navbar, footer')) return;
    const heading = directHeading(el);
    // An ancestor must not duplicate links that belong to a nested group.
    const local = anchors(el).filter(item => (!item.owner || item.owner === el ||
      !el.contains?.(item.owner)) && !/^(?:large cover|small cover|大封面|小封面|大圖|小圖)$/i.test(clean(item.title)));
    const sort = el.matches?.('.sort-options,.sort,.sort-list') || /^(?:sort|order|排序)$/i.test(heading) ||
      local.some(item => /^(?:sorted by|sort by)|排序$/i.test(clean(item.title)));
    const rank = el.matches?.('.ranking-tabs') && /^\/rankings(?:\/|$)/.test(currentPath);
    if (!local.some(item => item.url && isFilterTarget(item.url))) return;
    // Unlabelled sibling groups remain separate. Never fold different controls
    // into a single synthetic group solely because the website omitted headings.
    const title = heading || (sort ? '排序' : '筛选 ' + (++anonymous));
    add(title, local, ancestorPath(el, title), sort ? 'SORT' : rank ? 'SINGLE' : 'LINK');
  });
  // Desktop JavDB filters may be GET forms with <select>/<option> or radio inputs.
  // Derive URLs from the form's actual action and field names; never guess an API.
  inForm = true;
  document.querySelectorAll('form').forEach(form => {
    const method = String(form.getAttribute('method') || 'get').toLowerCase();
    if (method !== 'get') return;
    const formUrl = allowed(form.getAttribute('action') || location.href);
    if (!formUrl) return;
    const defaults = new URL(formUrl);
    const here = new URL(location.href);
    if (defaults.pathname === here.pathname && defaults.hostname === here.hostname) {
      here.searchParams.forEach((value, key) => {
        if (!defaults.searchParams.has(key)) defaults.searchParams.append(key, value);
      });
    }
    const fields = Array.from(form.querySelectorAll('select[name], input[name]'));
    // Keep repeated parameters from the current URL; a form field replaces only its own name.
    if (defaults.pathname === here.pathname && defaults.hostname === here.hostname) {
      const keys = new Set();
      here.searchParams.forEach((_, key) => keys.add(key));
      keys.forEach(key => {
        if (!new URL(formUrl).searchParams.has(key)) {
          defaults.searchParams.delete(key);
          here.searchParams.getAll(key).forEach(value => defaults.searchParams.append(key, value));
        }
      });
    }
    fields.filter(field => !field.disabled && field.name && field.type === 'hidden').forEach(field => {
      if (!defaults.searchParams.has(field.name)) defaults.searchParams.append(field.name, field.value || '');
    });
    fields.forEach(field => {
      if (!field.name || field.disabled) return;
      if (field.tagName === 'SELECT') {
        const select = field;
        const options = Array.from(select.options || []).filter(option => !option.disabled);
        const list = options.map(option => {
          const url = new URL(defaults.href);
          if (option.value) url.searchParams.set(select.name, option.value);
          else url.searchParams.delete(select.name);
          return {
            title: option.textContent,
            url: url.href, value:option.value,
            selected: option.selected
          };
        });
        const title = clean(select.getAttribute('aria-label') ||
          select.closest('.field')?.querySelector('label')?.textContent || select.name);
        const grouped = new Map();
        options.forEach((option, index) => {
          const parent = option.parentElement;
          const label = parent?.tagName === 'OPTGROUP' ? clean(parent.label || parent.getAttribute?.('label')) : '';
          if (!grouped.has(label)) grouped.set(label, []);
          grouped.get(label).push(list[index]);
        });
        if (list.length > 1) grouped.forEach((entries, label) => {
          const path = ancestorPath(select, title);
          if (label) path.push(label);
          add(label || title, entries, path, /sort|order|排序/i.test(select.name+' '+title) ? 'SORT' : 'SINGLE', select.name);
        });
      } else if (field.type === 'checkbox') {
        const boxes = fields.filter(candidate => !candidate.disabled && candidate.type === 'checkbox' && candidate.name === field.name);
        if (boxes[0] !== field) return;
        add(field.name, boxes.map(box => {
          const url = new URL(defaults.href);
          url.searchParams.delete(box.name);
          boxes.filter(other => other === box ? !box.checked : other.checked)
            .forEach(other => url.searchParams.append(other.name, other.value || 'on'));
          return {title:box.closest?.('label')?.textContent || box.labels?.[0]?.textContent || box.value,
            url:url.href, value:box.value, selected:box.checked};
        }), ancestorPath(field, field.name), 'MULTIPLE', field.name);
      } else if (field.type === 'radio') {
        const radios = fields.filter(candidate => !candidate.disabled && candidate.type === 'radio' && candidate.name === field.name);
        if (radios[0] !== field) return;
        add(field.name, radios.map(radio => {
          const url = new URL(defaults.href);
          url.searchParams.set(radio.name, radio.value);
          return {
            title: radio.closest('label')?.textContent || radio.labels?.[0]?.textContent || radio.value,
            url: url.href,
            selected: radio.checked, value:radio.value
          };
        }), ancestorPath(field, field.name), /sort|order|排序/i.test(field.name) ? 'SORT' : 'SINGLE', field.name);
      }
    });
  });
  inForm = false;
  // JavDB's /tags page is built from dt.tag-category groups. Items may be
  // clickable labels rather than <a>, and selected items expose a delete
  // button whose onclick URL removes exactly that selection.
  if (/^\/tags\/?$/.test(new URL(location.href).pathname)) {
    const tagGroups = [];
    const current = new URL(location.href);
    const onclickUrl = node => {
      const js = node?.getAttribute?.('onclick') || '';
      const match = js.match(/(?:window\.)?location(?:\.href)?\s*=\s*['"]([^'"]+)['"]/);
      return match ? allowed(match[1]) : '';
    };
    const allGroups = Array.from(new Set([
      ...document.querySelectorAll('dt.tag-category'),
      ...document.querySelectorAll('[data-cid].tag-category, .tag-category[data-cid]')
    ]));
    allGroups.forEach(group => {
      const title = clean(group.querySelector('strong')?.textContent || group.getAttribute('data-cid') || '标签')
        .replace(/[:：]$/, '');
      if (group.getAttribute('data-cid') === 'custom' || title === '收藏') return;
      const options = [], seen = new Set();
      const addOption = (label, targetUrl, selected) => {
        label = clean(label);
        if (!label || !targetUrl || !isFilterTarget(targetUrl)) return;
        const key = JSON.stringify([label, targetUrl]);
        if (seen.has(key)) return;
        seen.add(key);
        options.push({title:label, url:targetUrl, selected, kind:'MULTIPLE', id:JSON.stringify([group.getAttribute('data-cid'),label])});
      };
      // Use the site's own URLs for toggling; do not infer category numbers.
      const nodes = new Set();
      const addNodes = root => root?.querySelectorAll?.('a[href], a[onclick], div.tag, span.tag, button[onclick], [data-href], [data-url]').forEach(node => nodes.add(node));
      addNodes(group);
      // Definition lists can place the options in one or several adjacent dd elements.
      for (let sibling = group.nextElementSibling; sibling && sibling.tagName === 'DD'; sibling = sibling.nextElementSibling) addNodes(sibling);
      nodes.forEach(node => {
        const label = clean(node.textContent || node.getAttribute('title'))
          .replace(/[×✕✖]\s*$/, '');
        const deleteButton = node.querySelector('button.delete');
        const selected = !!deleteButton || node.classList?.contains('is-info');
        const target = selected
          ? onclickUrl(deleteButton) || onclickUrl(node) || allowed(node.getAttribute('href'))
          : allowed(node.getAttribute('href')) || allowed(node.getAttribute('data-href')) ||
            allowed(node.getAttribute('data-url')) || onclickUrl(node);
        if (target) addOption(label, target, selected);
      });
      if (options.length) tagGroups.push({title, id:'tag:'+String(group.getAttribute('data-cid') || title),
        path:ancestorPath(group, title), role:'FILTER', kind:'MULTIPLE', links:options});
    });
    // On /tags, never fall back to generic site navigation: generic links may
    // point to /actors despite being presented alongside Censored filters.
    const unique = new Map();
    tagGroups.concat(formGroups, groups.filter(group => group.role === 'SORT')).forEach(group => {
      const key = group.id || JSON.stringify([group.title, group.kind]);
      if (!unique.has(key)) unique.set(key, group);
      else {
        const existing = unique.get(key);
        const merged = new Map(existing.links.map(link => [link.id || link.title, link]));
        group.links.forEach(link => merged.set(link.id || link.title, link));
        existing.links = Array.from(merged.values());
      }
    });
    return JSON.stringify({url:location.href, groups:Array.from(unique.values())});
  }
  // Site navigation belongs to extract_navigation.js, not filter controls.
  return JSON.stringify({url:location.href, groups:groups});
})();