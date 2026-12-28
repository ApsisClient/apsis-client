const q = new URLSearchParams(location.search);
for (const id of ['title', 'text']) document.getElementById(id).textContent = q.get(id) || '';
