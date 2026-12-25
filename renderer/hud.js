const api = window.companion;
const $ = (id) => document.getElementById(id);
let state = null;
let premium = false;

document.querySelectorAll('[data-icon]').forEach((el) => { el.outerHTML = ICONS[el.dataset.icon] || ''; });

const fmt = (ms) => {
  const s = Math.max(0, Math.floor(ms / 1000));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
};

function position() {
  if (!state?.item) return 0;
  return Math.min(state.durationMs, state.progressMs + (state.isPlaying ? Date.now() - state.fetchedAt : 0));
}

function tick() {
  const dur = state?.durationMs || 0;
  const pos = position();
  $('fill').style.transform = `scaleX(${dur ? pos / dur : 0})`;
  $('time').textContent = fmt(pos);
}

let lastArt = null;
function render() {
  const item = state?.item;
  $('title').textContent = item ? item.name : 'Nothing playing';
  $('artist').textContent = item ? item.artists : 'Start something in Spotify';
  const art = item?.artSmall || item?.art || null;
  if (art !== lastArt) {
    lastArt = art;
    if (art) $('art').src = art;
    else $('art').removeAttribute('src');
  }
  $('controls').hidden = !premium;
  $('free').hidden = premium || !item;
  $('bars').classList.toggle('playing', Boolean(state?.isPlaying));
  $('play').innerHTML = state?.isPlaying ? ICONS.pause : ICONS.play;
  tick();
}

// Only repaint while visible and playing — keeps the HUD idle over the game.
setInterval(() => { if (!document.hidden && state?.isPlaying) tick(); }, 1000);

document.querySelector('.controls').addEventListener('click', async (e) => {
  const b = e.target.closest('[data-cmd]');
  if (!b) return;
  if (b.dataset.cmd === 'toggle' && state) {
    state = { ...state, progressMs: position(), fetchedAt: Date.now(), isPlaying: !state.isPlaying };
    render();
  }
  try { await api.spotify.command(b.dataset.cmd); } catch { /* shown via onError */ }
});

api.spotify.onState((s) => { state = s; if (!flashing) render(); });

// Show command errors / notices in place of the artist line for a moment.
let flashing = null;
function flash(msg, isError) {
  clearTimeout(flashing);
  $('artist').textContent = msg;
  $('artist').style.color = isError ? 'var(--danger)' : 'var(--spotify)';
  flashing = setTimeout(() => { flashing = null; $('artist').style.color = ''; render(); }, 3500);
}
api.spotify.onError((e) => flash(e.message, true));
api.spotify.onNotice((msg) => flash(msg, false));
api.spotify.onStatus((s) => {
  premium = Boolean(s.premium);
  if (!s.loggedIn) {
    state = null;
    render();
    $('artist').textContent = s.configured ? 'Sign in to Spotify in the main window' : 'Connect Spotify in the main window';
  } else {
    render();
  }
});

(async () => {
  const s = await api.spotify.status();
  premium = Boolean(s.premium);
  state = await api.spotify.state();
  render();
  if (!s.loggedIn) $('artist').textContent = s.configured ? 'Sign in to Spotify in the main window' : 'Connect Spotify in the main window';
})();
