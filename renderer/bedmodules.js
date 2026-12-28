// The Bedrock preset and module cards, used by the Mods page and by the menu over the game.
window.bedModules = ({ presets, modules, filter, change, setKey, pickingKey }) => {
  const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
  let drawn = '', now = null, picking = '';
  const CODES = { ArrowUp: 'Up', ArrowDown: 'Down', ArrowLeft: 'Left', ArrowRight: 'Right', Minus: '-', Equal: '=', BracketLeft: '[', BracketRight: ']', Backslash: '\\', Semicolon: ';', Quote: "'", Comma: ',', Period: '.', Slash: '/', Backquote: '`' };
  const keyBox = (id, name, key) => `<button class="bed-key${picking === id ? ' picking' : ''}${key ? ' set' : ''}" data-bedkey="${esc(id)}" aria-label="Key for ${esc(name)}${key ? `: ${esc(key)}` : ''}">${picking === id ? 'Press a key…' : esc(key || 'Set key')}</button>`;
  function draw(b, force) {
    now = b;
    filter.hidden = !b;
    const q = filter.value.trim().toLowerCase(), groups = {}, c = b?.custom;
    for (const m of c?.modules || []) if (!q || `${m.name} ${m.text} ${m.group}`.toLowerCase().includes(q)) (groups[m.group] ||= []).push(m);
    const top = c ? `<div class="bed-menukey"><span>Opens this menu in the game</span>${keyBox('open', 'the mod menu', c.menuKey)}<small>Click a key box, then press the keys. <kbd>⌫</kbd> clears it, <kbd>esc</kbd> cancels.</small></div><div class="module-group"><h3>Graphics</h3><div class="module-grid">${c.presets.map((p) => `
      <button class="module-card ${p.id === c.preset ? 'on' : ''}" data-bedmod="preset" data-to="${esc(p.id)}" aria-pressed="${p.id === c.preset}"><div class="mt"><b>${esc(p.name)}</b><small>${esc(p.text)}</small></div><span class="bed-dot">${p.id === c.preset ? '✓' : ''}</span></button>`).join('')}</div></div>` : '';
    const cards = Object.keys(groups).map((g) => `<div class="module-group"><h3>${esc(g)} <span class="count">${groups[g].filter((m) => m.value).length}/${groups[g].length}</span></h3><div class="module-grid">${groups[g].map((m) => {
      const text = `<div class="mt"><b>${esc(m.name)}</b><small>${esc(m.text)}</small></div>`;
      return `<div class="bed-mod">${m.options
        ? `<label class="module-card ${m.value ? 'on' : ''}">${text}<select class="select" data-bedpick="${esc(m.id)}" aria-label="${esc(m.name)}"><option value="">Off</option>${m.options.map((o) => `<option value="${esc(o.id)}"${o.id === m.value ? ' selected' : ''}>${esc(o.name)}</option>`).join('')}</select></label>`
        : `<button class="module-card ${m.value ? 'on' : ''}" data-bedmod="${esc(m.id)}" aria-pressed="${Boolean(m.value)}">${text}<span class="switch ${m.value ? 'on' : ''}"></span></button>`}${keyBox(m.id, m.name, m.key)}</div>`;
    }).join('')}</div></div>`).join('') || (c ? '<p class="muted">No modules match.</p>' : '');
    if (top + cards === drawn && !force) return;
    drawn = top + cards;
    const at = document.activeElement?.dataset || {}, focus = at.bedkey ? `[data-bedkey="${at.bedkey}"]` : at.bedpick ? `[data-bedpick="${at.bedpick}"]` : at.bedmod ? `[data-bedmod="${at.bedmod}"]${at.to ? `[data-to="${at.to}"]` : ''}` : '';
    presets.innerHTML = top;
    modules.innerHTML = cards;
    if (focus) document.querySelector(focus)?.focus();
  }
  function pick(id) { if (picking === id) return; picking = id; pickingKey(Boolean(id)); draw(now); }
  for (const part of [presets, modules]) part.addEventListener('click', (e) => { const k = e.target.closest('[data-bedkey]'); if (k) pick(picking === k.dataset.bedkey ? '' : k.dataset.bedkey); else if (picking) pick(''); });
  addEventListener('blur', () => pick(''));
  addEventListener('keydown', (e) => {
    if (!picking) return;
    e.preventDefault(); e.stopImmediatePropagation();
    if (e.repeat || /^(Meta|Control|Alt|Shift|CapsLock|Fn)/.test(e.key)) return; // waiting for the rest
    if (e.key === 'Escape') return pick('');
    const plain = !e.metaKey && !e.ctrlKey && !e.altKey && !e.shiftKey, id = picking;
    const code = CODES[e.code] || e.code.replace(/^(Key|Digit)/, '');
    const key = plain && (e.key === 'Backspace' || e.key === 'Delete') ? '' : [e.metaKey && 'CommandOrControl', e.ctrlKey && 'Control', e.altKey && 'Alt', e.shiftKey && 'Shift', code].filter(Boolean).join('+');
    picking = '';
    draw(now);
    setKey(id, key);
  }, true);
  filter.addEventListener('input', () => draw(now));
  presets.addEventListener('click', (e) => { const c = e.target.closest('[data-bedmod]'); if (c) change('preset', c.dataset.to); });
  modules.addEventListener('click', (e) => { const c = e.target.closest('[data-bedmod]'); if (c) change(c.dataset.bedmod, !now.custom.modules.find((m) => m.id === c.dataset.bedmod).value); });
  modules.addEventListener('change', (e) => { const s = e.target.closest('[data-bedpick]'); if (s) change(s.dataset.bedpick, s.value || false); });
  return { draw };
};
