const AUTH_KEY = 'yt_access_token';
const USER_KEY = 'yt_user';

const appEl = document.getElementById('app');
const authBtn = document.getElementById('auth-btn');
const authDialog = document.getElementById('auth-dialog');
const authForm = document.getElementById('auth-form');
const authEmail = document.getElementById('auth-email');
const authPassword = document.getElementById('auth-password');
const authDisplay = document.getElementById('auth-display');
const authError = document.getElementById('auth-error');
const authTitle = document.getElementById('auth-title');
const authSubmit = document.getElementById('auth-submit');
const authCancel = document.getElementById('auth-cancel');
const registerField = document.querySelector('.field-register');

let authMode = 'login';
let watchPollTimer = null;

function getToken() {
  return sessionStorage.getItem(AUTH_KEY);
}

function getUser() {
  try {
    const raw = sessionStorage.getItem(USER_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

function setSession(auth) {
  sessionStorage.setItem(AUTH_KEY, auth.accessToken);
  sessionStorage.setItem(
    USER_KEY,
    JSON.stringify({
      userId: auth.userId,
      email: auth.email,
      displayName: auth.displayName,
    })
  );
  updateAuthButton();
}

function clearSession() {
  sessionStorage.removeItem(AUTH_KEY);
  sessionStorage.removeItem(USER_KEY);
  updateAuthButton();
}

function updateAuthButton() {
  const user = getUser();
  authBtn.replaceChildren();
  if (user) {
    const chip = document.createElement('span');
    chip.className = 'user-chip';
    chip.textContent = user.displayName || user.email;
    const logout = document.createElement('button');
    logout.type = 'button';
    logout.className = 'btn-secondary';
    logout.textContent = 'Выйти';
    logout.addEventListener('click', () => {
      const headers = {};
      const token = getToken();
      if (token) headers.Authorization = `Bearer ${token}`;
      fetch('/api/v1/auth/logout', { method: 'POST', credentials: 'include', headers }).finally(() => {
        clearSession();
        route();
      });
    });
    authBtn.className = 'nav-auth';
    authBtn.append(chip, document.createTextNode(' '), logout);
  } else {
    authBtn.className = 'btn-secondary';
    authBtn.textContent = 'Войти';
  }
}

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  const hasBody = options.body !== undefined && options.body !== null;
  if (hasBody && !(options.body instanceof FormData)) {
    headers['Content-Type'] = 'application/json';
  }
  const token = getToken();
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  const res = await fetch(`/api/v1${path}`, {
    ...options,
    headers,
    credentials: 'include',
  });
  let payload = null;
  const text = await res.text();
  if (text) {
    try {
      payload = JSON.parse(text);
    } catch {
      payload = text;
    }
  }
  if (!res.ok) {
    const msg =
      payload && typeof payload === 'object' && payload.message
        ? payload.message
        : `Ошибка ${res.status}`;
    const err = new Error(msg);
    err.status = res.status;
    err.payload = payload;
    throw err;
  }
  return payload;
}

function escapeHtml(str) {
  return String(str)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function formatViews(n) {
  return new Intl.NumberFormat('ru-RU').format(n) + ' просмотров';
}

function formatDate(iso) {
  if (!iso) return '';
  return new Date(iso).toLocaleString('ru-RU', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}

function parseRoute() {
  const hash = location.hash || '#/';
  const path = hash.replace(/^#\/?/, '');
  if (!path) return { name: 'home' };
  if (path.startsWith('watch/')) {
    const id = path.slice('watch/'.length).split('/')[0];
    return { name: 'watch', id };
  }
  if (path === 'upload') return { name: 'upload' };
  return { name: 'home' };
}

function clearWatchPoll() {
  if (watchPollTimer) {
    clearInterval(watchPollTimer);
    watchPollTimer = null;
  }
}

async function renderHome() {
  clearWatchPoll();
  appEl.innerHTML = '<p class="muted">Загрузка ленты…</p>';
  try {
    const feed = await api('/videos?page=0&size=24');
    if (!feed.items || feed.items.length === 0) {
      appEl.innerHTML =
        '<h1 class="page-title">Главная</h1><p class="empty-state">Пока нет видео. ' +
        '<a href="#/upload">Загрузите первое</a>.</p>';
      return;
    }
    const cards = feed.items.map(renderCard).join('');
    appEl.innerHTML = `<h1 class="page-title">Главная</h1><div class="video-grid">${cards}</div>`;
  } catch (e) {
    appEl.innerHTML = `<h1 class="page-title">Главная</h1><p class="form-error">${escapeHtml(e.message)}</p>`;
  }
}

function renderCard(v) {
  const thumb = v.thumbnailUrl
    ? `<img src="${escapeHtml(v.thumbnailUrl)}" alt="" loading="lazy">`
    : '<div class="thumb-placeholder">Нет превью</div>';
  const meta = [v.channelTitle, formatViews(v.viewCount)].filter(Boolean).join(' · ');
  return `
    <a class="video-card" href="#/watch/${escapeHtml(v.id)}">
      <div class="thumb-wrap">${thumb}</div>
      <div class="card-body">
        <h3 class="card-title">${escapeHtml(v.title)}</h3>
        <p class="card-meta">${escapeHtml(meta)}</p>
      </div>
    </a>`;
}

async function renderWatch(videoId) {
  clearWatchPoll();
  appEl.innerHTML = '<p class="muted">Загрузка…</p>';
  try {
    const detail = await api(`/videos/${videoId}`);
    await paintWatchPage(detail);
    if (detail.status === 'PROCESSING' || detail.status === 'UPLOADING') {
      watchPollTimer = setInterval(() => refreshWatchState(videoId), 4000);
    }
  } catch (e) {
    appEl.innerHTML = `<p class="form-error">${escapeHtml(e.message)}</p><a href="#/">На главную</a>`;
  }
}

async function refreshWatchState(videoId) {
  try {
    const detail = await api(`/videos/${videoId}`);
    await paintWatchPage(detail);
    if (detail.status === 'READY') {
      clearWatchPoll();
    }
  } catch {
    /* ignore poll errors */
  }
}

async function paintWatchPage(detail) {
  const meta = [detail.channelTitle, formatViews(detail.viewCount), formatDate(detail.publishedAt)]
    .filter(Boolean)
    .join(' · ');

  let player = '';
  if (detail.status === 'READY') {
    try {
      const playback = await api(`/videos/${detail.id}/playback`);
      player = `<video controls playsinline preload="metadata" src="${escapeHtml(playback.playbackUrl)}"></video>`;
    } catch (e) {
      player = `<p class="form-error">${escapeHtml(e.message)}</p>`;
    }
  } else if (detail.status === 'PROCESSING' || detail.status === 'UPLOADING') {
    player = '<p class="thumb-placeholder">Видео обрабатывается…</p>';
  } else if (detail.status === 'FAILED') {
    player = '<p class="form-error">Обработка не удалась</p>';
  } else {
    player = `<p class="status-banner">Статус: ${escapeHtml(detail.status)}</p>`;
  }

  const thumb = detail.thumbnailUrl
    ? `<img src="${escapeHtml(detail.thumbnailUrl)}" alt="" style="width:100%;border-radius:8px">`
    : '';

  appEl.innerHTML = `
    <div class="watch-layout">
      <section>
        <div class="player-wrap">${player}</div>
        <h1 class="watch-title">${escapeHtml(detail.title)}</h1>
        <p class="card-meta">${escapeHtml(meta)}</p>
        ${
          detail.status !== 'READY'
            ? `<p class="status-banner">Статус: ${escapeHtml(detail.status)}. Обновляем автоматически.</p>`
            : ''
        }
        <p class="watch-desc">${escapeHtml(detail.description || '')}</p>
      </section>
      <aside>
        <h2 class="page-title" style="font-size:1rem">О канале</h2>
        <p class="card-meta">${escapeHtml(detail.channelTitle || '')}</p>
        ${thumb}
      </aside>
    </div>`;
}

function renderUpload() {
  clearWatchPoll();
  if (!getToken()) {
    appEl.innerHTML =
      '<h1 class="page-title">Загрузка</h1><p class="empty-state">Нужен вход. <button type="button" class="btn-primary" id="open-auth">Войти</button></p>';
    document.getElementById('open-auth').addEventListener('click', openAuth);
    return;
  }

  appEl.innerHTML = `
    <h1 class="page-title">Загрузка видео</h1>
    <form class="upload-form" id="upload-form">
      <label class="field">
        <span>Название</span>
        <input type="text" name="title" required maxlength="200">
      </label>
      <label class="field">
        <span>Описание</span>
        <textarea name="description" maxlength="5000"></textarea>
      </label>
      <label class="field">
        <span>Видимость</span>
        <select name="visibility">
          <option value="PUBLIC">Публичное</option>
          <option value="UNLISTED">По ссылке</option>
          <option value="PRIVATE">Приватное</option>
        </select>
      </label>
      <label class="field">
        <span>Файл MP4</span>
        <input type="file" name="file" accept="video/mp4,.mp4" required>
      </label>
      <div class="progress" aria-hidden="true"><div id="upload-progress"></div></div>
      <p id="upload-status" class="muted"></p>
      <p id="upload-error" class="form-error" hidden></p>
      <button type="submit" class="btn-primary" id="upload-submit">Загрузить</button>
    </form>`;

  document.getElementById('upload-form').addEventListener('submit', onUploadSubmit);
}

function uploadToPresignedUrl(url, file, onProgress) {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open('PUT', url);
    xhr.setRequestHeader('Content-Type', file.type || 'video/mp4');
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && onProgress) {
        onProgress(Math.round((e.loaded / e.total) * 100));
      }
    };
    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        resolve();
      } else {
        reject(new Error(`MinIO: HTTP ${xhr.status}`));
      }
    };
    xhr.onerror = () => reject(new Error('Сеть при загрузке в хранилище'));
    xhr.send(file);
  });
}

async function onUploadSubmit(ev) {
  ev.preventDefault();
  const form = ev.target;
  const submitBtn = document.getElementById('upload-submit');
  const errEl = document.getElementById('upload-error');
  const statusEl = document.getElementById('upload-status');
  const bar = document.getElementById('upload-progress');
  errEl.hidden = true;
  submitBtn.disabled = true;

  const file = form.file.files[0];
  if (!file) {
    errEl.textContent = 'Выберите файл';
    errEl.hidden = false;
    submitBtn.disabled = false;
    return;
  }
  if (file.type && file.type !== 'video/mp4') {
    errEl.textContent = 'Нужен MP4 (video/mp4)';
    errEl.hidden = false;
    submitBtn.disabled = false;
    return;
  }

  const body = {
    title: form.title.value.trim(),
    description: form.description.value.trim(),
    visibility: form.visibility.value,
    contentType: 'video/mp4',
    sizeBytes: file.size,
  };

  try {
    statusEl.textContent = 'Создание загрузки…';
    const init = await api('/videos/uploads', { method: 'POST', body: JSON.stringify(body) });
    statusEl.textContent = 'Загрузка в хранилище…';
    await uploadToPresignedUrl(init.uploadUrl, file, (pct) => {
      bar.style.width = `${pct}%`;
    });
    statusEl.textContent = 'Завершение…';
    const detail = await api(`/videos/${init.videoId}/upload/complete`, { method: 'POST' });
    statusEl.textContent = 'Готово. Превью генерируется.';
    location.hash = `#/watch/${detail.id}`;
    route();
  } catch (e) {
    errEl.textContent = e.message;
    errEl.hidden = false;
    submitBtn.disabled = false;
  }
}

function route() {
  const r = parseRoute();
  if (r.name === 'home') renderHome();
  else if (r.name === 'watch') renderWatch(r.id);
  else if (r.name === 'upload') renderUpload();
}

function setAuthMode(mode) {
  authMode = mode;
  document.querySelectorAll('.tab').forEach((t) => t.classList.toggle('active', t.dataset.mode === mode));
  registerField.hidden = mode !== 'register';
  authTitle.textContent = mode === 'register' ? 'Регистрация' : 'Вход';
  authSubmit.textContent = mode === 'register' ? 'Зарегистрироваться' : 'Войти';
  authPassword.autocomplete = mode === 'register' ? 'new-password' : 'current-password';
}

function openAuth() {
  authError.hidden = true;
  setAuthMode('login');
  authDialog.showModal();
}

document.querySelectorAll('.tab').forEach((tab) => {
  tab.addEventListener('click', () => setAuthMode(tab.dataset.mode));
});

authBtn.addEventListener('click', () => {
  if (!getUser()) openAuth();
});

authCancel.addEventListener('click', () => authDialog.close());

authForm.addEventListener('submit', async (ev) => {
  ev.preventDefault();
  authError.hidden = true;
  authSubmit.disabled = true;
  const email = authEmail.value.trim();
  const password = authPassword.value;
  try {
    let path = '/auth/login';
    let body = { email, password };
    if (authMode === 'register') {
      path = '/auth/register';
      body = { email, password, displayName: authDisplay.value.trim() || email.split('@')[0] };
    }
    const auth = await api(path, { method: 'POST', body: JSON.stringify(body) });
    setSession(auth);
    authDialog.close();
    route();
  } catch (e) {
    authError.textContent = e.message;
    authError.hidden = false;
  } finally {
    authSubmit.disabled = false;
  }
});

window.addEventListener('hashchange', route);
updateAuthButton();
route();