(() => {
  'use strict';
  const $ = (id) => document.getElementById(id);
  const hostIsLocal = ['127.0.0.1', 'localhost'].includes(location.hostname);
  const tokenKey = `gen-jarvis-token:${location.host}`;
  let token = localStorage.getItem(tokenKey) || '';
  let statusTimer = 0;
  let greeted = false;

  const escapeHtml = (value) => String(value ?? '').replace(/[&<>"']/g, (c) => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const setState = (state, label) => {
    $('orbStage').dataset.state = state;
    $('stateLabel').textContent = label;
    $('stateLed').classList.toggle('online', state === 'idle');
  };
  const showPair = (message = '') => {
    $('pairCard').classList.remove('hidden');
    $('panel').classList.add('hidden');
    $('detailView').classList.add('hidden');
    $('pairError').textContent = message;
    $('liveDot').classList.remove('online');
    $('connectionLabel').textContent = 'Eşleştirme gerekli';
  };
  const showPanel = () => {
    $('pairCard').classList.add('hidden');
    $('panel').classList.remove('hidden');
    $('liveDot').classList.add('online');
    $('connectionLabel').textContent = 'Telefonla güvenli bağlantı';
  };
  async function api(path, options = {}) {
    const headers = {'Content-Type':'application/json', ...(options.headers || {})};
    if (token) headers.Authorization = `Bearer ${token}`;
    const response = await fetch(path, {...options, headers, cache:'no-store'});
    let data = {};
    try { data = await response.json(); } catch (_) { /* non-JSON error */ }
    if (response.status === 401 && path !== '/api/pair') {
      token = ''; localStorage.removeItem(tokenKey); showPair('Oturum geçersiz. PIN ile yeniden eşleştir.');
    }
    if (!response.ok) throw new Error(data.message || `HTTP ${response.status}`);
    return data;
  }
  function addHistory(command, answer) {
    const items = JSON.parse(localStorage.getItem('gen-jarvis-history') || '[]');
    items.unshift({command, answer, at:Date.now()});
    items.splice(30);
    localStorage.setItem('gen-jarvis-history', JSON.stringify(items));
    renderHistory();
  }
  function renderHistory() {
    const items = JSON.parse(localStorage.getItem('gen-jarvis-history') || '[]');
    $('history').innerHTML = items.length ? items.map((item) => `<li><strong>${new Date(item.at).toLocaleTimeString('tr-TR',{hour:'2-digit',minute:'2-digit'})} · KOMUT</strong>${escapeHtml(item.command)}<br><span>${escapeHtml(item.answer)}</span></li>`).join('') : '<li class="empty">Henüz komut yok.</li>';
  }
  async function connectWithPin(pin, device = navigator.userAgent.slice(0, 56)) {
    const result = await api('/api/pair', {method:'POST', body:JSON.stringify({pin, device})});
    token = result.token;
    localStorage.setItem(tokenKey, token);
    showPanel();
    await refreshStatus();
  }
  async function tryLocalPairing() {
    if (!hostIsLocal) return;
    try {
      const local = await fetch('/api/local/pairing', {cache:'no-store'});
      if (!local.ok) return;
      const data = await local.json();
      $('localPin').textContent = data.pin;
      $('pinExpiry').textContent = `PIN ${new Date(data.expiresAt).toLocaleTimeString('tr-TR',{hour:'2-digit',minute:'2-digit'})} saatine kadar geçerli`;
      $('localPinBox').classList.remove('hidden');
      if (!token) await connectWithPin(data.pin, 'Telefon uygulaması');
    } catch (_) { /* service is still starting */ }
  }
  async function refreshStatus() {
    if (!token) return;
    try {
      const data = await api('/api/status');
      showPanel();
      $('networkValue').textContent = data.networkConnected ? `Bağlı · ${data.networkType}` : 'Bağlı değil';
      $('ipValue').textContent = data.localIp || 'Bulunamadı';
      $('batteryValue').textContent = data.batteryPercent >= 0 ? `${data.batteryPercent}%` : 'Bilinmiyor';
      $('serverValue').textContent = data.server?.running ? `Çalışıyor · ${data.server.port}` : 'Kapalı';
      $('dataValue').textContent = `${data.notesCount} / ${data.remindersCount}`;
      $('deviceName').textContent = data.model || 'Telefon';
      $('devicesValue').innerHTML = data.devices?.length ? data.devices.map(d => `<span class="device-chip">${escapeHtml(d.name)}</span>`).join('') : 'Henüz başka cihaz eşleşmedi.';
      if (!greeted && hostIsLocal && window.JarvisNative?.speak) {
        greeted = true;
        window.JarvisNative.speak('Sistem hazır sahip.');
      }
    } catch (error) {
      if (!token) showPair();
      $('connectionLabel').textContent = 'Telefon yanıt vermiyor';
      $('liveDot').classList.remove('online');
    }
  }
  async function sendCommand(raw) {
    const text = raw.trim();
    if (!text) return;
    $('commandInput').value = '';
    $('answer').textContent = 'Komut yerel kural motorunda işleniyor…';
    setState('thinking', 'İŞLİYOR');
    try {
      const result = await api('/api/command', {method:'POST', body:JSON.stringify({text})});
      const responseText = result.message || 'İşlem yanıtı alındı.';
      $('answer').textContent = responseText;
      addHistory(text, responseText);
      if (result.notes) renderNotes(result.notes);
      if (hostIsLocal && result.ok && window.JarvisNative?.speak) {
        setState('speaking', 'YANITLIYOR');
        window.JarvisNative.speak(responseText);
      }
      await refreshStatus();
    } catch (error) {
      $('answer').textContent = error.message;
      addHistory(text, error.message);
    } finally { setState('idle', 'BEKLEMEDE'); }
  }
  function openDetail(title, eyebrow, html) {
    $('detailTitle').textContent = title;
    $('detailEyebrow').textContent = eyebrow;
    $('detailContent').innerHTML = html;
    $('panel').classList.add('hidden');
    $('detailView').classList.remove('hidden');
  }
  function renderNotes(items) {
    const html = items.length ? `<ul class="detail-list">${items.map(n => `<li>${escapeHtml(n.text)}<small>#${n.id} · ${new Date(n.createdAt).toLocaleString('tr-TR')}</small></li>`).join('')}</ul>` : '<p class="muted">Henüz kayıtlı not yok.</p>';
    openDetail('Notlar', 'TELEFONDA SAKLANIR', html);
  }
  async function openView(view) {
    if (!token) return;
    try {
      if (view === 'notes') { const data = await api('/api/notes'); renderNotes(data.notes || []); }
      else if (view === 'reminders') {
        const data = await api('/api/reminders');
        const items = data.reminders || [];
        openDetail('Hatırlatıcılar', 'TELEFONDA SAKLANIR', items.length ? `<ul class="detail-list">${items.map(n => `<li>${escapeHtml(n.text)}<small>${new Date(n.dueAt).toLocaleString('tr-TR')}</small></li>`).join('')}</ul>` : '<p class="muted">Henüz kayıtlı hatırlatıcı yok.</p>');
      } else if (view === 'teach') {
        const data = await api('/api/lessons');
        openDetail('Eğitmen paneli', 'KİŞİLİK · KURALLAR · BİLGİ · SES', `<form id="teachForm" class="teach-form"><label for="teachKind">Alan</label><select id="teachKind" class="searchbox"><option value="personality">Kişilik</option><option value="rules">Kurallar</option><option value="knowledge">Bilgi</option><option value="voice">Ses profili notu</option></select><label for="teachText">Telefona kaydedilecek içerik</label><textarea id="teachText" maxlength="12000" placeholder="Jarvis için Türkçe bilgi veya kural…"></textarea><span></span><button class="gold-button" type="submit">Telefona kaydet</button></form><p class="muted">Bu içerik kalıcı olarak telefondaki SQLite veritabanına kaydedilir. Henüz dil modeline otomatik bağlanmaz.</p>`);
        const form = $('teachForm');
        form.elements.teachKind.value = Object.keys(data).find(k => data[k]?.text) || 'personality';
        form.elements.teachText.value = data[form.elements.teachKind.value]?.text || '';
        form.elements.teachKind.addEventListener('change', () => { form.elements.teachText.value = data[form.elements.teachKind.value]?.text || ''; });
        form.addEventListener('submit', async (e) => {
          e.preventDefault();
          try {
            await api('/api/teach', {method:'POST', body:JSON.stringify({kind:form.elements.teachKind.value, text:form.elements.teachText.value})});
            data[form.elements.teachKind.value] = {text:form.elements.teachText.value};
            $('answer').textContent = 'Eğitim bilgisi telefona kaydedildi.';
          } catch (error) { $('answer').textContent = error.message; }
        });
      }
    } catch (error) { $('answer').textContent = error.message; }
  }

  $('pairForm').addEventListener('submit', async (event) => {
    event.preventDefault();
    $('pairError').textContent = 'Eşleştiriliyor…';
    try { await connectWithPin($('pairPin').value, navigator.userAgent.slice(0, 56)); $('pairPin').value = ''; }
    catch (error) { $('pairError').textContent = error.message; }
  });
  $('sendButton').addEventListener('click', () => sendCommand($('commandInput').value));
  $('commandInput').addEventListener('keydown', (event) => { if (event.key === 'Enter') sendCommand($('commandInput').value); });
  $('clearHistory').addEventListener('click', () => { localStorage.removeItem('gen-jarvis-history'); renderHistory(); });
  $('backButton').addEventListener('click', () => { $('detailView').classList.add('hidden'); $('panel').classList.remove('hidden'); });
  document.querySelectorAll('[data-view]').forEach(button => button.addEventListener('click', () => openView(button.dataset.view)));
  $('settingsButton').addEventListener('click', () => openView('teach'));
  $('permissionButton').classList.toggle('hidden', !(hostIsLocal && window.JarvisNative?.openSystemPermissions));
  $('permissionButton').addEventListener('click', () => window.JarvisNative?.openSystemPermissions());
  $('micButton').disabled = !(hostIsLocal && window.JarvisNative?.listen);
  $('micButton').addEventListener('click', () => {
    if (!window.JarvisNative?.listen) return;
    setState('listening', 'DINLİYOR');
    window.JarvisNative.listen();
  });
  window.onJarvisSpeechResult = (text) => { $('commandInput').value = text; setState('idle', 'BEKLEMEDE'); sendCommand(text); };
  window.onJarvisSpeechError = (message) => { $('answer').textContent = message; setState('idle', 'BEKLEMEDE'); };

  function tick() { $('clock').textContent = new Date().toLocaleTimeString('tr-TR',{hour:'2-digit',minute:'2-digit'}); }
  renderHistory(); tick(); setInterval(tick, 15000);
  if (token) { showPanel(); refreshStatus(); }
  else showPair();
  if (hostIsLocal) tryLocalPairing();
  statusTimer = window.setInterval(refreshStatus, 7000);
  if (hostIsLocal) window.setInterval(tryLocalPairing, 60000);
  window.addEventListener('pagehide', () => window.clearInterval(statusTimer));
})();
