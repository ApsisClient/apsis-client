// The Apsis menu over Bedrock (⌘⇧B, or the key the player set).
const api = window.companion;
const $ = (id) => document.getElementById(id);
let state = null;
let problem = '';
const cards = window.bedModules({
  presets: $('bedPresets'), modules: $('bedModules'), filter: $('bedFilter'),
  change: async (id, value) => { try { problem = ''; draw(await api.bedrock.customise(id, value)); } catch (e) { problem = e.message; draw(state, true); } },
  setKey: async (id, key) => { try { problem = ''; draw(await api.bedrock.setKey(id, key)); } catch (e) { problem = e.message; draw(state, true); } },
  pickingKey: (on) => api.bedrock.pickingKey(on),
});
function draw(b, force) {
  state = b;
  cards.draw(b, force);
  $('note').textContent = problem || (b.again
    ? 'Quit from inside the game when you are ready. Apsis then opens it again with your changes.'
    : 'Overlay modules change right away. The others need the game to open again.');
  $('again').textContent = b.again ? "Don't reopen" : 'Reopen when I quit';
}
$('again').addEventListener('click', async () => draw(await api.bedrock.reopen(!state.again)));
$('close').addEventListener('click', () => api.bedrock.closeMenu());
addEventListener('keydown', (e) => { if (e.key === 'Escape') api.bedrock.closeMenu(); });
api.bedrock.onState((b) => draw(b));
api.bedrock.state().then((b) => draw(b));
