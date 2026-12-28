// Clock and play time over Bedrock. Redraws once a second and only when the text changes.
const $ = (id) => document.getElementById(id);
let state = null;
const put = (el, text) => { if (el.textContent !== text) el.textContent = text; };
function draw() {
  if (!state?.game) return;
  const on = (id) => Boolean(state.custom.modules.find((m) => m.id === id).value);
  $('clock').hidden = !on('clock');
  $('played').hidden = !on('playtime');
  put($('clock'), new Date().toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' }));
  const s = Math.max(0, Math.floor((Date.now() - state.game.startedAt) / 1000)), two = (n) => String(n).padStart(2, '0');
  put($('time'), `${Math.floor(s / 3600)}:${two(Math.floor(s / 60) % 60)}:${two(s % 60)}`);
}
window.companion.bedrock.onState((b) => { state = b; draw(); });
window.companion.bedrock.state().then((b) => { state = b; draw(); });
setInterval(draw, 1000);
