const api = window.companion;
const $ = (id) => document.getElementById(id);
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

let profiles = [];
let versionData = null; // { latest, versions }
let versionFilter = 'release';
let versionLimit = 120;
let gameStatus = { running: [], preparing: [] };
const progress = {}; // profileId -> { phase, downloaded }
let account = { active: null, accounts: [] };
let status = null; // spotify status
let state = null; // spotify state
let editing = null; // profile id open in the drawer

// ---------- helpers ----------
function hydrateIcons(root = document) {
  root.querySelectorAll('[data-icon]').forEach((el) => {
    // A placeholder with an id is looked up later (e.g. the volume icon): fill it, keep the element.
    if (el.id) { el.innerHTML = ICONS[el.dataset.icon] || ''; el.removeAttribute('data-icon'); }
    else el.outerHTML = ICONS[el.dataset.icon] || '';
  });
}
let toastTimer;
function toast(msg, isError = false) {
  const t = $('toast');
  t.textContent = msg;
  t.classList.toggle('error', isError);
  t.classList.add('show');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.remove('show'), isError ? 5000 : 2800);
}
const fmtTime = (ms) => {
  const s = Math.max(0, Math.floor(ms / 1000));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
};
const fmtPlay = (sec) => {
  if (!sec) return 'Never played';
  const h = Math.floor(sec / 3600);
  const m = Math.floor((sec % 3600) / 60);
  return h ? `${h}h ${m}m` : `${m}m`;
};
const fmtAgo = (ts) => {
  if (!ts) return '';
  const d = (Date.now() - ts) / 1000;
  if (d < 60) return 'just now';
  if (d < 3600) return `${Math.floor(d / 60)}m ago`;
  if (d < 86400) return `${Math.floor(d / 3600)}h ago`;
  return `${Math.floor(d / 86400)}d ago`;
};
const fmtMB = (b) => (b > 1e9 ? `${(b / 1e9).toFixed(2)} GB` : `${(b / 1e6).toFixed(1)} MB`);
const LOADER_LABEL = { vanilla: 'Vanilla', fabric: 'Fabric', forge: 'Forge' };
const TYPE_LABEL = { release: 'Release', snapshot: 'Snapshot', old_beta: 'Beta', old_alpha: 'Alpha' };

// Java requirement, known once a version is installed (read from its version JSON).
function javaBadge(mc) {
  const j = versionData?.versions.find((x) => x.id === mc)?.java;
  if (!j) return '';
  const major = j.major;
  const native = j.arch === 'arm64';
  return `<span class="badge java" title="${native ? 'Runs natively on Apple Silicon' : 'Runs on x64 Java via Rosetta'}">Java ${major}${native ? '' : ' · x64'}</span>`;
}

// ---------- navigation ----------
document.querySelectorAll('.nav-item').forEach((btn) => btn.addEventListener('click', () => showView(btn.dataset.view)));
function showView(name) {
  document.querySelectorAll('.nav-item').forEach((b) => b.classList.toggle('active', b.dataset.view === name));
  document.querySelectorAll('.view').forEach((v) => v.classList.toggle('active', v.id === `view-${name}`));
  if (name === 'music') setMusicTab(musicTab);
  if (name === 'versions') renderVersions();
  if (name === 'settings') renderSettings();
  if (name === 'mods') renderModsView();
  if (name === 'settings' || (edition === 'bedrock' && (name === 'play' || name === 'mods'))) renderBedrock();
  friendsVisible(name === 'friends');
}

// ---------- Java / Bedrock switch (shared by Play and Mods) ----------
let edition = 'java';
const SUBS = {
  playSub: { java: 'Your profiles. Any Minecraft version, vanilla or modded.', bedrock: 'Your Bedrock versions. Play with friends on phones, consoles and Windows.' },
  modsSub: { java: "Apsis modules, Modrinth mods and every jar in a profile's mods folder.", bedrock: 'Make Bedrock yours. Click a key box to set a key for a mod.' },
};
function setEdition(name) {
  edition = name === 'bedrock' ? 'bedrock' : 'java';
  localStorage.setItem('edition', edition);
  document.querySelectorAll('[data-edition]').forEach((b) => { const on = b.dataset.edition === edition; b.classList.toggle('active', on); b.setAttribute('aria-selected', on); });
  document.querySelectorAll('[data-for]').forEach((d) => { d.hidden = d.dataset.for !== edition; });
  for (const id of Object.keys(SUBS)) $(id).textContent = SUBS[id][edition];
  $('newProfile').hidden = $('modsLunar').hidden = edition !== 'java';
  $('bedSettings').hidden = edition !== 'bedrock';
  if (edition === 'bedrock') renderBedrock();
}
document.querySelectorAll('[data-edition]').forEach((b) => b.addEventListener('click', () => setEdition(b.dataset.edition)));

// ---------- Bedrock ----------
let bed = null; // main process state
let bedAll = false; // show every version, not just the first ones
const bedDrawn = {};
let bedLoading = false;

async function renderBedrock() {
  if (bedLoading) return;
  bedLoading = true;
  try {
    drawBedrock(await api.bedrock.state());
    if (bed.support.ok) drawBedrock(await api.bedrock.refresh());
  } catch (e) { toast(e.message, true); } finally { bedLoading = false; }
}

const bedBtn = (act, label, cls = '', off = false, val = '') => `<button class="btn ${cls}" data-bed="${act}" data-val="${esc(val)}"${off ? ' disabled' : ''}>${label}</button>`;
/** Redraws only what changed, and keeps the keyboard focus. */
function bedPut(id, html) {
  if (html === bedDrawn[id]) return;
  bedDrawn[id] = html;
  const el = $(id), at = el.contains(document.activeElement) ? document.activeElement.dataset : {};
  el.innerHTML = html;
  if (at.bed) el.querySelector(`[data-bed="${at.bed}"][data-val="${at.val || ''}"]`)?.focus();
}
const bedShare = (t) => (t?.total ? Math.min(1, t.done / t.total) : 0).toFixed(3);

function drawBedrock(b) {
  if (!b) return;
  bed = b;
  drawBedMods();
  drawBedPlay(b);
  drawBedSetup(b);
}

// Play page: the same cards and rows as the Java profiles.
function bedLaunch(b, v) {
  const t = b.task, busy = Boolean(t);
  if (b.game?.version === v.version) return bedBtn('stop', `${ICONS.stop}<span>Running · Stop</span>`, 'launch-btn running');
  if (t?.version === v.version) return t.kind === 'remove' ? bedBtn('cancel', '<span>Deleting…</span>', 'launch-btn', true) : bedBtn('cancel', `${ICONS.close}<span>Cancel</span>`, 'launch-btn');
  if (v.installed) return bedBtn('play', `${ICONS.play}<span>Play</span>`, 'primary launch-btn', busy || Boolean(b.game) || !b.ready, v.version);
  return bedBtn('install', `${ICONS.download}<span>${v.partial ? 'Finish download' : 'Download'}</span>`, 'launch-btn', busy || !b.ready || !b.store, v.version);
}
function bedBadges(b, v) {
  const on = b.custom.modules.filter((m) => m.value).length, preset = b.custom.presets.find((p) => p.id === b.custom.preset);
  return `<span class="badge bedrock">Bedrock</span>${v.installed ? `${preset ? `<span class="badge">${esc(preset.name)}</span>` : ''}${on ? `<span class="badge">${on} mods</span>` : ''}` : `<span class="badge">${v.partial ? 'Partly downloaded' : 'Not downloaded'}</span>`}`;
}
function bedProgress(b, v) {
  const t = b.task;
  if (t?.version !== v.version) return '';
  return `<div class="bed-progress"><span class="progress-line">${esc(t.phase || 'Working')}${t.total ? ` · ${fmtMB(t.done)} of ${fmtMB(t.total)}` : ''}</span>${t.total ? `<div class="progress"><i style="transform:scaleX(${bedShare(t)})"></i></div>` : ''}</div>`;
}
const bedPin = (v) => `<button class="icon-btn pin-btn ${v.pinned ? 'on' : ''}" data-bed="${v.pinned ? 'unpin' : 'pin'}" data-val="${esc(v.version)}" title="${v.pinned ? 'Unpin' : 'Pin'}">${v.pinned ? ICONS.starFill : ICONS.star}</button>`;
const bedHero = (b, v) => `
  <div class="hero bed-item" data-accent="green">
    <div class="hero-top"><div class="version">${esc(v.label)}</div>${bedPin(v)}</div>
    <div>
      <div class="hero-name">Minecraft Bedrock ${esc(v.label)}</div>
      <div class="badges" style="margin-top:8px">${bedBadges(b, v)}</div>
    </div>
    <div class="stats">${bedProgress(b, v) || `<span class="stat">${ICONS.clock}${esc(fmtPlay(v.playSeconds))}</span>${v.lastPlayedAt ? `<span class="stat">${esc(fmtAgo(v.lastPlayedAt))}</span>` : ''}`}</div>
    <div class="hero-foot">${bedLaunch(b, v)}</div>
  </div>`;
const bedRow = (b, v) => `
  <div class="row bed-item">
    <div class="version">${esc(v.label)}</div>
    <div class="row-main">
      <div class="row-name">Minecraft Bedrock ${esc(v.label)}</div>
      ${bedProgress(b, v) || `<div class="badges">${bedBadges(b, v)}</div>`}
    </div>
    <div class="stats">${v.installed ? `<span class="stat">${ICONS.clock}${esc(fmtPlay(v.playSeconds))}</span>` : ''}</div>
    <div class="row-actions">
      ${v.installed || v.partial ? `<button class="icon-btn" data-bed="remove" data-val="${esc(v.version)}" title="Delete this version"${b.task || b.game ? ' disabled' : ''}>${ICONS.trash}</button>` : ''}
      ${bedPin(v)}${bedLaunch(b, v)}
    </div>
  </div>`;

function drawBedPlay(b) {
  const note = $('bedrockNote'), banner = (title, text, label = 'Open settings') => `<div class="banner"><div><strong>${title}</strong> ${text}</div>${bedBtn('settings', label, 'primary')}</div>`;
  if (b.platform === 'win32') {
    note.hidden = true;
    return bedPut('bedrockBody', `<div class="pinned-grid"><div class="hero bed-item" data-accent="green"><div class="hero-name">Minecraft for Windows</div><p class="muted">Opens the Bedrock Edition you have from the Microsoft Store.</p><div class="hero-foot">${bedBtn('play', `${ICONS.play}<span>Open</span>`, 'primary launch-btn')}</div></div></div>`);
  }
  note.hidden = b.support.ok && !b.error;
  note.textContent = b.support.ok ? b.error : 'Bedrock needs a Mac with Apple Silicon and macOS 15 or newer.';
  if (!b.support.ok) return bedPut('bedrockBody', '');
  const top = b.task && !b.task.version ? banner(`${esc(b.task.phase || 'Working')}.`, b.task.total ? `${fmtMB(b.task.done)} of ${fmtMB(b.task.total)}.` : '')
    : !b.ready ? banner('Set up Bedrock to play.', 'Apsis needs to install a few things first.')
    : !b.store ? banner('Sign in to the Microsoft Store.', 'Needed to download the game with your licence.')
    : !b.xbox ? banner('Sign in to Xbox.', 'For servers, Realms and friends. Single player works without it.') : '';
  const list = [...b.versions].sort((x, y) => (y.lastPlayedAt - x.lastPlayedAt) || (y.installed || y.partial) - (x.installed || x.partial)); // the rest stays newest first
  const pinned = list.filter((v) => v.pinned), own = list.filter((v) => v.installed || v.partial || v.version === b.task?.version).length, shown = bedAll ? list : list.slice(0, Math.max(6, own));
  bedPut('bedrockBody', `${top}
    <h2 class="section-title">Pinned</h2>
    <div class="pinned-grid">${pinned.length ? pinned.map((v) => bedHero(b, v)).join('') : '<div class="empty">Star a version below to pin it here.</div>'}</div>
    <div class="section-row"><h2 class="section-title">All versions</h2>${list.length > shown.length || bedAll ? bedBtn('all', bedAll ? 'Show fewer' : `Show all ${list.length}`, 'small') : ''}</div>
    <div class="profile-list">${shown.map((v) => bedRow(b, v)).join('') || '<div class="empty">No versions found. Check your internet connection.</div>'}</div>`);
}

// Settings page: setup, sign-ins and options.
function bedStep(done, title, text, buttons) {
  return `<div class="bed-step${done ? ' done' : ''}"><span class="bed-dot">${done ? '✓' : ''}</span>
    <div class="bed-text"><b>${title}</b><p class="muted">${text}</p></div>${buttons}</div>`;
}
function drawBedSetup(b) {
  $('bedrockCard').hidden = b.platform !== 'darwin';
  if (!b.support.ok) return bedPut('bedrockSetup', '<p class="muted">Bedrock needs a Mac with Apple Silicon and macOS 15 or newer.</p>');
  const t = b.task, off = Boolean(t || b.game);
  const work = b.code
    ? `<div class="bed-work"><div class="bed-text"><b>Enter this code on Microsoft’s page</b><p class="bed-code">${esc(b.code.code)}</p><p class="muted small">Only enter a code you asked for yourself, here in Apsis.</p></div>${bedBtn('codePage', 'Copy code and open page', 'primary')}${bedBtn('cancel', 'Cancel', 'small')}</div>`
    : t && !t.version ? `<div class="bed-work"><div class="bed-text"><b>${esc(t.phase || 'Working')}</b>${t.total ? `<div class="progress"><i style="transform:scaleX(${bedShare(t)})"></i></div><p class="muted small">${fmtMB(t.done)} of ${fmtMB(t.total)}</p>` : '<p class="muted small">This can take a moment. You can use the rest of Apsis meanwhile.</p>'}</div>${bedBtn('cancel', 'Cancel', 'small', t.kind === 'signout')}</div>` : '';
  bedPut('bedrockSetup', `${b.error ? `<p class="error">${esc(b.error)}</p>` : ''}${work}
    ${bedStep(b.ready, 'Set up', b.ready ? 'Installed.' : `Downloads the engine that runs the Windows game on a Mac: ${fmtMB(b.setupSize)}, about ${(b.setupDisk / 1e9).toFixed(1)} GB once installed. Your Mac has ${(b.free / 1e9).toFixed(1)} GB free.`, b.ready ? '' : bedBtn('setup', 'Set up', 'primary', off))}
    ${bedStep(b.store, 'Microsoft Store', b.store ? 'Signed in. Used to download the game with your licence.' : 'Sign in with the account that owns Minecraft for Windows.', b.store ? bedBtn('signOutStore', 'Sign out', 'small', off) : bedBtn('storeSignIn', 'Sign in', b.ready ? 'primary' : '', off || !b.ready))}
    ${bedStep(Boolean(b.xbox), 'Xbox', b.xbox ? `Signed in${b.xbox.name ? ` as ${esc(b.xbox.name)}` : ''}. Used for servers, Realms and friends.` : 'For servers, Realms and friends. Use the same Microsoft account.', b.xbox ? bedBtn('signOutXbox', 'Sign out', 'small', off) : bedBtn('xboxSignIn', 'Sign in', b.ready && b.store ? 'primary' : '', off || !b.ready))}
    <div class="bed-more"><label class="toggle-row"><input type="checkbox" id="bedRetina"${b.retina ? ' checked' : ''}${off ? ' disabled' : ''} /> <span>Retina resolution <small class="muted">(sharper, but slower; used from the next start)</small></span></label><span class="spacer"></span>
      ${bedBtn('mods', 'Bedrock mods', 'small')}${bedBtn('worlds', 'Worlds folder', 'small')}${bedBtn('logs', 'Logs', 'small')}</div>
    <p class="muted small">You need to own Minecraft for Windows (it comes with Java &amp; Bedrock for PC) and be online when you start it. The engine is made by the Blockintosh, Wine and xodus projects, not by Apsis or Mojang. Controllers may not work yet.</p>`);
}

function bedSettings() { showView('settings'); $('bedrockCard').scrollIntoView({ block: 'start' }); }
$('bedSettings').addEventListener('click', bedSettings);
$('bedrockSetup').addEventListener('change', (e) => {
  if (e.target.id === 'bedRetina') api.bedrock.setRetina(e.target.checked).catch((x) => toast(x.message, true));
});
for (const part of ['bedrockBody', 'bedrockSetup']) $(part).addEventListener('click', async (e) => {
  const el = e.target.closest('[data-bed]');
  if (!el) return;
  const act = el.dataset.bed, val = el.dataset.val, label = bed.versions?.find((x) => x.version === val)?.label;
  if (act === 'remove' && !confirm(`Delete Bedrock ${label}?\n\nYour worlds and settings stay. You can download it again.`)) return;
  if (act === 'stop' && !confirm('Force quit Bedrock?\n\nAnything not saved in the last moments is lost. Quit from inside the game if you can.')) return;
  const run = {
    setup: () => api.bedrock.setup(), storeSignIn: () => api.bedrock.storeSignIn(), xboxSignIn: () => api.bedrock.xboxSignIn(),
    signOutStore: () => api.bedrock.signOut('store'), signOutXbox: () => api.bedrock.signOut('xbox'),
    codePage: async () => { await navigator.clipboard.writeText(bed.code.code); await api.bedrock.codePage(); },
    install: () => api.bedrock.install(val), remove: () => api.bedrock.remove(val), play: () => api.bedrock.play(val), stop: () => api.bedrock.stop(),
    pin: async () => drawBedrock(await api.bedrock.pin(val, true)), unpin: async () => drawBedrock(await api.bedrock.pin(val, false)),
    all: () => { bedAll = !bedAll; drawBedPlay(bed); }, settings: bedSettings, mods: () => { setEdition('bedrock'); showView('mods'); },
    cancel: () => api.bedrock.cancel(), worlds: () => api.bedrock.folder('worlds'), logs: () => api.bedrock.folder('logs'),
  }[act];
  // Long jobs show their problem on the page; the rest pop up.
  try { await run(); } catch (x) { if (bed?.error !== x.message) toast(x.message, true); }
});
api.bedrock.onState(drawBedrock);

const bedCards = window.bedModules({
  presets: $('bedPresets'), modules: $('bedModules'), filter: $('bedFilter'),
  change: async (id, value) => { try { drawBedrock(await api.bedrock.customise(id, value)); } catch (x) { toast(x.message, true); bedCards.draw(bed, true); } },
  setKey: async (id, key) => { try { drawBedrock(await api.bedrock.setKey(id, key)); } catch (x) { toast(x.message, true); } },
  pickingKey: (on) => api.bedrock.pickingKey(on),
});
function drawBedMods() {
  const usable = bed.support.ok, note = $('bedModsNote');
  note.hidden = usable && !bed.game;
  note.textContent = usable ? `Bedrock is running. Overlay modules change now, the rest the next time it starts. In the game, press ${bed.custom.menuKey} for this menu.` : 'Bedrock modules need Apsis on a Mac with Apple Silicon and macOS 15 or newer.';
  bedCards.draw(usable ? bed : null);
}
api.bedrock.onNotice((t) => toast(t, true));

// ---------- account ----------
function avatarHtml(acc, cls = '') {
  if (acc?.skin) {
    // Mojang hands out http:// skin URLs; the page only allows https images.
    const u = esc(acc.skin.replace(/^http:\/\//, 'https://'));
    return `<div class="avatar ${cls}" style="background-image:url('${u}'),url('${u}')"></div>`;
  }
  return `<div class="avatar ${cls}">${ICONS.user}</div>`;
}
function renderAccount() {
  renderFriends();
  const a = account.active;
  $('accountChip').innerHTML = a
    ? `${avatarHtml(a)}<div class="who"><small>Playing as</small><span>${esc(a.name)}</span></div>`
    : `${avatarHtml(null)}<div class="who"><small>Microsoft account</small><span>Sign in</span></div>`;
  const locked = Boolean(account.locked);
  const expired = Boolean(a && a.needsLogin);
  $('signinBanner').hidden = Boolean(a) && !expired && !locked;
  $('bannerUnlock').hidden = !locked;
  $('signinBannerText').innerHTML = locked
    ? '<strong>Your saved sign-in is locked.</strong> The system keychain didn\'t let Apsis read it (usually after an update). Click Unlock and choose <b>Always Allow</b>; nothing is lost.'
    : expired
      ? `<strong>Microsoft ended the session for ${esc(a.name)}.</strong> This happens after a password change or 90 days without playing. Sign in again to keep playing.`
      : '<strong>Sign in to play.</strong> Minecraft needs your Microsoft account. Your sign-in is stored encrypted by your system\'s keychain, and Apsis keeps it fresh in the background, so you only sign in once.';
  $('accountList').innerHTML = account.accounts.length
    ? account.accounts.map((x) => `
      <div class="acct ${a && a.uuid === x.uuid ? 'active' : ''}">
        ${avatarHtml(x, 'lg')}
        <div class="who">${esc(x.name)}<small>${esc(x.uuid)}</small></div>
        ${a && a.uuid === x.uuid ? '<span class="badge release">Active</span>' : `<button class="btn small" data-acct-use="${esc(x.uuid)}">Use</button>`}
        <button class="btn small" data-acct-out="${esc(x.uuid)}">Sign out</button>
      </div>`).join('')
    : '<p class="muted">No accounts yet.</p>';
}
async function msLogin() {
  $('accountError').hidden = true;
  try {
    toast('Sign in with Microsoft in the window that opened…');
    const acc = await api.account.login();
    account = await api.account.status();
    renderAccount();
    toast(`Signed in as ${acc.name}`);
  } catch (e) {
    $('accountError').textContent = e.message;
    $('accountError').hidden = false;
    toast(e.message, true);
  }
}
$('accountChip').addEventListener('click', () => (account.active ? showView('settings') : msLogin()));
$('bannerSignin').addEventListener('click', msLogin);
$('bannerUnlock').addEventListener('click', async () => {
  account = await api.account.unlock();
  renderAccount();
  toast(account.locked ? 'Still locked: allow Apsis Client in the keychain prompt.' : 'Sign-in unlocked', account.locked);
});
api.account.onChanged((s) => { account = s; renderAccount(); });
$('msLogin').addEventListener('click', msLogin);
$('accountList').addEventListener('click', async (e) => {
  const use = e.target.closest('[data-acct-use]');
  const out = e.target.closest('[data-acct-out]');
  if (use) account = await api.account.setActive(use.dataset.acctUse);
  if (out) account = await api.account.logout(out.dataset.acctOut);
  renderAccount();
});
$('saveMsClient').addEventListener('click', async () => {
  try {
    await api.config.set({ msClientId: $('msClientInput').value });
    toast('Saved. New sign-ins will use this Azure app.');
  } catch (e) { toast(e.message, true); }
});

// ---------- Play view ----------
function launchButton(p) {
  const running = gameStatus.running.includes(p.id);
  const prog = progress[p.id];
  if (running) return `<button class="btn launch-btn running" data-stop="${esc(p.id)}">${ICONS.stop}<span>Running · Stop</span></button>`;
  if (prog) {
    const label = prog.downloaded ? `${fmtMB(prog.downloaded)}` : 'Preparing…';
    return `<button class="btn launch-btn busy">${ICONS.download}<span>${esc(label)}</span></button>`;
  }
  return `<button class="btn primary launch-btn" data-launch="${esc(p.id)}">${ICONS.play}<span>Play</span></button>`;
}
function badges(p) {
  return `<span class="badge ${esc(p.loader)}">${esc(LOADER_LABEL[p.loader])}</span>${javaBadge(p.mcVersion)}${p.mods?.length ? `<span class="badge">${p.mods.length} mods</span>` : ''}`;
}
function heroCard(p) {
  const prog = progress[p.id];
  return `
  <div class="hero" data-accent="${esc(p.accent || 'blue')}" data-edit="${esc(p.id)}">
    <div class="hero-top">
      <div class="version">${esc(p.mcVersion)}</div>
      <button class="icon-btn pin-btn on" data-pin="${esc(p.id)}" title="Unpin">${ICONS.starFill}</button>
    </div>
    <div>
      <div class="hero-name">${esc(p.name)}</div>
      <div class="badges" style="margin-top:8px">${badges(p)}</div>
    </div>
    <div class="stats">
      ${prog ? `<span class="progress-line">${esc(prog.phase || '')}</span>` : `
      <span class="stat">${ICONS.clock}${esc(fmtPlay(p.playSeconds))}</span>
      ${p.lastPlayedAt ? `<span class="stat">${esc(fmtAgo(p.lastPlayedAt))}</span>` : ''}
      <span class="stat">${ICONS.memory}${(p.memoryMb / 1024).toFixed(1)} GB</span>`}
    </div>
    <div class="hero-foot">${launchButton(p)}</div>
  </div>`;
}
function rowCard(p) {
  const prog = progress[p.id];
  return `
  <div class="row" data-edit="${esc(p.id)}">
    <div class="version">${esc(p.mcVersion)}</div>
    <div class="row-main">
      <div class="row-name">${esc(p.name)}</div>
      ${prog ? `<div class="progress-line">${esc(prog.phase || '')}</div>` : `<div class="badges">${badges(p)}</div>`}
    </div>
    <div class="stats"><span class="stat">${ICONS.clock}${esc(fmtPlay(p.playSeconds))}</span></div>
    <div class="row-actions">
      <button class="icon-btn pin-btn ${p.pinned ? 'on' : ''}" data-pin="${esc(p.id)}" title="${p.pinned ? 'Unpin' : 'Pin'}">${p.pinned ? ICONS.starFill : ICONS.star}</button>
      ${launchButton(p)}
    </div>
  </div>`;
}
function renderProfiles() {
  const sorted = [...profiles].sort((a, b) => (b.lastPlayedAt || 0) - (a.lastPlayedAt || 0) || a.createdAt - b.createdAt);
  const pinned = sorted.filter((p) => p.pinned);
  $('pinnedGrid').innerHTML = pinned.length ? pinned.map(heroCard).join('') : '<div class="empty">Star a profile below to pin it here.</div>';
  $('profileList').innerHTML = sorted.length ? sorted.map(rowCard).join('') : '<div class="empty">No profiles yet. Create one, or pick a version in Versions.</div>';
}
async function loadProfiles() {
  profiles = await api.profiles.list();
  renderProfiles();
}

async function launch(id, opts) {
  if (!account.active) {
    toast('Sign in with your Microsoft account first.', true);
    return msLogin();
  }
  progress[id] = { phase: 'Starting…' };
  renderProfiles();
  try {
    await api.game.launch(id, opts);
  } catch (e) {
    toast(e.message, true);
  } finally {
    delete progress[id];
    gameStatus = await api.game.status();
    await loadProfiles();
  }
}

document.addEventListener('click', async (e) => {
  const launchBtn = e.target.closest('[data-launch]');
  if (launchBtn) { e.stopPropagation(); return launch(launchBtn.dataset.launch); }
  const stop = e.target.closest('[data-stop]');
  if (stop) { e.stopPropagation(); return api.game.stop(stop.dataset.stop); }
  const pin = e.target.closest('[data-pin]');
  if (pin) {
    e.stopPropagation();
    const p = profiles.find((x) => x.id === pin.dataset.pin);
    await api.profiles.update(p.id, { pinned: !p.pinned });
    return loadProfiles();
  }
  const edit = e.target.closest('[data-edit]');
  if (edit && !e.target.closest('button')) openDrawer(edit.dataset.edit);
});

$('newProfile').addEventListener('click', async () => {
  const latest = versionData?.latest?.release || '1.21.11';
  const p = await api.profiles.create({ name: `Minecraft ${latest}`, mcVersion: latest, loader: 'vanilla' });
  await loadProfiles();
  openDrawer(p.id);
});

// Game events
api.game.onProgress((p) => {
  progress[p.profileId] = { ...(progress[p.profileId] || {}), ...p };
  renderProfiles();
});
api.game.onNotice((p) => { toast(p.text, p.isError); loadProfiles(); });
api.game.onStarted(async (p) => {
  delete progress[p.profileId];
  gameStatus = await api.game.status();
  renderProfiles();
  toast('Minecraft is starting…');
});
api.game.onExited(async (p) => {
  gameStatus = await api.game.status();
  await loadProfiles();
  if (p.crashed) {
    toast(`Minecraft exited early (code ${p.code}). Open the profile to see the output.`, true);
    crashTails[p.profileId] = p.tail;
    if (editing === p.profileId) renderLog();
  }
});
const crashTails = {};
const liveLogs = {};
api.game.onLog(({ profileId, text }) => {
  liveLogs[profileId] = ((liveLogs[profileId] || '') + text).slice(-20000);
  if (editing === profileId) renderLog();
});

// ---------- Profile drawer ----------
let drawerLoader = 'vanilla';
let loaderSupport = { fabric: null, forge: null };

async function openDrawer(id) {
  editing = id;
  const p = profiles.find((x) => x.id === id);
  $('drawerTitle').textContent = p.name;
  $('pfName').value = p.name;
  $('pfVersion').value = p.mcVersion;
  $('pfMemory').value = p.memoryMb;
  $('pfMemLabel').textContent = `${(p.memoryMb / 1024).toFixed(1)} GB`;
  $('pfPinned').checked = Boolean(p.pinned);
  $('pfBuiltin').checked = p.builtinMods !== false;
  refreshBuiltin();
  refreshFpsBoost();
  drawerLoader = p.loader;
  buildsFor = '';
  $('drawer').hidden = false;
  $('drawerBackdrop').hidden = false;
  await refreshLoaderSupport();
  renderMods();
  renderLog();
}
async function refreshFpsBoost() {
  if (!editing) return;
  const s = await api.perf.status(editing).catch(() => null);
  if (!s) return;
  $('pfFpsBoost').checked = s.enabled;
  $('pfFpsBoostNote').textContent = s.explicit
    ? (s.enabled ? 'On for this profile.' : 'Off for this profile.')
    : `Following the Settings default (${s.globalDefault ? 'on' : 'off'}).`;
}
$('pfFpsBoost').addEventListener('change', async () => {
  try {
    await api.profiles.update(editing, { fpsBoost: $('pfFpsBoost').checked });
    await loadProfiles();
    refreshFpsBoost();
  } catch (e) { toast(e.message, true); }
});
async function refreshBuiltin() {
  if (!editing) return;
  const s = await api.clientmods.status(editing).catch(() => null);
  let note;
  if (!s) note = '';
  else if (s.plan.state === 'attach') note = `${loaderName(s.plan.loader)} is added to this profile when you launch, so the Apsis menus and mods load.`;
  else if (s.plan.state === 'none') note = s.plan.reason;
  else if (!s.enabled) note = 'Off: the Apsis mod is removed from this profile on the next launch.';
  else note = s.installed ? 'Installed. Updated automatically every launch.' : 'Will be installed when you launch.';
  $('pfBuiltinNote').textContent = note;
}
$('pfBuiltin').addEventListener('change', async () => {
  try {
    await api.clientmods.set(editing, $('pfBuiltin').checked);
    await loadProfiles();
    await refreshBuiltin();
  } catch (e) { toast(e.message, true); }
});
function closeDrawer() {
  editing = null;
  $('drawer').hidden = true;
  $('drawerBackdrop').hidden = true;
}
$('drawerClose').addEventListener('click', closeDrawer);
$('drawerBackdrop').addEventListener('click', closeDrawer);
document.addEventListener('keydown', (e) => { if (e.key === 'Escape' && editing) closeDrawer(); });

function renderLoaderButtons() {
  document.querySelectorAll('#pfLoader button').forEach((b) => {
    const l = b.dataset.loader;
    b.classList.toggle('active', l === drawerLoader);
    b.disabled = l !== 'vanilla' && !loaderSupport[l];
  });
  const notes = [];
  if (loaderSupport.fabric) notes.push(`Fabric ${loaderSupport.fabric}`);
  if (loaderSupport.forge) notes.push(`Forge ${loaderSupport.forge}`);
  $('pfLoaderNote').textContent = notes.length ? `Available for this version: ${notes.join(' · ')}` : 'No mod loaders for this version, vanilla only.';
}
async function refreshLoaderSupport() {
  const mc = $('pfVersion').value.trim();
  $('pfLoaderNote').textContent = 'Checking loaders…';
  try {
    loaderSupport = await api.versions.loaders(mc);
  } catch {
    loaderSupport = { fabric: null, forge: null };
  }
  if (drawerLoader !== 'vanilla' && !loaderSupport[drawerLoader]) drawerLoader = 'vanilla';
  renderLoaderButtons();
  refreshBuilds();
}

// Forge / Fabric build picker: "Recommended" follows the loader's own recommendation.
let buildsFor = '';
async function refreshBuilds() {
  const mc = $('pfVersion').value.trim();
  const p = profiles.find((x) => x.id === editing);
  $('pfBuildField').hidden = drawerLoader === 'vanilla';
  if (drawerLoader === 'vanilla' || !p) return;
  const key = `${mc}|${drawerLoader}`;
  if (buildsFor === key) return;
  buildsFor = key;
  $('pfBuildLabel').textContent = `${LOADER_LABEL[drawerLoader]} build`;
  $('pfLoaderBuild').innerHTML = '<option>Loading builds…</option>';
  const builds = await api.versions.loaderBuilds(mc, drawerLoader).catch(() => []);
  if (buildsFor !== key) return;
  const current = p.mcVersion === mc && p.loader === drawerLoader ? p.loaderVersion : null;
  const rec = builds.find((b) => b.type === 'recommended' || b.type === 'stable') || builds[0];
  $('pfLoaderBuild').innerHTML = `<option value="">Recommended${rec ? ` (${esc(rec.version)})` : ''}</option>`
    + builds.map((b) => `<option value="${esc(b.version)}" ${b.version === current ? 'selected' : ''}>${esc(b.version)}${b.type ? ` · ${esc(b.type)}` : ''}</option>`).join('');
  $('pfBuildNote').textContent = drawerLoader === 'forge'
    ? 'Apsis downloads the Forge installer and its libraries on the first launch and runs it for you.'
    : 'Fabric Loader and its libraries download on the first launch.';
}
let versionDebounce;
$('pfVersion').addEventListener('input', () => {
  clearTimeout(versionDebounce);
  versionDebounce = setTimeout(refreshLoaderSupport, 450);
});
$('pfLoader').addEventListener('click', (e) => {
  const b = e.target.closest('button');
  if (!b || b.disabled) return;
  drawerLoader = b.dataset.loader;
  renderLoaderButtons();
  refreshBuilds();
});
$('pfMemory').addEventListener('input', () => {
  $('pfMemLabel').textContent = `${($('pfMemory').value / 1024).toFixed(1)} GB`;
});
$('pfSave').addEventListener('click', async () => {
  const mc = $('pfVersion').value.trim();
  if (versionData && !versionData.versions.some((v) => v.id === mc)) return toast(`"${mc}" isn't a Minecraft version.`, true);
  const before = profiles.find((x) => x.id === editing);
  if (before.mods?.length && (before.mcVersion !== mc || before.loader !== drawerLoader)) {
    toast('Note: installed mods were made for the old version/loader. Review them below.', true);
  }
  await api.profiles.update(editing, {
    name: $('pfName').value, mcVersion: mc, loader: drawerLoader,
    memoryMb: Number($('pfMemory').value), pinned: $('pfPinned').checked,
  });
  if (drawerLoader !== 'vanilla' && !$('pfBuildField').hidden) {
    const build = $('pfLoaderBuild').value || null;
    const now = profiles.find((x) => x.id === editing);
    if (build !== (now?.loaderVersion || null) && (build || now?.loaderVersion)) await api.profiles.update(editing, { loaderVersion: build });
  }
  await loadProfiles();
  refreshBuiltin();
  $('drawerTitle').textContent = $('pfName').value;
  renderMods();
  toast('Profile saved');
});
$('pfFolder').addEventListener('click', () => api.profiles.openFolder(editing).catch((e) => toast(e.message, true)));
$('pfRepair').addEventListener('click', () => { const id = editing; closeDrawer(); launch(id, { repair: true }); });
$('pfDelete').addEventListener('click', async () => {
  const p = profiles.find((x) => x.id === editing);
  if (!confirm(`Delete the profile "${p.name}"?\n\nIts game folder (worlds, screenshots, mods) is kept on disk; use "Open folder" first if you want to remove it.`)) return;
  try {
    await api.profiles.remove(editing);
    closeDrawer();
    await loadProfiles();
    toast('Profile deleted (game folder kept)');
  } catch (e) { toast(e.message, true); }
});

// Mods
async function renderMods() {
  const p = profiles.find((x) => x.id === editing);
  const modded = p.loader !== 'vanilla';
  $('modsSection').hidden = !modded;
  if (!modded) return;
  const preset = await api.mods.preset(p.loader);
  $('presetCard').innerHTML = preset ? `
    <div><strong>${esc(preset.title)}</strong>: ${esc(preset.description)} Mods that don't have a build for ${esc(p.mcVersion)} are skipped.</div>
    <div class="field-row"><button class="btn small primary" id="installPreset">${ICONS.download}Install preset</button>
    <button class="btn small" id="openModsFolder">${ICONS.folder}Mods folder</button></div>` : '';
  $('optifineNote').hidden = p.loader !== 'forge';
  $('fpsStackCard').hidden = p.loader !== 'fabric';
  const folder = await api.mods.folder(p.id).catch(() => []);
  $('folderModsWrap').hidden = !folder.length;
  $('folderMods').innerHTML = folder.map((m) => `
      <div class="mod-item${m.disabled ? ' disabled' : ''}">
        <div class="ph"></div>
        <div class="mt"><b>${esc(m.name)}</b><small>${esc(m.version || m.file)}${m.disabled ? ' · disabled' : ''}</small></div>
      </div>`).join('');
  $('installedMods').innerHTML = p.mods.length
    ? p.mods.map((m) => `
      <div class="mod-item">
        ${m.icon ? `<img src="${esc(m.icon)}" alt="" />` : '<div class="ph"></div>'}
        <div class="mt"><b>${esc(m.title)}</b><small>${esc(m.versionNumber)}${m.dependencyOf ? ' · dependency' : ''}</small></div>
        <button class="icon-btn" data-mod-remove="${esc(m.projectId)}" title="Remove">${ICONS.trash}</button>
      </div>`).join('')
    : '<p class="muted" style="margin:6px 0 12px">No mods installed yet.</p>';
  searchMods();
}
$('modsSection').addEventListener('click', async (e) => {
  if (e.target.closest('#installPreset')) {
    const btn = e.target.closest('#installPreset');
    btn.disabled = true;
    btn.lastChild.textContent = 'Installing…';
    try {
      const r = await api.mods.installPreset(editing);
      toast(`Installed ${r.installed.length} mod(s)${r.skipped.length ? `. Not available for this version: ${r.skipped.join(', ')}` : ''}`);
    } catch (err) { toast(err.message, true); }
    await loadProfiles();
    return renderMods();
  }
  if (e.target.closest('#installFpsStack')) {
    const btn = e.target.closest('#installFpsStack');
    btn.disabled = true;
    btn.textContent = 'Installing…';
    try {
      const r = await api.mods.fpsStack(editing);
      const bits = [];
      if (r.installed.length) bits.push(`Installed ${r.installed.join(', ')}`);
      if (r.present?.length) bits.push(`already had ${r.present.join(', ')}`);
      if (r.skipped.length) bits.push(`no build for this version: ${r.skipped.join(', ')}`);
      toast(bits.join('. ') || 'Everything in the stack is already installed.');
    } catch (err) { toast(err.message, true); }
    await loadProfiles();
    return renderMods();
  }
  if (e.target.closest('#openModsFolder') || e.target.closest('#openModsFolder2')) return api.mods.openFolder(editing);
  if (e.target.closest('#optifinePage')) return api.mods.optifinePage();
  const rm = e.target.closest('[data-mod-remove]');
  if (rm) {
    await api.mods.remove(editing, rm.dataset.modRemove);
    await loadProfiles();
    return renderMods();
  }
  const add = e.target.closest('[data-mod-add]');
  if (add) {
    add.disabled = true;
    try {
      const r = await api.mods.install(editing, add.dataset.modAdd);
      toast(r.installed.length ? `Installed ${r.installed.join(', ')}` : 'No build of that mod for this version.', !r.installed.length);
    } catch (err) { toast(err.message, true); }
    await loadProfiles();
    return renderMods();
  }
});
let modDebounce;
$('modSearch').addEventListener('input', () => { clearTimeout(modDebounce); modDebounce = setTimeout(searchMods, 350); });
async function searchMods() {
  if (!editing) return;
  try {
    const hits = await api.mods.search(editing, $('modSearch').value.trim());
    $('modResults').innerHTML = hits.map((h) => `
      <div class="mod-item">
        ${h.icon ? `<img src="${esc(h.icon)}" alt="" loading="lazy" />` : '<div class="ph"></div>'}
        <div class="mt"><b>${esc(h.title)}</b><small>${esc(h.description)}</small></div>
        ${h.installed ? '<span class="badge release">Installed</span>' : `<button class="btn small" data-mod-add="${esc(h.projectId)}">Add</button>`}
      </div>`).join('') || '<p class="muted">No results.</p>';
  } catch (e) {
    $('modResults').innerHTML = `<p class="muted">Modrinth search failed: ${esc(e.message)}</p>`;
  }
}
// ---------- Mods tab ----------
let modsProfile = null;
let modsTab = 'apsis';
let moduleList = [];
const CATEGORY_NAMES = { HUD: 'HUD', GAMEPLAY: 'Gameplay', PERFORMANCE: 'Performance', MENU: 'Menus', SPOTIFY: 'Spotify', DISCORD: 'Discord', FRIENDS: 'Friends' };
const loaderName = (l) => ({ fabric: 'Fabric', forge: 'Forge', vanilla: 'Vanilla', neoforge: 'NeoForge' }[l] || l);

function profileOptions(selected, filter = () => true) {
  return profiles.filter(filter).map((p) => `<option value="${esc(p.id)}" ${p.id === selected ? 'selected' : ''}>${esc(p.name)} · ${esc(loaderName(p.loader))} ${esc(p.mcVersion)}</option>`).join('');
}

async function renderModsView() {
  if (!profiles.length) await loadProfiles();
  if (!modsProfile || !profiles.some((p) => p.id === modsProfile)) {
    modsProfile = (profiles.find((p) => p.loader !== 'vanilla' && p.pinned) || profiles.find((p) => p.loader !== 'vanilla') || profiles[0])?.id || null;
  }
  $('modsProfile').innerHTML = profileOptions(modsProfile);
  setModsTab(modsTab);
}

function setModsTab(tab) {
  modsTab = tab;
  document.querySelectorAll('#modsTabs .chip').forEach((c) => c.classList.toggle('active', c.dataset.mtab === tab));
  for (const t of ['apsis', 'browse', 'installed']) $(`mtab-${t}`).hidden = t !== tab;
  const p = profiles.find((x) => x.id === modsProfile);
  const note = $('modsNote');
  note.hidden = true;
  if (!p) return;
  if (p.loader === 'vanilla' && tab !== 'apsis') {
    note.hidden = false;
    note.textContent = `"${p.name}" is a vanilla profile. Switch it to Fabric or Forge in Play → Edit to add mods.`;
  }
  if (tab === 'apsis') renderModules();
  if (tab === 'browse') browseMods();
  renderInstalled(tab === 'installed');
}

async function renderModules() {
  const p = profiles.find((x) => x.id === modsProfile);
  const r = await api.apsisMods.list(modsProfile).catch((e) => ({ error: e.message, modules: [] }));
  moduleList = r.modules;
  const note = $('modsNote');
  if (r.error) { note.hidden = false; note.textContent = r.error; }
  else if (!r.available) { note.hidden = false; note.textContent = r.reason || `Apsis modules aren't available for ${loaderName(p.loader)} ${p.mcVersion}.`; }
  else if (!r.builtin) { note.hidden = false; note.textContent = 'Built-in client mods are off for this profile (Play → Edit). These settings apply once you turn them back on.'; }
  else if (r.running) { note.hidden = false; note.textContent = 'This profile is running: change modules in game with Right Shift. The launcher can edit them again once the game closes.'; }
  drawModules(r.running || !r.available);
}

function drawModules(locked) {
  const q = $('moduleFilter').value.trim().toLowerCase();
  const shown = moduleList.filter((m) => !m.action && (!q || `${m.name} ${m.description} ${m.id}`.toLowerCase().includes(q)));
  const groups = {};
  for (const m of shown) (groups[m.category] ||= []).push(m);
  $('moduleGroups').innerHTML = Object.keys(CATEGORY_NAMES).filter((c) => groups[c]).map((c) => `
    <div class="module-group"><h3>${esc(CATEGORY_NAMES[c])} <span class="count">${groups[c].filter((m) => m.enabled).length}/${groups[c].length}</span></h3>
    <div class="module-grid">${groups[c].map((m) => `
      <button class="module-card ${m.enabled ? 'on' : ''} ${locked ? 'locked' : ''}" data-module="${esc(m.id)}" ${locked ? 'disabled' : ''}>
        <div class="mt"><b>${esc(m.name)}</b><small>${esc(m.description)}</small></div>
        <span class="switch ${m.enabled ? 'on' : ''}"></span>
      </button>`).join('')}</div></div>`).join('') || '<p class="muted">No modules match.</p>';
}

$('moduleFilter').addEventListener('input', () => drawModules(document.querySelector('.module-card.locked') !== null));
$('moduleGroups').addEventListener('click', async (e) => {
  const card = e.target.closest('[data-module]');
  if (!card || card.disabled) return;
  const m = moduleList.find((x) => x.id === card.dataset.module);
  try {
    moduleList = await api.apsisMods.set(modsProfile, m.id, !m.enabled);
    drawModules(false);
  } catch (err) { toast(err.message, true); }
});
$('modsProfile').addEventListener('change', (e) => { modsProfile = e.target.value; setModsTab(modsTab); });
$('modsTabs').addEventListener('click', (e) => { const c = e.target.closest('[data-mtab]'); if (c) setModsTab(c.dataset.mtab); });
$('modsFolder').addEventListener('click', () => modsProfile && api.mods.openFolder(modsProfile));

let browseDebounce;
$('mbSearch').addEventListener('input', () => { clearTimeout(browseDebounce); browseDebounce = setTimeout(browseMods, 350); });
async function browseMods() {
  const p = profiles.find((x) => x.id === modsProfile);
  if (!p) return;
  $('mbSearch').placeholder = `Search Modrinth for ${loaderName(p.loader)} ${p.mcVersion} mods`;
  if (p.loader === 'vanilla') { $('mbResults').innerHTML = ''; return; }
  const forProfile = modsProfile;
  try {
    const hits = await api.mods.search(modsProfile, $('mbSearch').value.trim());
    if (forProfile !== modsProfile) return;
    $('mbResults').innerHTML = hits.map((h) => `
      <div class="mod-item">
        ${h.icon ? `<img src="${esc(h.icon)}" alt="" loading="lazy" />` : '<div class="ph"></div>'}
        <div class="mt"><b>${esc(h.title)}</b><small>${esc(h.description)}</small><small>${Number(h.downloads || 0).toLocaleString()} downloads</small></div>
        ${h.installed ? '<span class="badge release">Installed</span>' : `<button class="btn small primary" data-mb-add="${esc(h.projectId)}">${ICONS.download}Install</button>`}
      </div>`).join('') || `<p class="muted">No ${esc(loaderName(p.loader))} ${esc(p.mcVersion)} results.</p>`;
  } catch (e) {
    $('mbResults').innerHTML = `<p class="muted">Modrinth search failed: ${esc(e.message)}</p>`;
  }
}
$('mbResults').addEventListener('click', async (e) => {
  const add = e.target.closest('[data-mb-add]');
  if (!add) return;
  add.disabled = true;
  add.lastChild.textContent = 'Installing…';
  try {
    const r = await api.mods.install(modsProfile, add.dataset.mbAdd);
    const bits = [];
    if (r.installed.length) bits.push(`Installed ${r.installed.join(', ')}`);
    if (r.present?.length) bits.push(`already had ${r.present.join(', ')}`);
    toast(bits.join('. ') || `No build for this version.`, !r.installed.length && !r.present?.length);
  } catch (err) { toast(err.message, true); }
  await loadProfiles();
  browseMods();
  renderInstalled(false);
});

async function renderInstalled(draw) {
  const list = await api.mods.installed(modsProfile).catch(() => []);
  $('modsCount').textContent = list.length ? String(list.length) : '';
  if (!draw) return;
  $('mInstalled').innerHTML = list.map((m) => `
    <div class="mod-item ${m.enabled ? '' : 'off'}">
      ${m.icon ? `<img src="${esc(m.icon)}" alt="" />` : '<div class="ph"></div>'}
      <div class="mt"><b>${esc(m.name)}</b><small>${esc([m.version, m.source === 'Modrinth' ? 'Modrinth' : m.file, m.dependencyOf ? 'dependency' : ''].filter(Boolean).join(' · '))}</small></div>
      <div class="actions">
        <button class="switch ${m.enabled ? 'on' : ''}" data-jar-toggle="${esc(m.file)}" title="${m.enabled ? 'Disable' : 'Enable'}"></button>
        <button class="icon-btn" data-jar-trash="${esc(m.file)}" title="Move to Trash">${ICONS.trash}</button>
      </div>
    </div>`).join('') || '<p class="muted">No mods in this profile yet. Browse Modrinth or import them from Lunar Client.</p>';
}
$('mInstalled').addEventListener('click', async (e) => {
  const t = e.target.closest('[data-jar-toggle]');
  const del = e.target.closest('[data-jar-trash]');
  try {
    if (t) await api.mods.setEnabled(modsProfile, t.dataset.jarToggle, !t.classList.contains('on'));
    if (del) {
      if (!confirm(`Move ${del.dataset.jarTrash} to the Trash?`)) return;
      await api.mods.trash(modsProfile, del.dataset.jarTrash);
      toast('Moved to the Trash');
      await loadProfiles();
    }
  } catch (err) { toast(err.message, true); }
  renderInstalled(true);
});

// ---------- Import Mods from Lunar Client ----------
const lw = { profile: null, step: 'jars', plan: null, settings: null, lunarProfile: null };

function openLunarWizard(profileId) {
  const modded = profiles.filter((p) => p.loader !== 'vanilla');
  lw.profile = modded.some((p) => p.id === profileId) ? profileId : modded[0]?.id || profiles[0]?.id;
  $('lwProfile').innerHTML = profileOptions(lw.profile);
  $('lunarWizard').hidden = false;
  setLwStep('jars');
}
function closeLunarWizard() {
  $('lunarWizard').hidden = true;
  if (document.querySelector('#view-mods.active')) setModsTab(modsTab);
}
function setLwStep(step) {
  lw.step = step;
  document.querySelectorAll('[data-lwstep]').forEach((b) => b.classList.toggle('active', b.dataset.lwstep === step));
  $('lw-jars').hidden = step !== 'jars';
  $('lw-settings').hidden = step !== 'settings';
  if (step === 'jars') loadLwJars(); else loadLwSettings();
}

async function loadLwJars() {
  $('lw-jars').innerHTML = '<p class="lw-empty">Looking through your Lunar Client folder…</p>';
  $('lwFoot').innerHTML = '';
  try { lw.plan = await api.lunarMods.plan(lw.profile); } catch (e) { $('lw-jars').innerHTML = `<p class="lw-empty">${esc(e.message)}</p>`; return; }
  const pl = lw.plan;
  $('lwSource').textContent = `Reading ${pl.lunarDir}. Lunar's files are only read: nothing there is changed, moved or deleted.`;
  if (!pl.found) { $('lw-jars').innerHTML = `<p class="lw-empty">No Lunar Client folder at ${esc(pl.lunarDir)}.</p>`; return; }
  if (pl.profile.loader === 'vanilla') { $('lw-jars').innerHTML = '<p class="lw-empty">This is a vanilla profile. Pick a Fabric or Forge profile above.</p>'; return; }
  const fresh = pl.candidates.filter((c) => c.state !== 'installed');
  const have = pl.candidates.filter((c) => c.state === 'installed');
  const row = (c) => `
    <label class="lw-row ${c.state === 'installed' ? 'dim' : ''}">
      <input type="checkbox" data-lwjar="${esc(c.key)}" ${c.state === 'new' && !c.missing.length && !c.caution ? 'checked' : ''} ${c.state === 'installed' ? 'disabled' : ''} />
      <div class="mt"><b>${esc(c.name)}</b> <span class="muted small">${esc(c.version)}</span>
        <small>${esc(c.file)}</small>
        ${c.state === 'unknown' ? '<small class="warn">Its Minecraft version couldn\'t be checked: it may not load.</small>' : ''}
        ${c.caution ? `<small class="warn">${esc(c.caution)}</small>` : ''}
        ${c.missing.length ? `<small class="warn">Needs ${esc(c.missing.join(', '))}, which isn't in Lunar or this profile.</small>` : ''}
      </div>
      ${c.state === 'installed' ? '<span class="badge release">Installed</span>' : ''}
    </label>`;
  $('lw-jars').innerHTML = fresh.length || have.length ? `
    ${fresh.length ? `<div class="lw-head"><h4>Available for ${esc(loaderName(pl.profile.loader))} ${esc(pl.profile.mcVersion)} (${fresh.length})</h4><span class="link" id="lwAll">Select all</span></div>
    <div class="lw-list">${fresh.map(row).join('')}</div>` : ''}
    ${have.length ? `<div class="lw-head"><h4>Already in this profile (${have.length})</h4></div><div class="lw-list">${have.map(row).join('')}</div>` : ''}
    <p class="muted small" style="margin-top:14px">Lunar's own files (lunar-*, ichor-*, genesis-*) are never copied. ${pl.otherVersions} other jar(s) are for different Minecraft versions or loaders.</p>`
    : `<p class="lw-empty">Lunar has no ${esc(loaderName(pl.profile.loader))} mods for ${esc(pl.profile.mcVersion)}.<br>${pl.otherVersions} jar(s) are for other versions: pick a profile with a matching version above.</p>`;
  updateLwJarFoot();
}
function updateLwJarFoot() {
  const n = document.querySelectorAll('[data-lwjar]:checked').length;
  $('lwFoot').innerHTML = `<span class="muted">${n ? `${n} mod(s) will be copied into the profile's mods folder.` : 'Pick the mods to copy.'}</span><div class="spacer"></div>
    <button class="btn" data-lwstep-go="settings">Next: mod settings</button>
    <button class="btn primary" id="lwCopy" ${n ? '' : 'disabled'}>Copy ${n || ''} mod${n === 1 ? '' : 's'}</button>`;
}

async function loadLwSettings() {
  $('lw-settings').innerHTML = '<p class="lw-empty">Reading Lunar\'s mod settings…</p>';
  $('lwFoot').innerHTML = '';
  try { lw.settings = await api.lunarMods.settings(lw.lunarProfile); } catch (e) { $('lw-settings').innerHTML = `<p class="lw-empty">${esc(e.message)}</p>`; return; }
  const st = lw.settings;
  lw.lunarProfile = st.chosen;
  if (!st.chosen) { $('lw-settings').innerHTML = '<p class="lw-empty">No Lunar mod settings found.</p>'; return; }
  const p = profiles.find((x) => x.id === lw.profile);
  $('lw-settings').innerHTML = `
    <div class="lw-head"><h4>Lunar profile</h4></div>
    <select class="select" id="lwLunarProfile">${st.profiles.map((x) => `<option value="${esc(x.name)}" ${x.name === st.chosen ? 'selected' : ''}>${esc(x.displayName)}${x.active ? ' (active in Lunar)' : ''}</option>`).join('')}</select>
    <div class="lw-head"><h4>Built into Apsis (${st.builtIn.length})</h4>${st.builtIn.length ? '<span class="link" id="lwAllMods">Select all</span>' : ''}</div>
    <div class="lw-list">${st.builtIn.map((b) => `
      <label class="lw-row"><input type="checkbox" data-lwmod="${esc(b.module)}" checked />
        <div class="mt"><b>${esc(b.label)}</b> <span class="muted small">Lunar: ${esc(b.lunarLabel)}</span><small>${esc(b.description || 'Apsis module')} Lunar's position and settings carry over where they can.</small></div></label>`).join('') || '<p class="muted small">None of the Lunar mods you use are built into Apsis.</p>'}</div>
    ${st.modrinth.length ? `<div class="lw-head"><h4>Open-source equivalents on Modrinth</h4></div>
    <div class="lw-list">${st.modrinth.map((m) => `
      <div class="lw-row"><div class="mt"><b>${esc(m.label)} → ${esc(m.title)}</b><small>${esc(m.note || `Installs ${m.title} from Modrinth with its dependencies.`)}</small></div>
        <button class="btn small" data-lw-install="${esc(m.slug)}" ${p?.loader === 'vanilla' ? 'disabled' : ''}>${ICONS.download}Install</button></div>`).join('')}</div>` : ''}
    ${st.unsupported.length ? `<div class="lw-head"><h4>No Apsis or open-source equivalent yet</h4></div>
    <div class="lw-tags">${st.unsupported.map((u) => `<span class="badge">${esc(u.label)}</span>`).join('')}</div>` : ''}`;
  updateLwSettingsFoot();
}
function updateLwSettingsFoot() {
  const n = document.querySelectorAll('[data-lwmod]:checked').length;
  $('lwFoot').innerHTML = `<span class="muted">Only this profile's Apsis settings change (backed up first).</span><div class="spacer"></div>
    <button class="btn" data-lwstep-go="jars">Back</button>
    <button class="btn primary" id="lwApply" ${n ? '' : 'disabled'}>Turn on ${n || ''} module${n === 1 ? '' : 's'}</button>`;
}

$('modsLunar').addEventListener('click', () => openLunarWizard(modsProfile));
$('lunarModsWizard').addEventListener('click', () => openLunarWizard(modsProfile));
$('lwClose').addEventListener('click', closeLunarWizard);
$('lunarWizard').addEventListener('click', (e) => { if (e.target === $('lunarWizard')) closeLunarWizard(); });
document.addEventListener('keydown', (e) => { if (e.key === 'Escape' && !$('lunarWizard').hidden) closeLunarWizard(); });
$('lwProfile').addEventListener('change', (e) => { lw.profile = e.target.value; setLwStep(lw.step); });
document.querySelector('.lw-steps').addEventListener('click', (e) => { const b = e.target.closest('[data-lwstep]'); if (b) setLwStep(b.dataset.lwstep); });
$('lunarWizard').addEventListener('change', (e) => {
  if (e.target.matches('[data-lwjar]')) updateLwJarFoot();
  if (e.target.matches('[data-lwmod]')) updateLwSettingsFoot();
  if (e.target.id === 'lwLunarProfile') { lw.lunarProfile = e.target.value; loadLwSettings(); }
});
$('lunarWizard').addEventListener('click', async (e) => {
  const go = e.target.closest('[data-lwstep-go]');
  if (go) return setLwStep(go.dataset.lwstepGo);
  if (e.target.id === 'lwAll') { document.querySelectorAll('[data-lwjar]:not(:disabled)').forEach((c) => { c.checked = true; }); return updateLwJarFoot(); }
  if (e.target.id === 'lwAllMods') { document.querySelectorAll('[data-lwmod]').forEach((c) => { c.checked = true; }); return updateLwSettingsFoot(); }
  if (e.target.closest('#lwCopy')) {
    const keys = [...document.querySelectorAll('[data-lwjar]:checked')].map((c) => c.dataset.lwjar);
    try {
      const r = await api.lunarMods.copy(lw.profile, keys);
      const bits = [];
      if (r.copied.length) bits.push(`Copied ${r.copied.length} mod(s)`);
      if (r.skipped.length) bits.push(`skipped ${r.skipped.map((x) => `${x.name} (${x.reason})`).join(', ')}`);
      toast(bits.join('; ') || 'Nothing to copy.', !r.copied.length);
    } catch (err) { toast(err.message, true); }
    return loadLwJars();
  }
  if (e.target.closest('#lwApply')) {
    const ids = [...document.querySelectorAll('[data-lwmod]:checked')].map((c) => c.dataset.lwmod);
    try {
      const r = await api.lunarMods.apply(lw.profile, lw.lunarProfile, ids);
      toast(`Turned on ${r.enabled.length} Apsis module(s)${r.notes.length ? `. ${r.notes[0]}` : ''}`);
    } catch (err) { toast(err.message, true); }
    return;
  }
  const inst = e.target.closest('[data-lw-install]');
  if (inst) {
    inst.disabled = true;
    inst.lastChild.textContent = 'Installing…';
    try {
      const r = await api.mods.install(lw.profile, inst.dataset.lwInstall);
      if (r.installed.length) { inst.lastChild.textContent = 'Installed'; toast(`Installed ${r.installed.join(', ')}`); }
      else if (r.present?.length) { inst.lastChild.textContent = 'Installed'; toast(`Already had ${r.present.join(', ')}`); }
      else { inst.lastChild.textContent = 'No build'; toast('No build of that mod for this Minecraft version and loader.', true); }
    } catch (err) { inst.disabled = false; inst.lastChild.textContent = 'Install'; toast(err.message, true); }
    await loadProfiles();
  }
});

function renderLog() {
  const text = liveLogs[editing] || (crashTails[editing] || []).join('\n');
  $('logSection').hidden = !text;
  if (text) {
    const el = $('logView');
    const atBottom = el.scrollTop + el.clientHeight >= el.scrollHeight - 20;
    el.textContent = text;
    if (atBottom) el.scrollTop = el.scrollHeight;
  }
}

// ---------- Versions view ----------
function renderVersions() {
  if (!versionData) {
    $('versionList').innerHTML = '<div class="empty">Loading Mojang version manifest…</div>';
    return;
  }
  const q = $('versionSearch').value.trim().toLowerCase();
  const list = versionData.versions.filter((v) =>
    (versionFilter === 'installed' ? v.installed : v.type === versionFilter) && (!q || v.id.toLowerCase().includes(q)));
  $('versionsSub').textContent = `${versionData.versions.length} versions in Mojang's manifest · latest release ${versionData.latest.release}`;
  $('versionList').innerHTML = list.slice(0, versionLimit).map((v) => `
    <div class="vrow">
      <div class="vid">${v.installed ? '<span class="dot" title="Installed"></span>' : ''}${esc(v.id)}</div>
      <div><span class="badge ${esc(v.type)}">${esc(TYPE_LABEL[v.type] || v.type)}</span></div>
      <div class="vdate">${new Date(v.releaseTime).toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' })} ${javaBadge(v.id)}</div>
      <div class="vact">
        <button class="btn small" data-vnew="${esc(v.id)}">${ICONS.plus}Profile</button>
        <button class="btn small primary" data-vplay="${esc(v.id)}">${ICONS.play}Play</button>
      </div>
    </div>`).join('') + (list.length > versionLimit ? `<button class="btn more" id="moreVersions">Show more (${list.length - versionLimit})</button>` : '')
    || '<div class="empty">No versions match.</div>';
}
$('versionChips').addEventListener('click', (e) => {
  const c = e.target.closest('.chip');
  if (!c) return;
  versionFilter = c.dataset.type;
  versionLimit = 120;
  document.querySelectorAll('#versionChips .chip').forEach((x) => x.classList.toggle('active', x === c));
  renderVersions();
});
$('versionSearch').addEventListener('input', () => { versionLimit = 120; renderVersions(); });
$('versionList').addEventListener('click', async (e) => {
  if (e.target.closest('#moreVersions')) { versionLimit += 200; return renderVersions(); }
  const play = e.target.closest('[data-vplay]');
  const mk = e.target.closest('[data-vnew]');
  const id = play?.dataset.vplay || mk?.dataset.vnew;
  if (!id) return;
  // "Play" reuses an existing vanilla profile for that version when there is one.
  let p = play && profiles.find((x) => x.mcVersion === id && x.loader === 'vanilla');
  if (!p) p = await api.profiles.create({ name: `Minecraft ${id}`, mcVersion: id, loader: 'vanilla' });
  await loadProfiles();
  if (play) { showView('play'); launch(p.id); } else { showView('play'); openDrawer(p.id); }
});
async function loadVersions() {
  try {
    versionData = await api.versions.list();
    $('versionOptions').innerHTML = versionData.versions.filter((v) => v.type === 'release').map((v) => `<option value="${esc(v.id)}">`).join('');
    renderVersions();
    renderProfiles();
  } catch (e) {
    $('versionList').innerHTML = `<div class="empty">Couldn't load Mojang's manifest: ${esc(e.message)}</div>`;
  }
}

// ---------- Settings ----------
let cfg = null;
async function renderSettings() {
  cfg = await api.config.get();
  $('clientIdInput').value = cfg.spotifyClientId || '';
  $('msClientInput').value = cfg.msClientId || '';
  $('dataDir').textContent = cfg.dataDir;
  $('appVersion').textContent = `v${cfg.appVersion}`;
  if (cfg.keyMigrationFailed?.length) {
    toast('Some saved sign-ins could not be moved to the Apsis Client keychain entry. Please sign in again.', true);
  }
  $('optMedia').checked = cfg.mediaShortcuts;
  $('optPeek').checked = cfg.hudPeek;
  $('optHudLaunch').checked = cfg.hudAutoOpen;
  $('optFpsBoost').checked = cfg.fpsBoostDefault;
  renderLunar();
  const labels = { hud: 'Toggle Mini-HUD', next: 'Next track', previous: 'Previous track', toggle: 'Play / Pause' };
  const keys = { hud: '⌘⇧M', next: '⌘⇧→', previous: '⌘⇧←', toggle: '⌘⇧Space' };
  $('shortcutGrid').innerHTML = Object.keys(labels).map((k) => {
    const ok = cfg.shortcutState[k];
    return `<div class="shortcut ${ok ? '' : 'off'}" title="${ok ? 'Active' : 'Not registered (off, or another app owns it)'}"><span>${labels[k]}</span><kbd>${keys[k]}</kbd></div>`;
  }).join('');
  const javas = await api.java.list();
  $('javaList').innerHTML = javas.length
    ? javas.sort((a, b) => a.major - b.major).map((j) => `<span class="badge ${j.source === 'mojang' ? 'release' : 'loader'}">Java ${j.major} · ${j.arch} · ${j.source === 'mojang' ? 'Mojang' : "Lunar Client's Java"}</span>`).join('')
    : '<span class="muted">None yet. They download on first launch.</span>';
}
for (const [id, key] of [['optMedia', 'mediaShortcuts'], ['optPeek', 'hudPeek'], ['optHudLaunch', 'hudAutoOpen'], ['optFpsBoost', 'fpsBoostDefault']]) {
  $(id).addEventListener('change', async () => {
    await api.config.set({ [key]: $(id).checked });
    renderSettings();
  });
}

// ---------- Lunar import ----------
async function renderLunar() {
  try {
    const s = await api.lunar.scan();
    if (!s.found) {
      $('lunarScan').textContent = 'No Lunar Client data found on this Mac.';
      $('lunarImport').disabled = true;
    } else {
      const mods = Object.entries(s.mods).map(([v, n]) => `${v}: ${n}`).join(', ');
      $('lunarScan').innerHTML = `Found in <code>${esc(s.lunarDir)}</code> and <code>${esc(s.gameDir)}</code>: ${esc(s.options.join(', ') || 'no settings files')}, ${s.servers} servers, ${s.resourcepacks} resource packs, ${s.shaderpacks} shader packs${s.modProfile ? `, Lunar mod profile "${esc(s.modProfile)}"` : ''}.${mods ? `<br>Fabric mods by version: ${esc(mods)}.` : ''}`;
    }
  } catch (e) { $('lunarScan').textContent = `Couldn't scan: ${e.message}`; }
  renderLunarSummary(await api.lunar.last().catch(() => null));
}
function renderLunarSummary(sum) {
  if (!sum) { $('lunarSummary').innerHTML = ''; return; }
  const rows = sum.profiles.map((p) => {
    if (p.error || p.skippedReason) return `<li><b>${esc(p.name)}</b> <span class="muted">(${esc(p.mcVersion)} ${esc(p.loader)})</span>: ${esc(p.error || p.skippedReason)}</li>`;
    const parts = [];
    if (p.options) parts.push(`settings ${esc(p.options)}`);
    if (p.servers) parts.push(`${p.servers.added} new server${p.servers.added === 1 ? '' : 's'} (${p.servers.total} total)`);
    if (p.resourcepacks?.copied) parts.push(`${p.resourcepacks.copied} resource packs`);
    if (p.shaderpacks?.copied) parts.push(`${p.shaderpacks.copied} shader packs`);
    if (p.mods) parts.push(p.mods.none ? esc(p.mods.none) : `${p.mods.imported.length} mods${p.mods.skipped.length ? ` (${p.mods.skipped.length} skipped)` : ''}`);
    if (p.hud) parts.push(`Apsis modules: ${esc(p.hud.join(', '))}`);
    const skipped = p.mods?.skipped?.length ? `<details><summary class="muted small">Skipped mods</summary><ul class="small">${p.mods.skipped.map((k) => `<li>${esc(k.file)}: ${esc(k.reason)}</li>`).join('')}</ul></details>` : '';
    return `<li><b>${esc(p.name)}</b> <span class="muted">(${esc(p.mcVersion)} ${esc(p.loader)})</span>: ${parts.join(' · ') || 'nothing new'}${skipped}</li>`;
  }).join('');
  const notes = (sum.notes || []).map((n) => `<li class="muted">${esc(n)}</li>`).join('');
  $('lunarSummary').innerHTML = `<p class="small muted">Last import: ${new Date(sum.at).toLocaleString()}</p><ul class="lunar-list">${rows}${notes}</ul>`;
}
$('lunarImport').addEventListener('click', async () => {
  const btn = $('lunarImport');
  btn.disabled = true;
  btn.textContent = 'Importing…';
  try {
    const sum = await api.lunar.import();
    renderLunarSummary(sum);
    await loadProfiles();
    toast('Imported from Lunar Client');
  } catch (e) { toast(e.message, true); }
  btn.disabled = false;
  btn.textContent = 'Import from Lunar Client';
});

// ---------- Spotify Control Panel ----------
let musicTab = 'home';
function renderStatus() {
  const s = status || {};
  const ready = s.configured && s.loggedIn;
  $('connectCard').hidden = ready;
  $('musicMain').hidden = !ready;
  $('playerBar').hidden = !ready;
  if (!ready) $('playlistGrid').innerHTML = '';
  $('connectText').textContent = !s.configured
    ? 'Add your Spotify Developer Client ID in Settings, then sign in. No client secret is needed (PKCE).'
    : "Sign in to show what's playing and control playback.";
  $('connectBtn').textContent = s.configured ? 'Sign in with Spotify' : 'Open Settings';
  const premium = Boolean(s.premium);
  $('nowControls').hidden = !premium;
  $('freeMode').hidden = premium || !s.user;
  $('nowBar').classList.toggle('seekable', premium);
  $('reauthCard').hidden = !ready || Boolean(s.libraryAccess) || musicTab === 'search';
  const plan = s.user?.product === 'premium' || (premium && s.user?.product === 'unknown') ? 'Premium' : 'Free';
  $('musicSub').textContent = s.user ? `Signed in as ${s.user.name} · ${plan}` : 'Spotify, controlled through the Web API.';
  $('spotifyAccountInfo').textContent = s.user ? `${s.user.name} · ${plan}` : (s.loggedIn ? 'Signed in.' : 'Not signed in.');
  $('settingsLogin').hidden = Boolean(s.loggedIn);
  $('settingsLogout').hidden = !s.loggedIn;
  $('settingsLogin').disabled = !s.configured;
  $('redirectUri').textContent = s.redirectUri || '';
}

let volumeDragging = false;
function renderState() {
  const s = state;
  const item = s?.item;
  $('nowTitle').textContent = item ? item.name : 'Nothing playing';
  $('nowArtist').textContent = item ? item.artists : 'Start something in Spotify, or pick a song below.';
  $('nowAlbum').textContent = item?.album || '';
  $('nowDevice').textContent = s?.device ? s.device.name : 'No active device';
  $('pbTitle').textContent = item ? item.name : 'Nothing playing';
  $('pbArtist').textContent = item ? item.artists : (s?.device ? s.device.name : 'No active device');
  if (item?.art) {
    $('nowArt').src = item.art;
    $('nowBackdrop').style.backgroundImage = `url("${item.art}")`;
  } else {
    $('nowArt').removeAttribute('src');
    $('nowBackdrop').style.backgroundImage = '';
  }
  if (item?.artSmall) $('pbArt').src = item.artSmall; else $('pbArt').removeAttribute('src');
  const playing = Boolean(s?.isPlaying);
  $('playBtn').innerHTML = playing ? ICONS.pause : ICONS.play;
  $('shuffleBtn').classList.toggle('on', Boolean(s?.shuffle));
  const repeat = s?.repeat || 'off';
  $('repeatBtn').classList.toggle('on', repeat !== 'off');
  $('repeatBtn').innerHTML = repeat === 'track' ? ICONS.repeatOne : ICONS.repeat;
  $('repeatBtn').title = `Repeat: ${repeat === 'context' ? 'all' : repeat === 'track' ? 'this song' : 'off'}`;
  const vol = s?.device?.volume;
  const canVol = Boolean(status?.premium) && s?.device && s.device.canVolume !== false && vol != null;
  $('volumeWrap').classList.toggle('disabled', !canVol);
  if (canVol && !volumeDragging) $('volume').value = vol;
  $('volIcon').innerHTML = canVol && Number($('volume').value) === 0 ? ICONS.mute : ICONS.volume;
  $('freeBars').classList.toggle('playing', playing);
  $('nowDur').textContent = fmtTime(s?.durationMs || 0);
  $('miniPlayer').hidden = !item;
  if (item) {
    $('miniTitle').textContent = item.name;
    $('miniArtist').textContent = item.artists;
    if (item.artSmall) $('miniArt').src = item.artSmall;
    $('miniBars').classList.toggle('playing', playing);
  }
  markCurrentTrack();
  tickProgress();
}
function currentPosition() {
  if (!state?.item) return 0;
  const extra = state.isPlaying ? Date.now() - state.fetchedAt : 0;
  return Math.min(state.durationMs, state.progressMs + extra);
}
function tickProgress() {
  const pos = currentPosition();
  const dur = state?.durationMs || 0;
  $('nowFill').style.transform = `scaleX(${dur ? pos / dur : 0})`;
  $('nowPos').textContent = fmtTime(pos);
}
setInterval(() => { if (!document.hidden && state?.isPlaying) tickProgress(); }, 500);

async function command(name, arg) {
  try {
    await api.spotify.command(name, arg);
    return true;
  } catch { return false; /* shown via onError */ }
}
$('nowControls').addEventListener('click', (e) => {
  const b = e.target.closest('[data-cmd]');
  if (!b) return;
  if (state) {
    // Show the change at once; the next poll confirms it.
    if (b.dataset.cmd === 'toggle') state = { ...state, progressMs: currentPosition(), fetchedAt: Date.now(), isPlaying: !state.isPlaying };
    if (b.dataset.cmd === 'shuffle') state = { ...state, shuffle: !state.shuffle };
    if (b.dataset.cmd === 'repeat') {
      const order = ['off', 'context', 'track'];
      state = { ...state, repeat: order[(order.indexOf(state.repeat || 'off') + 1) % 3] };
    }
    renderState();
  }
  command(b.dataset.cmd);
});
$('nowBar').addEventListener('click', (e) => {
  if (!status?.premium || !state?.durationMs) return;
  const r = e.currentTarget.getBoundingClientRect();
  const ms = Math.max(0, Math.min(1, (e.clientX - r.left) / r.width)) * state.durationMs;
  state = { ...state, progressMs: ms, fetchedAt: Date.now() };
  tickProgress();
  command('seek', ms);
});
// Volume: follow the slider live, but send at most ~5 requests a second (Spotify rate limits).
let volTimer = null;
$('volume').addEventListener('input', () => {
  volumeDragging = true;
  $('volIcon').innerHTML = Number($('volume').value) === 0 ? ICONS.mute : ICONS.volume;
  if (volTimer) return;
  volTimer = setTimeout(() => { volTimer = null; command('volume', Number($('volume').value)); }, 200);
});
$('volume').addEventListener('change', () => {
  clearTimeout(volTimer); volTimer = null;
  const v = Number($('volume').value);
  if (state?.device) state = { ...state, device: { ...state.device, volume: v } };
  command('volume', v).finally(() => { volumeDragging = false; });
});

// Tabs
function setMusicTab(tab) {
  musicTab = tab;
  for (const b of $('musicTabs').querySelectorAll('button')) b.classList.toggle('active', b.dataset.tab === tab);
  for (const p of document.querySelectorAll('#view-music .music-pane')) p.hidden = p.dataset.pane !== tab;
  renderStatus();
  if (tab === 'home') loadPlaylists();
  if (tab === 'liked') loadLiked();
  if (tab === 'search') $('musicSearch').focus();
}
$('musicTabs').addEventListener('click', (e) => {
  const b = e.target.closest('button[data-tab]');
  if (b) setMusicTab(b.dataset.tab);
});

function trackRow(t, i, context) {
  return `<button class="track" data-uri="${esc(t.uri)}" data-context="${esc(context || '')}" title="Play ${esc(t.name)}">
    <span class="num">${i + 1}</span>
    ${t.image ? `<img src="${esc(t.image)}" alt="" loading="lazy" />` : `<div class="ph"></div>`}
    <div style="min-width:0"><div class="t-name">${esc(t.name)}${t.explicit ? '<span class="explicit">E</span>' : ''}</div><div class="t-artist">${esc(t.artists)}</div></div>
    <div class="t-album">${esc(t.album || '')}</div>
    <span class="t-time">${fmtTime(t.durationMs || 0)}</span>
  </button>`;
}
function markCurrentTrack() {
  const uri = state?.item?.uri;
  for (const el of document.querySelectorAll('#view-music .track')) el.classList.toggle('current', Boolean(uri) && el.dataset.uri === uri);
}
async function playTrack(uri, context, label) {
  if (!status?.premium) return toast('Spotify Premium is needed to start songs from Apsis.', true);
  if (await command('playTrack', { uri, context: context || undefined })) toast(`Playing ${label}`);
}

// Liked Songs (infinite scroll)
const liked = { items: [], next: 0, total: null, loading: false, error: null, loadedAt: 0 };
async function loadLiked(reset = false) {
  if (!status?.loggedIn) return;
  if (!status.libraryAccess) {
    $('likedList').innerHTML = '';
    $('likedFoot').textContent = 'Sign in again (button above) to load your Liked Songs.';
    return;
  }
  if (reset || Date.now() - liked.loadedAt > 10 * 60 * 1000) Object.assign(liked, { items: [], next: 0, total: null, error: null });
  if (liked.items.length && !reset && liked.next == null) return renderLiked();
  if (!liked.items.length) await loadMoreLiked();
  else renderLiked();
}
async function loadMoreLiked() {
  if (liked.loading || liked.next == null) return;
  liked.loading = true;
  $('likedFoot').textContent = 'Loading…';
  try {
    const page = await api.spotify.liked(liked.next);
    liked.items.push(...page.items);
    liked.next = page.next;
    liked.total = page.total;
    liked.loadedAt = liked.loadedAt || Date.now();
    liked.error = null;
  } catch (e) {
    liked.error = e.message;
  }
  liked.loading = false;
  renderLiked();
}
function renderLiked() {
  const start = $('likedList').children.length;
  if (start > liked.items.length || start === 0) $('likedList').innerHTML = liked.items.map((t, i) => trackRow(t, i, 'liked')).join('');
  else $('likedList').insertAdjacentHTML('beforeend', liked.items.slice(start).map((t, i) => trackRow(t, start + i, 'liked')).join(''));
  $('likedTitle').textContent = liked.total != null ? `Liked Songs · ${liked.total.toLocaleString()}` : 'Liked Songs';
  $('likedFoot').textContent = liked.error ? `Couldn't load Liked Songs: ${liked.error}`
    : liked.next != null ? (liked.loading ? 'Loading…' : '') : (liked.items.length ? 'That\u2019s everything.' : 'No Liked Songs yet.');
  markCurrentTrack();
}
$('likedList').addEventListener('click', (e) => {
  const b = e.target.closest('.track');
  if (b) playTrack(b.dataset.uri, 'liked', b.querySelector('.t-name').textContent);
});
$('refreshLiked').addEventListener('click', () => loadLiked(true));
$('view-music').addEventListener('scroll', (e) => {
  const v = e.currentTarget;
  if (musicTab === 'liked' && v.scrollTop + v.clientHeight > v.scrollHeight - 600) loadMoreLiked();
});

// Search (debounced; stale answers are dropped)
let searchSeq = 0, searchTimer = null;
$('musicSearch').addEventListener('input', () => {
  if (musicTab !== 'search') setMusicTab('search');
  clearTimeout(searchTimer);
  searchTimer = setTimeout(runSearch, 300);
});
$('musicSearch').addEventListener('keydown', (e) => {
  if (e.key === 'Enter') { clearTimeout(searchTimer); runSearch(); }
  if (e.key === 'Escape') { $('musicSearch').value = ''; runSearch(); }
});
async function runSearch() {
  const q = $('musicSearch').value.trim();
  const seq = ++searchSeq;
  const box = $('searchResults');
  if (!q) { box.innerHTML = '<div class="empty">Type to search Spotify.</div>'; return; }
  box.innerHTML = '<div class="empty">Searching…</div>';
  try {
    const r = await api.spotify.search(q);
    if (seq !== searchSeq) return;
    const card = (x, sub) => `<button class="playlist" data-uri="${esc(x.uri)}" title="${esc(x.name)}">
        ${x.image ? `<img src="${esc(x.image)}" alt="" loading="lazy" />` : `<div class="ph">${ICONS.music}</div>`}
        <div class="pl-name">${esc(x.name)}</div><div class="pl-sub">${esc(sub)}</div></button>`;
    box.innerHTML = [
      r.tracks.length ? `<div class="section-row"><h2 class="section-title">Songs</h2></div><div class="track-list">${r.tracks.map((t, i) => trackRow(t, i, '')).join('')}</div>` : '',
      r.playlists.length ? `<div class="section-row"><h2 class="section-title">Playlists</h2></div><div class="results-grid">${r.playlists.map((p) => card(p, p.owner ? `By ${p.owner}` : 'Playlist')).join('')}</div>` : '',
      r.albums.length ? `<div class="section-row"><h2 class="section-title">Albums</h2></div><div class="results-grid">${r.albums.map((a) => card(a, [a.year, a.artists].filter(Boolean).join(' · '))).join('')}</div>` : '',
    ].join('') || `<div class="empty">No results for \u201c${esc(q)}\u201d.</div>`;
    markCurrentTrack();
  } catch (e) {
    if (seq === searchSeq) box.innerHTML = `<div class="empty">Search failed: ${esc(e.message)}</div>`;
  }
}
$('searchResults').addEventListener('click', async (e) => {
  const t = e.target.closest('.track');
  if (t) return playTrack(t.dataset.uri, null, t.querySelector('.t-name').textContent);
  const c = e.target.closest('.playlist');
  if (!c) return;
  if (!status?.premium) return toast('Spotify Premium is needed to start music from Apsis.', true);
  if (await command('playContext', c.dataset.uri)) toast(`Playing ${c.title}`);
});

let playlistsLoaded = false;
async function loadPlaylists(force = false) {
  if (!status?.loggedIn || (playlistsLoaded && !force)) return;
  try {
    const lists = await api.spotify.playlists();
    playlistsLoaded = true;
    $('playlistGrid').innerHTML = lists.map((p) => `
      <button class="playlist" data-uri="${esc(p.uri)}" data-url="${esc(p.url || '')}" title="${esc(p.name)}">
        ${p.image ? `<img src="${esc(p.image)}" alt="" loading="lazy" />` : `<div class="ph">${ICONS.music}</div>`}
        <div class="pl-name">${esc(p.name)}</div>
        <div class="pl-sub">${esc(p.owner || '')}${p.tracks != null ? ` · ${p.tracks} tracks` : ''}</div>
      </button>`).join('') || '<div class="empty">No playlists found.</div>';
  } catch (e) {
    $('playlistGrid').innerHTML = `<div class="empty">Couldn't load playlists: ${esc(e.message)}</div>`;
  }
}
$('playlistGrid').addEventListener('click', async (e) => {
  const b = e.target.closest('.playlist');
  if (!b) return;
  if (status?.premium) {
    if (await command('playContext', b.dataset.uri)) toast(`Playing ${b.title}`);
  } else if (b.dataset.url) {
    api.spotify.openUrl(b.dataset.url);
  }
});
$('refreshPlaylists').addEventListener('click', () => loadPlaylists(true));
$('reauthBtn').addEventListener('click', () => spotifyLogin());
async function spotifyLogin() {
  $('settingsError').hidden = true;
  try {
    toast('Finish signing in in your browser…');
    await api.spotify.login();
    toast('Spotify connected');
    playlistsLoaded = false;
    liked.loadedAt = 0;
    setMusicTab(musicTab);
  } catch (e) {
    $('settingsError').textContent = e.message;
    $('settingsError').hidden = false;
    toast(e.message, true);
  }
}
$('connectBtn').addEventListener('click', () => (status?.configured ? spotifyLogin() : showView('settings')));
$('settingsLogin').addEventListener('click', spotifyLogin);
$('settingsLogout').addEventListener('click', () => { playlistsLoaded = false; api.spotify.logout(); });
$('openSpotify').addEventListener('click', () => api.spotify.openApp());
$('freeOpen').addEventListener('click', () => api.spotify.openApp());
$('miniPlayer').addEventListener('click', () => showView('music'));
$('saveClientId').addEventListener('click', async () => {
  $('settingsError').hidden = true;
  try {
    await api.config.setClientId($('clientIdInput').value);
    toast('Client ID saved');
  } catch (e) {
    $('settingsError').textContent = e.message;
    $('settingsError').hidden = false;
  }
});
$('redirectUri').addEventListener('click', () => {
  navigator.clipboard.writeText($('redirectUri').textContent).then(() => toast('Redirect URI copied'));
});
api.spotify.onError((e) => toast(e.message, true));
api.spotify.onNotice((msg) => toast(msg));

// ---------- Discord ----------
let discordStatus = null;
const DISCORD_TEXT = {
  off: 'Off. Turn on Rich Presence (or connect voice) to use Discord.',
  'no-client-id': 'Needs a Discord application ID (see below).',
  'not-running': "Discord isn't running. Apsis connects as soon as you open it.",
  connecting: 'Connecting to Discord…',
  error: 'Could not connect to Discord.',
};
function renderDiscord(st = discordStatus) {
  if (!st) return;
  discordStatus = st;
  const connected = st.connection === 'connected';
  $('discordDot').className = `status-dot ${connected ? 'ok' : st.connection === 'connecting' ? 'warn' : st.connection === 'error' ? 'bad' : ''}`;
  $('discordStatus').textContent = connected ? `Connected to Discord${st.user ? ` as ${st.user}` : ''}.` : (st.connection === 'error' && st.error) || DISCORD_TEXT[st.connection] || '';
  $('discordActivity').hidden = !st.activity;
  $('discordActivity').textContent = st.activity ? `Showing: ${st.activity}` : '';
  $('discordPresence').checked = st.presenceEnabled;
  $('discordHideServer').checked = st.hideServer;
  $('discordSpotify').checked = st.showSpotify;
  $('discordHideServer').disabled = $('discordSpotify').disabled = !st.presenceEnabled;
  if (document.activeElement !== $('discordIdInput')) $('discordIdInput').value = st.clientId || '';
  $('discordIdHint').textContent = st.usingDefault ? "(empty: using Apsis Client's built-in one)" : '';
  $('discordRedirect').textContent = st.redirectUri;
  if (!st.clientId && !st.hasDefaultClientId) $('discordHelp').open = true;
  const voice = st.voice;
  $('discordVoiceInfo').textContent = voice === 'ok' ? 'Voice controls are on: Mute, Deafen and who is talking show up in game.'
    : voice === 'authorizing' ? 'Discord is asking you to allow Apsis Client. Check the Discord window.'
      : voice === 'error' ? (st.voiceError || 'Voice controls failed.')
        : 'Voice controls (Mute, Deafen, who is talking in game) are off. Discord only allows them for an application you own.';
  $('discordVoiceInfo').classList.toggle('error-text', voice === 'error');
  $('discordAuthorize').hidden = voice === 'ok';
  $('discordAuthorize').disabled = voice === 'authorizing' || !(st.clientId || st.hasDefaultClientId);
  $('discordAuthorize').textContent = voice === 'authorizing' ? 'Waiting for Discord…' : voice === 'error' ? 'Try again' : 'Connect voice';
  $('discordVoiceOff').hidden = voice !== 'ok';
}
async function discordSet(patch) {
  $('discordError').hidden = true;
  try {
    renderDiscord(await api.discord.set(patch));
    return true;
  } catch (e) {
    $('discordError').textContent = e.message;
    $('discordError').hidden = false;
    return false;
  }
}
$('discordPresence').addEventListener('change', () => discordSet({ presence: $('discordPresence').checked }));
$('discordHideServer').addEventListener('change', () => discordSet({ hideServer: $('discordHideServer').checked }));
$('discordSpotify').addEventListener('change', () => discordSet({ showSpotify: $('discordSpotify').checked }));
$('saveDiscordId').addEventListener('click', async () => {
  if (await discordSet({ clientId: $('discordIdInput').value })) toast('Discord application ID saved');
});
$('discordPortal').addEventListener('click', (e) => { e.preventDefault(); api.discord.openPortal(); });
$('discordRedirect').addEventListener('click', () => {
  navigator.clipboard.writeText($('discordRedirect').textContent).then(() => toast('Redirect copied'));
});
$('discordAuthorize').addEventListener('click', async () => {
  $('discordError').hidden = true;
  try {
    await api.discord.authorize();
    toast('Discord voice controls connected');
  } catch (e) {
    $('discordError').textContent = e.message;
    $('discordError').hidden = false;
  }
});
$('discordVoiceOff').addEventListener('click', () => api.discord.disconnectVoice());

// ---------- HUD toggle ----------
$('hudToggle').addEventListener('click', () => api.hud.toggle());
api.hud.onVisibility((v) => $('hudSwitch').classList.toggle('on', v));

// ---------- boot ----------
(async function init() {
  hydrateIcons();
  api.discord.onStatus(renderDiscord);
  api.discord.status().then(renderDiscord).catch(() => {});
  $('hudSwitch').classList.toggle('on', await api.hud.visible());
  api.spotify.onStatus((s) => { status = s; renderStatus(); });
  api.spotify.onState((s) => { state = s; renderState(); });
  // The account first: one failing panel must never leave the sign-in chip and banner blank.
  account = await api.account.status();
  renderAccount();
  status = await api.spotify.status();
  state = await api.spotify.state();
  try { renderStatus(); renderState(); } catch (e) { console.error('Spotify panel:', e); }
  gameStatus = await api.game.status();
  await loadProfiles();
  loadVersions();
})();

// ---------- Updates ----------
function renderUpdate(s) {
  const busy = ['downloading', 'installing'].includes(s.status);
  const pending = Boolean(s.version) && s.status !== 'current' && s.status !== 'checking';
  $('updateBanner').hidden = !pending;
  if (pending) {
    $('updateTitle').textContent = s.status === 'installing' ? `Installing ${s.version}…` : `Apsis Client ${s.version} is out.`;
    $('updateText').textContent = s.error || (s.status === 'downloading' ? `Downloading… ${s.progress}%`
      : s.status === 'installing' ? 'Apsis closes and opens again by itself.'
        : s.status === 'downloaded' ? 'Downloaded. Unzip it over your current Apsis folder.' : s.notes);
    $('updateInstall').hidden = s.mode === 'none' || s.status === 'downloaded';
    $('updateInstall').disabled = busy;
    $('updateInstall').textContent = s.error ? 'Try again' : s.mode === 'download' ? 'Download' : 'Update now';
  }
  $('updateStatus').textContent = {
    off: "Updates aren't set up in this copy.",
    checking: 'Checking for updates…',
    current: 'You have the latest version.',
    error: s.error,
  }[s.status] || (pending ? `Version ${s.version} is available.` : '');
  $('updateCheck').hidden = s.status === 'off';
  $('updateCheck').disabled = busy || s.status === 'checking';
}
api.updates.onState(renderUpdate);
api.updates.state().then(renderUpdate).catch(() => {});
$('updateCheck').addEventListener('click', () => api.updates.check().then(renderUpdate));
$('updateInstall').addEventListener('click', () => api.updates.install().catch((e) => toast(e.message, true)));

// ---------- Friends ----------
let fr = null; // friends state from the main process
let chatWith = null;
let friendsOpen = false;
const faceColor = (id) => `hsl(${[...id].reduce((h, c) => (h * 31 + c.charCodeAt(0)) % 9973, 7) * 137 % 360} 45% 42%)`;
const friendStatus = (f) => (f.state === 'received' ? 'Wants to be friends' : f.state === 'sent' ? 'Request sent'
  : f.status === 'ingame' ? ['Minecraft', f.version, f.activity && `· ${f.activity}`].filter(Boolean).join(' ')
    : f.status === 'online' ? 'In the launcher' : f.seen ? `Offline, last seen ${fmtAgo(Date.parse(f.seen))}` : 'Offline');
const friendRow = (f, actions = '') => `<${actions ? 'div' : 'button'} class="friend ${f.id === chatWith ? 'active' : ''}" data-friend="${esc(f.id)}">
  <span class="face" style="background:${faceColor(f.username)}">${esc(f.username[0].toUpperCase())}${f.state === 'friend' ? `<i class="${esc(f.status)}"></i>` : ''}</span>
  <span class="who"><span>${esc(f.username)}</span><small>${esc(friendStatus(f))}</small></span>
  ${f.unread ? `<span class="nav-count">${f.unread}</span>` : ''}${actions}</${actions ? 'div' : 'button'}>`;

function renderFriends(s = fr) {
  if (!s) return;
  fr = s;
  const waiting = s.friends.filter((f) => f.state === 'received');
  const badge = s.friends.reduce((n, f) => n + f.unread, 0) + waiting.length;
  $('friendsBadge').hidden = !badge;
  $('friendsBadge').textContent = badge > 99 ? '99+' : badge;
  const known = Boolean(s.me);
  $('friendsMe').hidden = !known;
  const mc = account.active?.name; // your name here is your Minecraft name
  $('friendsSetup').hidden = s.status !== 'needs-name';
  $('friendsSetupTitle').textContent = mc ? `Join as ${mc}` : 'Sign in to use Friends';
  $('friendsSetupText').textContent = mc ? 'Friends find you by your Minecraft username or by your friend code.' : 'Your name in Friends is your Minecraft username, so sign in with your Microsoft account first.';
  $('friendsJoin').textContent = mc ? 'Join Friends' : 'Sign in with Microsoft';
  const mine = s.me?.username.toLowerCase().replace(/_[2-9]$/, ''), name = mc?.toLowerCase();
  $('friendsRename').hidden = !mc || !known || s.me.username.toLowerCase() === name || (mine !== s.me.username.toLowerCase() && name.startsWith(mine));
  $('friendsRename').textContent = `Change name to ${mc}`;
  $('friendsMain').hidden = !known;
  const note = s.status === 'error' ? s.error : s.status === 'connecting' ? 'Connecting…'
    : s.mode === 'demo' ? "Offline demo with made-up friends. To use it for real, add your Supabase address and key in src/config.js (see docs/DEVELOPMENT.md)." : '';
  $('friendsNote').hidden = !note;
  $('friendsNote').textContent = note;
  if (!known) return;
  $('friendsSub').textContent = `You're ${s.me.username}.`;
  $('friendsCode').textContent = `Friend code: ${s.me.code}`;
  $('friendsHideServer').checked = s.hideServer;
  const online = s.friends.filter((f) => f.state === 'friend' && f.status !== 'offline');
  const offline = s.friends.filter((f) => f.state === 'friend' && f.status === 'offline');
  const sent = s.friends.filter((f) => f.state === 'sent');
  const group = (title, list, actions) => (list.length ? `<h4>${title} (${list.length})</h4>${list.map((f) => friendRow(f, actions)).join('')}` : '');
  $('friendsList').innerHTML = group('Requests', waiting, '<button class="btn small primary" data-act="accept">Accept</button><button class="btn small" data-act="remove">Decline</button>')
    + group('Online', online) + group('Offline', offline) + group('Waiting for an answer', sent, '<button class="btn small" data-act="remove">Cancel</button>')
    || '<p class="muted" style="padding:14px 4px">No friends yet. Add someone above, or give them your friend code.</p>';
  const f = s.friends.find((x) => x.id === chatWith && x.state === 'friend');
  if (!f) chatWith = null;
  $('chatPane').hidden = !f;
  $('chatEmpty').hidden = Boolean(f);
  if (f) {
    $('chatName').textContent = f.username;
    $('chatStatus').textContent = friendStatus(f);
    $('chatInput').placeholder = `Message ${f.username}`;
  }
}
function renderChat({ id, messages }) {
  if (id !== chatWith) return;
  const log = $('chatLog');
  const atEnd = log.scrollHeight - log.scrollTop - log.clientHeight < 40 || !log.children.length;
  log.innerHTML = messages.length
    ? messages.map((m) => `<div class="msg ${m.mine ? 'mine' : ''}">${esc(m.body)}<time>${esc(new Date(m.at).toLocaleString([], { dateStyle: 'short', timeStyle: 'short' }))}</time></div>`).join('')
    : '<div class="none">No messages yet. Say hi!</div>';
  if (atEnd || messages.at(-1)?.mine) log.scrollTop = log.scrollHeight;
}
async function openChat(id) {
  chatWith = id;
  disarmRemove();
  $('chatLog').innerHTML = '';
  renderFriends();
  try {
    renderChat({ id, messages: await api.friends.open(id) });
    $('chatInput').focus();
  } catch (e) { toast(e.message, true); }
}
/** Messages only count as read while the chat is really on screen. */
function friendsVisible(on) {
  friendsOpen = on;
  if (!on || document.hidden) api.friends.close().catch(() => {});
  else if (chatWith) openChat(chatWith);
}
document.addEventListener('visibilitychange', () => friendsVisible(friendsOpen));
$('friendsList').addEventListener('click', async (e) => {
  const row = e.target.closest('[data-friend]');
  if (!row) return;
  const act = e.target.closest('[data-act]')?.dataset.act;
  if (!act) { if (row.tagName === 'BUTTON') openChat(row.dataset.friend); return; }
  try { await api.friends[act](row.dataset.friend); } catch (err) { toast(err.message, true); }
});
$('friendsAdd').addEventListener('submit', async (e) => {
  e.preventDefault();
  try {
    const r = await api.friends.add($('friendsHandle').value);
    $('friendsHandle').value = '';
    toast(r === 'accepted' ? "You're now friends!" : 'Request sent');
  } catch (err) { toast(err.message, true); }
});
$('chatForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  const text = $('chatInput').value.trim();
  if (!text || !chatWith) return;
  $('chatInput').value = '';
  try { await api.friends.send(chatWith, text); } catch (err) { $('chatInput').value = text; toast(err.message, true); }
});
let removeTimer;
function disarmRemove() { clearTimeout(removeTimer); $('chatRemove').dataset.armed = ''; $('chatRemove').textContent = 'Remove friend'; }
$('chatRemove').addEventListener('click', async () => {
  if (!$('chatRemove').dataset.armed) {
    $('chatRemove').dataset.armed = '1';
    $('chatRemove').textContent = 'Click again to remove';
    removeTimer = setTimeout(disarmRemove, 4000);
    return;
  }
  disarmRemove();
  try { await api.friends.remove(chatWith); } catch (err) { toast(err.message, true); }
});
async function joinFriends(btn) {
  if (!account.active) return msLogin();
  $('friendsNameError').hidden = true;
  btn.disabled = true;
  try {
    const s = await api.friends.join();
    renderFriends(s);
    if (s.me && s.me.username.toLowerCase() !== account.active.name.toLowerCase()) toast(`Someone already uses ${account.active.name} in Friends, so you're ${s.me.username}.`);
  } catch (err) {
    if ($('friendsSetup').hidden) toast(err.message, true);
    else { $('friendsNameError').textContent = err.message; $('friendsNameError').hidden = false; }
  } finally { btn.disabled = false; }
}
for (const id of ['friendsJoin', 'friendsRename']) $(id).addEventListener('click', (e) => joinFriends(e.currentTarget));
$('friendsCode').addEventListener('click', () => navigator.clipboard.writeText(fr.me.code).then(() => toast('Friend code copied')));
$('friendsHideServer').addEventListener('change', () => api.friends.setHideServer($('friendsHideServer').checked).then(renderFriends));
api.friends.onState(renderFriends);
api.friends.onChat(renderChat);
api.friends.onShow(() => showView('friends'));
api.friends.state().then(renderFriends).catch(() => {});
setEdition(localStorage.getItem('edition'));
