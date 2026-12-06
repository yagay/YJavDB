(function () {
  'use strict';
  const found = new Map();
  const dateSelector = 'time, .date, .time, .magnet-date, .torrent-date, .upload-date, .created-at, [data-date], [data-upload-date]';
  function dateOf(row) {
    const values = Array.from(row?.querySelectorAll?.(dateSelector) || []).flatMap(node =>
      [node.getAttribute?.('datetime'), node.getAttribute?.('data-date'), node.getAttribute?.('data-upload-date'), node.innerText || node.textContent]);
    for (const raw of values) {
      const m = String(raw || '').trim().match(/^(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})(?:日)?(?:$|[T\s])/);
      if (m) return m[1]+'-'+m[2].padStart(2,'0')+'-'+m[3].padStart(2,'0');
    }
    return '';
  }
  function add(uri, label, size, date) {
    if (!uri || typeof uri !== 'string' || !/^magnet:\?/i.test(uri.trim()) || !/[?&]xt=urn:btih:/i.test(uri)) return;
    const normalized = uri.trim();
    const item = {uri:normalized,label:String(label || '磁力链接').trim().slice(0,240),
      size:String(size || '').trim().slice(0,80),date:date || ''};
    const previous = found.get(normalized);
    const marked = value => /(?:^|[^A-Z0-9])LTX[0-9]*(?![A-Z0-9])/i.test(String(value || '').normalize('NFKC'));
    if (!previous) found.set(normalized,item);
    else if (marked(item.label) && !marked(previous.label)) {
      item.size ||= previous.size; item.date ||= previous.date; found.set(normalized,item);
    } else {
      previous.size ||= item.size; previous.date ||= item.date;
    }
  }
  document.querySelectorAll('a[href], [data-magnet], [data-magnet-url], [data-clipboard-text]').forEach(el => {
    const uri = ['href', 'data-magnet', 'data-magnet-url', 'data-clipboard-text'].map(key => el.getAttribute(key))
      .find(value => /^magnet:\?/i.test(String(value || '').trim()));
    if (!uri) return;
    const row = el.closest('tr, .item, .panel-block, li, article') || el.closest('.magnet-name') || el.parentElement;
    const info = (row && row.innerText || el.innerText || '').replace(/\s+/g, ' ').slice(0, 300);
    const size = (info.match(/\b\d+(?:\.\d+)?\s*(?:TiB|GiB|MiB|KiB|TB|GB|MB|KB)\b/i) || [])[0] || '';
    const identity = raw => (String(raw || '').match(/[?&]xt=urn:btih:([a-z0-9]+)(?:&|$)/i)?.[1] || '').toLowerCase();
    const mixed = row && Array.from(row.querySelectorAll?.('a[href], [data-clipboard-text], [data-magnet], [data-magnet-url]') || [])
      .some(node => ['href', 'data-clipboard-text', 'data-magnet','data-magnet-url'].some(key => {
        const value = String(node.getAttribute(key) || '').trim();
        return /^ed2k:/i.test(value) || (/^magnet:\?/i.test(value) && identity(value) !== identity(uri));
      }));
    const own = el.getAttribute('data-filename') || el.getAttribute('data-torrent-name') || el.getAttribute('title') || el.innerText;
    const explicit = row?.querySelector?.('.torrent-name,.torrent-title,.magnet-name,.file-name,.filename')?.innerText;
    add(uri, (mixed ? own : explicit || own || info) || '磁力链接', size, mixed ? '' : dateOf(row));
  });
  return JSON.stringify(Array.from(found.values()).slice(0, 300));
})();
