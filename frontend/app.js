const AUTH_KEY = 'yt_access_token';
const USER_KEY = 'yt_user';
const VIEW_RECORDED_PREFIX = 'yt_view_recorded:';
const THEME_KEY = 'yt_theme';
const SEARCH_HISTORY_KEY = 'yt_search_history';
const WATCH_HISTORY_KEY = 'yt_watch_history';
const FEED_ROUTES = new Set(['home', 'search', 'history', 'liked', 'playlists']);

const appEl = document.getElementById('app');
const authBtn = document.getElementById('auth-btn');
const userMenuEl = document.getElementById('user-menu');
const searchSuggestionsEl = document.getElementById('search-suggestions');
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
const reportDialog = document.getElementById('report-dialog');
const reportForm = document.getElementById('report-form');
const reportReason = document.getElementById('report-reason');
const reportError = document.getElementById('report-error');
const reportCancel = document.getElementById('report-cancel');
const reportSubmit = document.getElementById('report-submit');
const modPreviewDialog = document.getElementById('mod-preview-dialog');
const modPreviewClose = document.getElementById('mod-preview-close');
const modPreviewTitle = document.getElementById('mod-preview-title');
const modPreviewMeta = document.getElementById('mod-preview-meta');
const modPreviewError = document.getElementById('mod-preview-error');
const modPreviewVideo = document.getElementById('mod-preview-video');
const modPreviewDescription = document.getElementById('mod-preview-description');
const modPreviewApprove = document.getElementById('mod-preview-approve');
const modPreviewReject = document.getElementById('mod-preview-reject');
const modRejectDialog = document.getElementById('mod-reject-dialog');
const modRejectForm = document.getElementById('mod-reject-form');
const modRejectReason = document.getElementById('mod-reject-reason');
const modRejectError = document.getElementById('mod-reject-error');
const modRejectCancel = document.getElementById('mod-reject-cancel');
const modRejectSubmit = document.getElementById('mod-reject-submit');

let authMode = 'login';
let modPreviewVideoId = null;
let modRejectPendingResolve = null;
let watchPollTimer = null;
let watchPollInFlight = false;
let toastHideTimer = null;
/** Снимок последнего состояния страницы просмотра (без повторного playback). */
let watchPageState = { videoId: null, status: null, playbackUrl: null };
let feedLayoutActive = false;
let userMenuOpen = false;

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
      roles: auth.roles || [],
    })
  );
  cachedViewerChannelSlug = undefined;
  cachedViewerChannelSlugUserId = null;
  updateAuthButton();
  void resyncWatchPageAfterAuthChange();
}

function canModerate() {
  const user = getUser();
  const roles = user?.roles || [];
  return roles.includes('MODERATOR') || roles.includes('ADMIN');
}

function canAdmin() {
  const user = getUser();
  return (user?.roles || []).includes('ADMIN');
}

function clearSession() {
  sessionStorage.removeItem(AUTH_KEY);
  sessionStorage.removeItem(USER_KEY);
  cachedViewerChannelSlug = undefined;
  cachedViewerChannelSlugUserId = null;
  updateAuthButton();
  resyncWatchPageAfterAuthChange();
}

async function resyncWatchPageAfterAuthChange() {
  const layout = document.getElementById('watch-layout');
  if (!layout?.dataset.videoId) return;
  try {
    const detail = await api(`/videos/${layout.dataset.videoId}`);
    await syncWatchOwnerUi(detail);
    updateCommentFormVisibility();
  } catch {
    /* ignore */
  }
}

function getTheme() {
  return localStorage.getItem(THEME_KEY) === 'light' ? 'light' : 'dark';
}

function applyTheme(theme) {
  localStorage.setItem(THEME_KEY, theme);
  if (theme === 'light') {
    document.documentElement.setAttribute('data-theme', 'light');
  } else {
    document.documentElement.removeAttribute('data-theme');
  }
}

function toggleTheme() {
  applyTheme(getTheme() === 'dark' ? 'light' : 'dark');
}

function userInitial(user) {
  const name = (user?.displayName || user?.email || '?').trim();
  return name.charAt(0).toUpperCase();
}

function closeUserMenu() {
  userMenuOpen = false;
  if (userMenuEl) {
    userMenuEl.hidden = true;
  }
}

async function performLogout() {
  const headers = {};
  const token = getToken();
  if (token) headers.Authorization = `Bearer ${token}`;
  await fetch('/api/v1/auth/logout', { method: 'POST', credentials: 'include', headers }).catch(() => {});
  clearSession();
  closeUserMenu();
  route();
}

function buildUserMenu() {
  if (!userMenuEl) {
    return;
  }
  userMenuEl.replaceChildren();
  const addLink = (label, href) => {
    const a = document.createElement('a');
    a.className = 'user-menu-item';
    a.href = href;
    a.textContent = label;
    a.setAttribute('role', 'menuitem');
    a.addEventListener('click', () => closeUserMenu());
    userMenuEl.appendChild(a);
  };
  const addAction = (label, handler) => {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'user-menu-item';
    b.textContent = label;
    b.setAttribute('role', 'menuitem');
    b.addEventListener('click', () => {
      closeUserMenu();
      handler();
    });
    userMenuEl.appendChild(b);
  };
  if (getToken()) {
    addAction('Мой канал', () => goChannelStudio());
  }
  addAction(getTheme() === 'dark' ? 'Светлая тема' : 'Тёмная тема', () => toggleTheme());
  if (canModerate() || canAdmin()) {
    const div = document.createElement('div');
    div.className = 'user-menu-divider';
    userMenuEl.appendChild(div);
    if (canModerate()) {
      addLink('Модерация', '#/moderation');
    }
    if (canAdmin()) {
      addLink('Админ', '#/admin');
    }
  }
  const divider = document.createElement('div');
  divider.className = 'user-menu-divider';
  userMenuEl.appendChild(divider);
  addAction('Выйти', () => performLogout());
}

function updateAuthButton() {
  const user = getUser();
  closeUserMenu();
  if (!authBtn) {
    return;
  }
  if (user) {
    authBtn.className = 'user-avatar';
    authBtn.textContent = userInitial(user);
    authBtn.setAttribute('aria-label', user.displayName || user.email);
    authBtn.setAttribute('aria-haspopup', 'true');
    authBtn.setAttribute('aria-expanded', 'false');
  } else {
    authBtn.className = 'btn-sign-in';
    authBtn.textContent = 'Войти';
    authBtn.removeAttribute('aria-haspopup');
    authBtn.removeAttribute('aria-expanded');
    authBtn.removeAttribute('aria-label');
  }
}

function setMainFeedMode(active) {
  appEl.classList.toggle('main--feed', active);
}

function ensureFeedLayout() {
  const existing = document.getElementById('app-content');
  if (feedLayoutActive && existing) {
    setMainFeedMode(true);
    return existing;
  }
  appEl.replaceChildren();
  const layout = document.createElement('div');
  layout.className = 'feed-layout';
  layout.id = 'feed-layout';
  const sidebar = document.createElement('aside');
  sidebar.className = 'app-sidebar';
  sidebar.id = 'app-sidebar';
  const content = document.createElement('div');
  content.className = 'app-content';
  content.id = 'app-content';
  layout.append(sidebar, content);
  appEl.appendChild(layout);
  feedLayoutActive = true;
  setMainFeedMode(true);
  return content;
}

function teardownFeedLayout() {
  feedLayoutActive = false;
  setMainFeedMode(false);
  if (document.getElementById('feed-layout')) {
    appEl.replaceChildren();
  }
}

function renderFeedContent(html) {
  const content = ensureFeedLayout();
  content.innerHTML = html;
  refreshSidebar();
  wireVideoCards(content);
}

function sidebarActiveClass(routeName) {
  return routeName === parseRoute().name ? ' sidebar-item--active' : '';
}

const SIDEBAR_ICON_STUDIO =
  '<svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M14 6h6v2h-6V6zm-6-2h4v2H8V4zm-6 0h4v2H2V4zm14 10h6v2h-6v-2zm-6 0h4v2H8v-2zM2 14h4v2H2v-2zm6 4h4v2H8v-2zm6 0h6v2h-6v-2z"/></svg>';
const SIDEBAR_ICON_HISTORY =
  '<svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20c-4.42 0-8-3.58-8-8s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8zm.5-13H11v6l5.25 3.15.75-1.23-4.5-2.67V7z"/></svg>';
const SIDEBAR_ICON_PLAYLISTS =
  '<svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M4 6H2v14c0 1.1.9 2 2 2h14v-2H4V6zm16-4H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm0 14H8V4h12v12zM10 9.5v6l5.5-3-5.5-3z"/></svg>';
const SIDEBAR_ICON_LIKED =
  '<svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M1 21h4V9H1v12zm22-11c0-1.1-.9-2-2-2h-6.31l.95-4.57.03-.32c0-.41-.17-.79-.44-1.06L14.17 1 7.59 7.59C7.22 7.95 7 8.45 7 9v10c0 1.1.9 2 2 2h9c.83 0 1.54-.5 1.84-1.22l3.02-7.05c.09-.23.14-.47.14-.73v-2z"/></svg>';

function renderSidebarItem(href, label, iconSvg, routeName, options = {}) {
  const { id = '', extraClass = '' } = options;
  const active = sidebarActiveClass(routeName);
  const idAttr = id ? ` id="${escapeHtml(id)}"` : '';
  return `<a href="${href}" class="sidebar-item${active}${extraClass}"${idAttr}>
    <span class="sidebar-item-icon">${iconSvg}</span>
    <span class="sidebar-item-label">${escapeHtml(label)}</span>
  </a>`;
}

function bindSidebarAuthAction(el, handler) {
  el.addEventListener('click', (e) => {
    e.preventDefault();
    if (!getToken()) {
      openAuth();
      return;
    }
    handler();
  });
}

async function refreshSidebar() {
  const sidebar = document.getElementById('app-sidebar');
  if (!sidebar) {
    return;
  }
  const route = parseRoute();
  const r = route.name;
  const subsHtml = getToken()
    ? '<ul class="sidebar-channel-list" id="sidebar-channels"><li class="sidebar-muted">Загрузка…</li></ul>'
    : '<p class="sidebar-muted">Войдите, чтобы видеть подписки</p>';
  sidebar.innerHTML = `
    <a href="#/" class="sidebar-item${sidebarActiveClass('home')}"><span class="sidebar-item-label">Главная</span></a>
    <hr class="sidebar-divider" aria-hidden="true">
    <p class="sidebar-section-title">Подписки</p>
    ${subsHtml}
    <hr class="sidebar-divider" aria-hidden="true">
    <p class="sidebar-section-title">Вы</p>
    ${renderSidebarItem('#/studio', 'Мой канал', SIDEBAR_ICON_STUDIO, 'studio', { id: 'sidebar-my-channel' })}
    ${renderSidebarItem('#/history', 'История', SIDEBAR_ICON_HISTORY, 'history')}
    ${renderSidebarItem('#/playlists', 'Плейлисты', SIDEBAR_ICON_PLAYLISTS, 'playlists')}
    ${renderSidebarItem('#/liked', 'Понравившиеся', SIDEBAR_ICON_LIKED, 'liked')}`;
  const myCh = document.getElementById('sidebar-my-channel');
  if (myCh) {
    bindSidebarAuthAction(myCh, () => goChannelStudio());
  }
  if (getToken()) {
    try {
      const channels = await api('/me/subscriptions');
      const listEl = document.getElementById('sidebar-channels');
      if (!listEl) {
        return;
      }
      if (!channels || channels.length === 0) {
        listEl.innerHTML = '<li class="sidebar-muted">Нет подписок</li>';
      } else {
        listEl.innerHTML = channels
          .map(
            (c) =>
              `<li><a href="#/channel/${escapeHtml(c.slug)}">${escapeHtml(c.title)}</a></li>`
          )
          .join('');
      }
    } catch {
      const listEl = document.getElementById('sidebar-channels');
      if (listEl) {
        listEl.innerHTML = '<li class="sidebar-muted">Не удалось загрузить</li>';
      }
    }
  }
}

function readSearchHistory() {
  try {
    const raw = localStorage.getItem(SEARCH_HISTORY_KEY);
    const list = raw ? JSON.parse(raw) : [];
    return Array.isArray(list) ? list.filter((q) => typeof q === 'string' && q.trim()) : [];
  } catch {
    return [];
  }
}

function saveSearchQuery(query) {
  const q = query.trim();
  if (q.length < 2) {
    return;
  }
  let list = readSearchHistory().filter((item) => item !== q);
  list.unshift(q);
  list = list.slice(0, 10);
  localStorage.setItem(SEARCH_HISTORY_KEY, JSON.stringify(list));
}

function renderSearchSuggestions() {
  if (!searchSuggestionsEl) {
    return;
  }
  const list = readSearchHistory();
  const input = document.getElementById('search-input');
  if (list.length === 0) {
    searchSuggestionsEl.innerHTML = '<li class="search-suggestions-empty">Нет недавних запросов</li>';
    searchSuggestionsEl.hidden = false;
    if (input) input.setAttribute('aria-expanded', 'true');
    return;
  }
  searchSuggestionsEl.innerHTML = list
    .map(
      (q) =>
        `<li><button type="button" data-q="${escapeHtml(q)}">${escapeHtml(q)}</button></li>`
    )
    .join('');
  searchSuggestionsEl.hidden = false;
  if (input) input.setAttribute('aria-expanded', 'true');
  searchSuggestionsEl.querySelectorAll('button').forEach((btn) => {
    btn.addEventListener('click', () => {
      const q = btn.getAttribute('data-q');
      if (input) input.value = q;
      hideSearchSuggestions();
      location.hash = `#/search?q=${encodeURIComponent(q)}`;
    });
  });
}

function hideSearchSuggestions() {
  if (!searchSuggestionsEl) {
    return;
  }
  searchSuggestionsEl.hidden = true;
  searchSuggestionsEl.innerHTML = '';
  const input = document.getElementById('search-input');
  if (input) input.setAttribute('aria-expanded', 'false');
}

function recordWatchHistory(detail) {
  if (!detail?.id || detail.status !== 'READY') {
    return;
  }
  try {
    const raw = localStorage.getItem(WATCH_HISTORY_KEY);
    let list = raw ? JSON.parse(raw) : [];
    if (!Array.isArray(list)) {
      list = [];
    }
    list = list.filter((x) => x && x.id !== detail.id);
    list.unshift({
      id: detail.id,
      title: detail.title,
      thumbnailUrl: detail.thumbnailUrl || null,
      channelTitle: detail.channelTitle || '',
      channelSlug: detail.channelSlug || '',
      viewCount: detail.viewCount ?? 0,
      publishedAt: detail.publishedAt || null,
      status: detail.status || 'READY',
      watchedAt: Date.now(),
    });
    list = list.slice(0, 50);
    localStorage.setItem(WATCH_HISTORY_KEY, JSON.stringify(list));
  } catch {
    /* localStorage */
  }
}

let refreshAccessInFlight = null;

async function refreshAccessToken() {
  if (refreshAccessInFlight) {
    return refreshAccessInFlight;
  }
  refreshAccessInFlight = (async () => {
    const res = await fetch('/api/v1/auth/refresh', { method: 'POST', credentials: 'include' });
    if (!res.ok) {
      return false;
    }
    const auth = await res.json();
    setSession(auth);
    return true;
  })();
  try {
    return await refreshAccessInFlight;
  } finally {
    refreshAccessInFlight = null;
  }
}

function apiErrorMessage(status, payload) {
  if (payload && typeof payload === 'object' && payload.message) {
    return payload.message;
  }
  if (status === 401) {
    return 'Сессия истекла. Войдите снова.';
  }
  if (status === 403) {
    return 'Доступ запрещён. Выйдите и войдите снова или обновите страницу.';
  }
  return `Ошибка ${status}`;
}

async function api(path, options = {}, retriedAfterRefresh = false) {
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
    const hasApiMessage = Boolean(payload && typeof payload === 'object' && payload.message);
    const canRefresh =
      !retriedAfterRefresh &&
      getToken() &&
      (res.status === 401 || (res.status === 403 && path !== '/auth/refresh' && !hasApiMessage));
    if (canRefresh) {
      const refreshed = await refreshAccessToken();
      if (refreshed) {
        return api(path, options, true);
      }
      clearSession();
      updateAuthButton();
    }
    const msg = apiErrorMessage(res.status, payload);
    const err = new Error(msg);
    err.status = res.status;
    err.payload = payload;
    throw err;
  }
  return payload;
}

function showToast(message, type = 'success') {
  let el = document.getElementById('app-toast');
  if (!el) {
    el = document.createElement('div');
    el.id = 'app-toast';
    el.className = 'app-toast';
    el.setAttribute('role', 'status');
    el.setAttribute('aria-live', 'polite');
    document.body.appendChild(el);
  }
  el.textContent = message;
  el.className = `app-toast app-toast--${type} app-toast--visible`;
  if (toastHideTimer) {
    clearTimeout(toastHideTimer);
  }
  toastHideTimer = setTimeout(() => {
    el.classList.remove('app-toast--visible');
  }, 3500);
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

function formatViewsCompact(n) {
  const value = Number(n) || 0;
  if (value >= 1_000_000) {
    const m = value / 1_000_000;
    const text = m >= 10 ? Math.round(m) : m.toFixed(1).replace('.', ',');
    return `${text} млн просм.`;
  }
  if (value >= 10_000) {
    const k = value / 1_000;
    const text = k >= 100 ? Math.round(k) : k.toFixed(1).replace('.', ',');
    return `${text} тыс. просм.`;
  }
  return `${new Intl.NumberFormat('ru-RU').format(value)} просм.`;
}

function formatRelativeTime(iso) {
  if (!iso) return '';
  const diff = Date.now() - new Date(iso).getTime();
  if (diff < 0) return '';
  const sec = Math.floor(diff / 1000);
  if (sec < 60) return 'только что';
  const min = Math.floor(sec / 60);
  if (min < 60) return `${min} мин. назад`;
  const hours = Math.floor(min / 60);
  if (hours < 24) return `${hours} ч. назад`;
  const days = Math.floor(hours / 24);
  if (days < 7) return `${days} дн. назад`;
  const weeks = Math.floor(days / 7);
  if (weeks < 5) return `${weeks} нед. назад`;
  const months = Math.floor(days / 30);
  if (months < 12) return `${months} мес. назад`;
  const years = Math.floor(days / 365);
  return `${years} г. назад`;
}

function channelInitial(title) {
  const t = (title || '?').trim();
  return t ? t.charAt(0).toUpperCase() : '?';
}

function formatLikes(n) {
  return new Intl.NumberFormat('ru-RU').format(n) + ' лайков';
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
  const raw = hash.replace(/^#\/?/, '');
  const [path, queryString] = raw.split('?');
  const params = new URLSearchParams(queryString || '');
  if (!path) return { name: 'home' };
  if (path.startsWith('watch/')) {
    const id = path.slice('watch/'.length).split('/')[0];
    return { name: 'watch', id };
  }
  if (path === 'upload') return { name: 'upload' };
  if (path === 'history') return { name: 'history' };
  if (path === 'liked') return { name: 'liked' };
  if (path === 'playlists') return { name: 'playlists' };
  if (path === 'search') {
    return { name: 'search', q: params.get('q') || '' };
  }
  if (path.startsWith('channel/')) {
    const slug = decodeURIComponent(path.slice('channel/'.length).split('/')[0]);
    return { name: 'channel', slug };
  }
  if (path === 'studio') return { name: 'studio' };
  if (path === 'moderation') return { name: 'moderation' };
  if (path === 'admin') return { name: 'admin' };
  if (path.startsWith('playlist/')) {
    const id = path.slice('playlist/'.length).split('/')[0];
    return { name: 'playlist', id };
  }
  return { name: 'home' };
}

function syncSearchInput() {
  const input = document.getElementById('search-input');
  if (!input) return;
  const route = parseRoute();
  if (route.name === 'search' && route.q) {
    input.value = route.q;
  }
}

function clearWatchPoll() {
  if (watchPollTimer) {
    clearInterval(watchPollTimer);
    watchPollTimer = null;
  }
}

function renderVideoGrid(title, items, emptyHtml, gridClass = 'video-grid video-grid--home') {
  if (!items || items.length === 0) {
    renderFeedContent(`<h2 class="feed-section-label">${escapeHtml(title)}</h2>${emptyHtml}`);
    return;
  }
  renderFeedContent(
    `<h2 class="feed-section-label">${escapeHtml(title)}</h2><div class="${gridClass}">${items.map(renderCard).join('')}</div>`
  );
}

async function enrichHistoryEntry(entry) {
  if (!entry?.id) {
    return null;
  }
  const base = {
    id: entry.id,
    title: entry.title || 'Без названия',
    thumbnailUrl: entry.thumbnailUrl || null,
    viewCount: entry.viewCount ?? 0,
    channelTitle: entry.channelTitle || '',
    channelSlug: entry.channelSlug || '',
    publishedAt: entry.publishedAt || null,
    status: entry.status || 'READY',
    watchedAt: entry.watchedAt,
  };
  if (base.channelSlug && base.channelTitle) {
    return base;
  }
  try {
    const detail = await api(`/videos/${entry.id}`);
    return {
      id: detail.id,
      title: detail.title,
      thumbnailUrl: detail.thumbnailUrl,
      viewCount: detail.viewCount,
      channelTitle: detail.channelTitle || '',
      channelSlug: detail.channelSlug || '',
      publishedAt: detail.publishedAt,
      status: detail.status,
      watchedAt: entry.watchedAt,
    };
  } catch {
    return base;
  }
}

function persistWatchHistory(entries) {
  try {
    const compact = entries
      .filter(Boolean)
      .map((e) => ({
        id: e.id,
        title: e.title,
        thumbnailUrl: e.thumbnailUrl,
        channelTitle: e.channelTitle,
        channelSlug: e.channelSlug,
        viewCount: e.viewCount,
        publishedAt: e.publishedAt,
        status: e.status,
        watchedAt: e.watchedAt,
      }));
    localStorage.setItem(WATCH_HISTORY_KEY, JSON.stringify(compact));
  } catch {
    /* localStorage */
  }
}

function goChannelStudio() {
  if (!getToken()) {
    openAuth();
    return;
  }
  location.hash = '#/studio';
}

function visibilityLabel(visibility) {
  if (!visibility || visibility === 'PUBLIC') return '';
  const labels = { PRIVATE: 'Приватное', UNLISTED: 'По ссылке' };
  return labels[visibility] || visibility;
}

function visibilityAccessLabel(visibility) {
  const labels = { PUBLIC: 'Открытый', PRIVATE: 'Приватный', UNLISTED: 'По ссылке' };
  return labels[visibility] || visibility || '—';
}

function renderOwnerVideoNotice(v) {
  if (v.status === 'PENDING_MODERATION') {
    return '<span class="channel-table-notice-text">На модерации</span>';
  }
  if (v.status === 'REJECTED') {
    const note = (v.moderationNote || '').trim();
    if (note) {
      return `<span class="channel-table-notice-text">${escapeHtml(note)}</span>`;
    }
    return '<span class="channel-table-notice-text">Отклонено</span>';
  }
  return '';
}

function renderChannelVideoTable(videos, { owner }) {
  const num = new Intl.NumberFormat('ru-RU');
  if (!videos || videos.length === 0) {
    const msg = owner
      ? 'В этом плейлисте пока нет видео. <a href="#/upload">Загрузите</a> или добавьте из других плейлистов.'
      : 'В этом плейлисте пока нет видео.';
    return `<p class="empty-state">${msg}</p>`;
  }
  const rows = videos
    .map((v) => {
      const thumb = v.thumbnailUrl
        ? `<img src="${escapeHtml(v.thumbnailUrl)}" alt="" class="channel-table-thumb" width="120" height="68" loading="lazy">`
        : '<div class="channel-table-thumb channel-table-thumb--placeholder">Нет превью</div>';
      const desc = (v.description || '').trim();
      let descHtml;
      if (owner) {
        descHtml = desc
          ? `<span class="channel-table-desc">${escapeHtml(desc)}</span>`
          : '<span class="channel-table-desc channel-table-desc--placeholder">Добавьте описание</span>';
      } else {
        descHtml = desc
          ? `<span class="channel-table-desc">${escapeHtml(desc)}</span>`
          : '<span class="muted">—</span>';
      }
      const modNote = owner ? renderOwnerVideoNotice(v) : '';
      const pub = v.publishedAt ? escapeHtml(formatDate(v.publishedAt)) : '—';
      const comments = num.format(v.commentCount != null ? v.commentCount : 0);
      const views = num.format(v.viewCount != null ? v.viewCount : 0);
      const likes = num.format(v.likeCount != null ? v.likeCount : 0);
      return `<tr>
        <td class="channel-table-video">
          <a href="#/watch/${escapeHtml(v.id)}" class="channel-table-video-link">
            ${thumb}
            <span class="channel-table-video-text">
              <span class="channel-table-title">${escapeHtml(v.title)}</span>
              ${descHtml}
            </span>
          </a>
        </td>
        ${owner ? `<td class="channel-table-notice">${modNote}</td>` : ''}
        <td>${escapeHtml(visibilityAccessLabel(v.visibility))}</td>
        <td class="channel-table-date">${pub}</td>
        <td class="channel-table-metric">${views}</td>
        <td class="channel-table-metric">${likes}</td>
        <td class="channel-table-metric">${comments}</td>
      </tr>`;
    })
    .join('');
  const noticeHead = owner ? '<th scope="col">Уведомления</th>' : '';
  return `<div class="channel-table-wrap">
    <table class="channel-table">
      <thead>
        <tr>
          <th scope="col">Видео</th>
          ${noticeHead}
          <th scope="col">Доступ</th>
          <th scope="col">Дата</th>
          <th scope="col">Просмотры</th>
          <th scope="col">Лайки</th>
          <th scope="col">Комментарии</th>
        </tr>
      </thead>
      <tbody>${rows}</tbody>
    </table>
  </div>`;
}

async function renderHome() {
  clearWatchPoll();
  renderFeedContent('<p class="muted">Загрузка ленты…</p>');
  try {
    const feed = await api('/videos?page=0&size=24');
    const parts = [];
    if (!feed.items || feed.items.length === 0) {
      parts.push('<p class="empty-state">Публичных видео пока нет.</p>');
    } else {
      parts.push(`<div class="video-grid video-grid--home">${feed.items.map(renderCard).join('')}</div>`);
    }
    if (getToken()) {
      try {
        const shared = await api('/me/videos/shared?page=0&size=24');
        if (shared.items && shared.items.length > 0) {
          parts.push('<h2 class="feed-section-label">Доступные вам</h2>');
          parts.push(
            '<p class="muted section-hint">Приватные ролики с доступом по приглашению.</p>'
          );
          parts.push(`<div class="video-grid video-grid--home">${shared.items.map(renderCard).join('')}</div>`);
        }
      } catch {
        /* истёкшая сессия */
      }
    }
    renderFeedContent(parts.join(''));
  } catch (e) {
    renderFeedContent(`<p class="form-error">${escapeHtml(e.message)}</p>`);
  }
}

async function renderSearch(query) {
  clearWatchPoll();
  const q = (query || '').trim();
  if (q.length < 2) {
    renderFeedContent('<p class="empty-state">Введите минимум 2 символа в строке поиска.</p>');
    return;
  }
  renderFeedContent('<p class="muted">Поиск…</p>');
  try {
    const feed = await api(`/videos/search?q=${encodeURIComponent(q)}&page=0&size=24`);
    renderVideoGrid(
      `Результаты: «${q}»`,
      feed.items,
      '<p class="empty-state">Ничего не найдено.</p>'
    );
  } catch (e) {
    renderFeedContent(`<p class="form-error">${escapeHtml(e.message)}</p>`);
  }
}

async function renderHistory() {
  clearWatchPoll();
  renderFeedContent('<p class="muted">Загрузка…</p>');
  let list = [];
  try {
    const raw = localStorage.getItem(WATCH_HISTORY_KEY);
    list = raw ? JSON.parse(raw) : [];
    if (!Array.isArray(list)) {
      list = [];
    }
  } catch {
    list = [];
  }
  if (list.length === 0) {
    renderFeedContent('<p class="empty-state">История просмотров пуста.</p>');
    return;
  }
  try {
    const enriched = (await Promise.all(list.map(enrichHistoryEntry))).filter(Boolean);
    persistWatchHistory(enriched);
    renderFeedContent(
      `<h2 class="feed-section-label">История</h2><div class="video-grid video-grid--home">${enriched.map((v) => renderCard(v)).join('')}</div>`
    );
  } catch (e) {
    renderFeedContent(`<p class="form-error">${escapeHtml(e.message)}</p>`);
  }
}

async function renderLiked() {
  clearWatchPoll();
  if (!getToken()) {
    renderFeedContent(
      '<p class="empty-state">Войдите, чтобы видеть понравившиеся видео. <button type="button" class="btn-primary" id="liked-open-auth">Войти</button></p>'
    );
    document.getElementById('liked-open-auth')?.addEventListener('click', openAuth);
    return;
  }
  renderFeedContent('<p class="muted">Загрузка…</p>');
  try {
    const feed = await api('/me/videos/liked?page=0&size=24');
    const items = feed.items || [];
    if (items.length === 0) {
      renderFeedContent(
        '<h2 class="feed-section-label">Понравившиеся</h2><p class="empty-state">Пока нет лайкнутых видео.</p>'
      );
      return;
    }
    renderFeedContent(
      `<h2 class="feed-section-label">Понравившиеся</h2><div class="video-grid video-grid--home">${items.map((v) => renderCard(v)).join('')}</div>`
    );
  } catch (e) {
    renderFeedContent(`<p class="form-error">${escapeHtml(e.message)}</p>`);
  }
}

async function renderPlaylistsLibrary() {
  clearWatchPoll();
  if (!getToken()) {
    renderFeedContent(
      '<p class="empty-state">Войдите, чтобы видеть плейлисты. <button type="button" class="btn-primary" id="pl-open-auth">Войти</button></p>'
    );
    document.getElementById('pl-open-auth')?.addEventListener('click', openAuth);
    return;
  }
  renderFeedContent('<p class="muted">Загрузка…</p>');
  try {
    const channel = await api('/me/channel');
    const playlists = await api(`/channels/${encodeURIComponent(channel.slug)}/playlists`);
    if (!playlists || playlists.length === 0) {
      renderFeedContent(
        '<h2 class="feed-section-label">Плейлисты</h2><p class="empty-state">Плейлистов пока нет. Создайте их в <a href="#/studio" id="pl-my-channel">личном кабинете</a>.</p>'
      );
      document.getElementById('pl-my-channel')?.addEventListener('click', (e) => {
        e.preventDefault();
        goChannelStudio();
      });
      return;
    }
    const items = playlists
      .map(
        (p) =>
          `<li><a href="#/playlist/${escapeHtml(p.id)}">${escapeHtml(p.title)} <span class="muted">· ${escapeHtml(p.visibility || '')}</span></a></li>`
      )
      .join('');
    renderFeedContent(
      `<h2 class="feed-section-label">Плейлисты</h2><ul class="library-list">${items}</ul>`
    );
  } catch (e) {
    renderFeedContent(`<p class="form-error">${escapeHtml(e.message)}</p>`);
  }
}

async function renderPlaylist(playlistId) {
  clearWatchPoll();
  teardownFeedLayout();
  appEl.innerHTML = '<p class="muted">Загрузка плейлиста…</p>';
  try {
    const pl = await api(`/playlists/${playlistId}`);
    const channelPart = pl.channelSlug
      ? `<a href="#/channel/${escapeHtml(pl.channelSlug)}" class="channel-link">${escapeHtml(pl.channelTitle || '')}</a>`
      : escapeHtml(pl.channelTitle || '');
    let ownerTools = '';
    if (pl.owner && getToken()) {
      ownerTools =
        '<p class="muted">Чтобы добавить видео, откройте своё видео и нажмите «В плейлист».</p>';
    }
    appEl.innerHTML = `
      <header class="channel-header">
        <h1 class="page-title">${escapeHtml(pl.title)}</h1>
        <p class="card-meta">${channelPart} · ${escapeHtml(pl.visibility)}</p>
        ${ownerTools}
      </header>`;
    const gridHost = document.createElement('div');
    gridHost.id = 'playlist-videos';
    appEl.appendChild(gridHost);
    if (!pl.items || pl.items.length === 0) {
      gridHost.innerHTML = '<p class="empty-state">Плейлист пуст.</p>';
    } else {
      gridHost.className = 'video-grid';
      gridHost.innerHTML = pl.items.map(renderCard).join('');
      wireVideoCards(gridHost);
    }
  } catch (e) {
    appEl.innerHTML = `<p class="form-error">${escapeHtml(e.message)}</p><a href="#/">На главную</a>`;
  }
}

async function createChannelPlaylist(slug, title) {
  const trimmed = (title || '').trim();
  if (!trimmed) return;
  try {
    await api(`/channels/${encodeURIComponent(slug)}/playlists`, {
      method: 'POST',
      body: JSON.stringify({ title: trimmed, visibility: 'PUBLIC' }),
    });
    await renderChannelStudio();
  } catch (e) {
    alert(e.message);
  }
}

async function renderChannel(slug) {
  clearWatchPoll();
  const content = ensureFeedLayout();
  content.innerHTML = '<p class="muted">Загрузка канала…</p>';
  refreshSidebar();
  try {
    const channel = await api(`/channels/${encodeURIComponent(slug)}`);
    const feed = await api(`/channels/${encodeURIComponent(slug)}/videos?page=0&size=24`);
    const playlists = await api(`/channels/${encodeURIComponent(slug)}/playlists`);
    const subs = channel.subscriberCount;
    const subLabel = new Intl.NumberFormat('ru-RU').format(subs) + ' подписчиков';
    const actionParts = [];
    if (!channel.owner) {
      const subscribeBtn = channel.subscribed
        ? '<button type="button" class="btn-secondary" id="channel-sub-btn">Отписаться</button>'
        : '<button type="button" class="btn-primary" id="channel-sub-btn">Подписаться</button>';
      actionParts.push(subscribeBtn);
    }
    const playlistSection =
      playlists && playlists.length > 0
        ? `<section class="playlist-section">
            <h2 class="feed-section-label">Плейлисты</h2>
            <ul class="playlist-list">${playlists
              .map(
                (p) =>
                  `<li><a href="#/playlist/${escapeHtml(p.id)}">${escapeHtml(p.title)}</a>
                  <span class="muted"> · ${escapeHtml(String(p.videoCount))}</span></li>`
              )
              .join('')}</ul>
          </section>`
        : '';
    const videosBlock =
      !feed.items || feed.items.length === 0
        ? '<p class="empty-state">На канале пока нет публичных видео.</p>'
        : `<div class="video-grid video-grid--home">${feed.items.map((v) => renderCard(v)).join('')}</div>`;

    content.innerHTML = `
      <header class="channel-header">
        <h1 class="page-title">${escapeHtml(channel.title)}</h1>
        <p class="card-meta">${escapeHtml(channel.ownerDisplayName || '')} · ${escapeHtml(subLabel)}</p>
        ${channel.description ? `<p class="watch-desc">${escapeHtml(channel.description)}</p>` : ''}
        <div class="channel-actions">${actionParts.join(' ')}</div>
      </header>
      ${playlistSection}
      <section class="channel-public-videos">
        <h2 class="feed-section-label">Видео</h2>
        ${videosBlock}
      </section>`;

    wireVideoCards(content);

    const subBtn = document.getElementById('channel-sub-btn');
    if (subBtn) {
      subBtn.addEventListener('click', () => toggleChannelSubscription(slug));
    }
  } catch (e) {
    content.innerHTML = `<p class="form-error">${escapeHtml(e.message)}</p><a href="#/">На главную</a>`;
  }
}

async function renderChannelStudio() {
  clearWatchPoll();
  teardownFeedLayout();
  if (!getToken()) {
    appEl.innerHTML =
      '<h1 class="page-title">Личный кабинет</h1><p class="empty-state">Войдите, чтобы управлять каналом. <button type="button" class="btn-primary" id="studio-open-auth">Войти</button></p>';
    document.getElementById('studio-open-auth')?.addEventListener('click', openAuth);
    return;
  }
  appEl.innerHTML = '<p class="muted">Загрузка…</p>';
  try {
  const me = await api('/me/channel');
  const slug = me.slug;
  const channel = await api(`/channels/${encodeURIComponent(slug)}`);
  if (!channel.owner) {
    appEl.innerHTML =
      '<h1 class="page-title">Личный кабинет</h1><p class="empty-state">Доступно только владельцу канала.</p>';
    return;
  }
  const feed = await api(`/channels/${encodeURIComponent(slug)}/videos?page=0&size=50`);
  const playlists = await api(`/channels/${encodeURIComponent(slug)}/playlists`);
  const subs = channel.subscriberCount;
  const subLabel = new Intl.NumberFormat('ru-RU').format(subs) + ' подписчиков';
  const allCount = feed.totalElements != null ? feed.totalElements : (feed.items || []).length;
  let currentVideos = feed.items || [];

  const paintVideoTable = () => {
    const host = document.getElementById('channel-videos-panel');
    if (!host) return;
    host.innerHTML = renderChannelVideoTable(currentVideos, { owner: true });
  };

  const setActivePlaylist = (playlistId) => {
    document.querySelectorAll('.channel-pl-item').forEach((el) => {
      el.classList.toggle('channel-pl-item--active', el.dataset.playlistId === playlistId);
    });
  };

  const selectPlaylist = async (playlistId) => {
    setActivePlaylist(playlistId);
    const panel = document.getElementById('channel-videos-panel');
    if (panel) {
      panel.innerHTML = '<p class="muted">Загрузка видео…</p>';
    }
    try {
      if (playlistId === 'all') {
        const page = await api(`/channels/${encodeURIComponent(slug)}/videos?page=0&size=50`);
        currentVideos = page.items || [];
      } else {
        const pl = await api(`/playlists/${playlistId}`);
        currentVideos = pl.items || [];
      }
      paintVideoTable();
    } catch (err) {
      if (panel) {
        panel.innerHTML = `<p class="form-error">${escapeHtml(err.message)}</p>`;
      }
    }
  };

  const playlistItems = (playlists || [])
    .map(
      (p) => `<li>
          <button type="button" class="channel-pl-item" data-playlist-id="${escapeHtml(p.id)}">
            <span class="channel-pl-title">${escapeHtml(p.title)}</span>
            <span class="channel-pl-count">${escapeHtml(String(p.videoCount ?? 0))}</span>
          </button>
        </li>`
    )
    .join('');

  const channelDesc = (channel.description || '').trim();
  const channelDescView = channelDesc
    ? `<p class="studio-channel-desc" id="studio-channel-desc">${escapeHtml(channelDesc)}</p>`
    : '<p class="studio-channel-desc studio-channel-desc--empty muted" id="studio-channel-desc">Описание не добавлено</p>';

  appEl.innerHTML = `
      <header class="channel-header channel-studio-page-header">
        <h1 class="page-title">Личный кабинет</h1>
      </header>
      <section class="studio-about">
        <div id="channel-profile-view" class="studio-profile-view">
          <div class="studio-profile-title-row">
            <h2 class="studio-channel-title" id="studio-channel-title">${escapeHtml(channel.title)}</h2>
            <span class="studio-channel-subs card-meta">${escapeHtml(subLabel)}</span>
            <button type="button" class="btn-text studio-profile-edit" id="channel-profile-edit">Редактировать</button>
          </div>
          <h3 class="studio-about-label">О канале</h3>
          ${channelDescView}
        </div>
        <form class="studio-profile-form" id="channel-profile-form" hidden>
          <label class="field">
            <span class="field-label">Название канала</span>
            <input type="text" name="title" maxlength="200" required value="${escapeHtml(channel.title)}">
          </label>
          <label class="field">
            <span class="field-label">Описание</span>
            <textarea name="description" rows="4" maxlength="5000" placeholder="Расскажите о канале">${escapeHtml(channel.description || '')}</textarea>
          </label>
          <div class="studio-profile-actions">
            <button type="submit" class="btn-primary" id="channel-profile-save">Сохранить</button>
            <button type="button" class="btn-text" id="channel-profile-cancel">Отмена</button>
            <p class="form-error" id="channel-profile-error" hidden></p>
          </div>
        </form>
      </section>
      <div class="channel-studio channel-studio--page">
        <aside class="channel-studio-nav" aria-label="Плейлисты канала">
          <form class="playlist-create-form channel-pl-create" id="playlist-create-form">
            <input type="text" name="title" placeholder="Название плейлиста" maxlength="200" required>
            <button type="submit" class="btn-secondary">Создать</button>
          </form>
          <ul class="channel-pl-list">
            <li>
              <button type="button" class="channel-pl-item channel-pl-item--active" data-playlist-id="all">
                <span class="channel-pl-title">Все</span>
                <span class="channel-pl-count">${escapeHtml(String(allCount))}</span>
              </button>
            </li>
            ${playlistItems}
          </ul>
        </aside>
        <div class="channel-studio-videos" id="channel-videos-panel">
          ${renderChannelVideoTable(currentVideos, { owner: true })}
        </div>
      </div>`;

  appEl.querySelectorAll('.channel-pl-item').forEach((btn) => {
    btn.addEventListener('click', () => selectPlaylist(btn.dataset.playlistId));
  });

  const createForm = document.getElementById('playlist-create-form');
  if (createForm) {
    createForm.addEventListener('submit', (ev) => {
      ev.preventDefault();
      createChannelPlaylist(slug, createForm.title.value);
    });
  }

  const profileView = document.getElementById('channel-profile-view');
  const profileForm = document.getElementById('channel-profile-form');
  const profileError = document.getElementById('channel-profile-error');
  const profileSave = document.getElementById('channel-profile-save');
  const profileEdit = document.getElementById('channel-profile-edit');
  const profileCancel = document.getElementById('channel-profile-cancel');

  const syncProfileView = (title, description) => {
    const titleEl = document.getElementById('studio-channel-title');
    const descEl = document.getElementById('studio-channel-desc');
    if (titleEl) {
      titleEl.textContent = title;
    }
    if (descEl) {
      const d = (description || '').trim();
      descEl.textContent = d || 'Описание не добавлено';
      descEl.classList.toggle('studio-channel-desc--empty', !d);
      descEl.classList.toggle('muted', !d);
    }
  };

  const setProfileEditing = (editing) => {
    if (profileView) {
      profileView.hidden = editing;
    }
    if (profileForm) {
      profileForm.hidden = !editing;
    }
    if (profileError) {
      profileError.hidden = true;
    }
  };

  if (profileEdit && profileForm) {
    profileEdit.addEventListener('click', () => {
      const titleEl = document.getElementById('studio-channel-title');
      const descEl = document.getElementById('studio-channel-desc');
      profileForm.title.value = titleEl ? titleEl.textContent : channel.title;
      const descText =
        descEl && !descEl.classList.contains('studio-channel-desc--empty') ? descEl.textContent : '';
      profileForm.description.value = descText;
      setProfileEditing(true);
    });
  }

  profileCancel?.addEventListener('click', () => setProfileEditing(false));

  if (profileForm) {
    profileForm.addEventListener('submit', async (ev) => {
      ev.preventDefault();
      profileError.hidden = true;
      profileSave.disabled = true;
      const title = profileForm.title.value.trim();
      const description = profileForm.description.value.trim();
      try {
        await api('/me/channel', {
          method: 'PATCH',
          body: JSON.stringify({ title, description }),
        });
        syncProfileView(title, description);
        setProfileEditing(false);
        showToast('Данные канала сохранены.', 'success');
      } catch (err) {
        profileError.textContent = err.message;
        profileError.hidden = false;
      } finally {
        profileSave.disabled = false;
      }
    });
  }
  } catch (e) {
    appEl.innerHTML = `<p class="form-error">${escapeHtml(e.message)}</p><a href="#/">На главную</a>`;
  }
}

function finishModRejectPrompt(note) {
  const resolve = modRejectPendingResolve;
  modRejectPendingResolve = null;
  modRejectDialog?.close();
  if (resolve) resolve(note);
}

function promptModerationRejectNote() {
  return new Promise((resolve) => {
    modRejectPendingResolve = resolve;
    if (modRejectReason) modRejectReason.value = '';
    if (modRejectError) {
      modRejectError.hidden = true;
      modRejectError.textContent = '';
    }
    if (modRejectSubmit) modRejectSubmit.disabled = false;
    modRejectDialog?.showModal();
    modRejectReason?.focus();
  });
}

async function moderatePublication(videoId, action, options = {}) {
  let note;
  if (action === 'APPROVE') {
    note = null;
  } else {
    note = await promptModerationRejectNote();
    if (note == null) return;
    note = note.trim();
    if (!note) {
      alert('Укажите сообщение при отклонении.');
      return;
    }
  }
  try {
    await api(`/moderation/videos/${videoId}`, {
      method: 'PATCH',
      body: JSON.stringify(
        action === 'APPROVE' ? { action } : { action, resolutionNote: note }
      ),
    });
    if (options.closePreview) {
      closeModPreviewDialog();
    }
    if (action === 'REJECT') {
      showToast('Видео отклонено. Сообщение отправлено автору.', 'success');
    } else {
      showToast('Видео одобрено.', 'success');
    }
    await renderModeration();
  } catch (e) {
    alert(e.message);
  }
}

function closeModPreviewDialog() {
  if (modPreviewVideo) {
    modPreviewVideo.pause();
    modPreviewVideo.removeAttribute('src');
    modPreviewVideo.load();
  }
  modPreviewVideoId = null;
  if (modPreviewError) {
    modPreviewError.hidden = true;
    modPreviewError.textContent = '';
  }
  modPreviewDialog?.close();
}

async function openModPreview(videoId) {
  if (!modPreviewDialog || !canModerate()) return;
  modPreviewVideoId = videoId;
  if (modPreviewTitle) modPreviewTitle.textContent = 'Загрузка…';
  if (modPreviewMeta) modPreviewMeta.textContent = '';
  if (modPreviewDescription) modPreviewDescription.textContent = '';
  if (modPreviewError) {
    modPreviewError.hidden = true;
    modPreviewError.textContent = '';
  }
  if (modPreviewVideo) {
    modPreviewVideo.pause();
    modPreviewVideo.removeAttribute('src');
    modPreviewVideo.load();
  }
  if (modPreviewApprove) modPreviewApprove.disabled = true;
  if (modPreviewReject) modPreviewReject.disabled = true;
  modPreviewDialog.showModal();
  try {
    const [detail, playback] = await Promise.all([
      api(`/moderation/videos/${videoId}`),
      api(`/moderation/videos/${videoId}/playback`),
    ]);
    if (modPreviewVideoId !== videoId) return;
    if (modPreviewTitle) modPreviewTitle.textContent = detail.title || 'Видео';
    const channel = detail.channelTitle || '—';
    const vis = detail.visibility || '';
    const when = detail.createdAt ? formatDate(detail.createdAt) : '';
    if (modPreviewMeta) {
      modPreviewMeta.textContent = [channel, vis, when].filter(Boolean).join(' · ');
    }
    if (modPreviewDescription) {
      modPreviewDescription.textContent = detail.description?.trim() || 'Описание не указано.';
    }
    if (modPreviewVideo && playback.playbackUrl) {
      modPreviewVideo.src = playback.playbackUrl;
    }
    if (modPreviewApprove) modPreviewApprove.disabled = false;
    if (modPreviewReject) modPreviewReject.disabled = false;
  } catch (e) {
    if (modPreviewVideoId !== videoId) return;
    if (modPreviewTitle) modPreviewTitle.textContent = 'Не удалось открыть';
    if (modPreviewError) {
      modPreviewError.textContent = e.message;
      modPreviewError.hidden = false;
    }
  }
}

async function renderModeration() {
  clearWatchPoll();
  teardownFeedLayout();
  if (!getToken() || !canModerate()) {
    appEl.innerHTML =
      '<h1 class="page-title">Модерация</h1><p class="empty-state">Доступ только для модераторов и администраторов.</p>';
    return;
  }
  appEl.innerHTML = '<p class="muted">Загрузка…</p>';
  try {
    const [pendingPage, reportsPage, commentReportsPage] = await Promise.all([
      api('/moderation/videos?page=0&size=50'),
      api('/moderation/reports?status=OPEN&page=0&size=50'),
      api('/moderation/comment-reports?status=OPEN&page=0&size=50'),
    ]);
    const pending = pendingPage.items || [];
    const reportItems = reportsPage.items || [];
    const commentReportItems = commentReportsPage.items || [];

    const pendingRows = pending
      .map(
        (v) => `
      <tr data-video-id="${escapeHtml(v.id)}">
        <td>
          ${
            v.thumbnailUrl
              ? `<button type="button" class="mod-thumb-btn mod-preview-open" data-id="${escapeHtml(v.id)}" aria-label="Смотреть: ${escapeHtml(v.title)}">
            <img src="${escapeHtml(v.thumbnailUrl)}" alt="" class="mod-thumb" width="120">
          </button>`
              : `<button type="button" class="btn-text mod-preview-open" data-id="${escapeHtml(v.id)}">Смотреть</button>`
          }
        </td>
        <td>
          <button type="button" class="btn-text mod-preview-open mod-title-btn" data-id="${escapeHtml(v.id)}">${escapeHtml(v.title)}</button><br>
          <span class="muted">${escapeHtml(v.channelTitle || '')}</span>
        </td>
        <td>${escapeHtml(v.visibility || '')}</td>
        <td class="mod-actions">
          <button type="button" class="btn-text mod-preview-open" data-id="${escapeHtml(v.id)}">Смотреть</button>
          <button type="button" class="btn-primary btn-approve-video" data-id="${escapeHtml(v.id)}">Одобрить</button>
          <button type="button" class="btn-secondary btn-reject-video" data-id="${escapeHtml(v.id)}">Отклонить</button>
        </td>
      </tr>`
      )
      .join('');

    const reportRows = reportItems
      .map(
        (r) => `
      <tr data-report-id="${escapeHtml(r.id)}">
        <td><a href="#/watch/${escapeHtml(r.videoId)}">${escapeHtml(r.videoTitle)}</a><br>
        <span class="muted">${escapeHtml(r.channelTitle || '')}</span></td>
        <td>${escapeHtml(r.reporterName)}</td>
        <td class="mod-reason">${escapeHtml(r.reason)}</td>
        <td class="mod-actions">
          <button type="button" class="btn-secondary btn-hide-video" data-id="${escapeHtml(r.id)}">Скрыть видео</button>
          <button type="button" class="btn-text btn-dismiss-report" data-id="${escapeHtml(r.id)}">Отклонить жалобу</button>
        </td>
      </tr>`
      )
      .join('');

  const pendingSection =
      pending.length === 0
        ? '<p class="empty-state">Нет видео, ожидающих публикации.</p>'
        : `<div class="mod-table-wrap">
        <table class="mod-table">
          <thead><tr><th>Превью</th><th>Видео</th><th>Видимость</th><th>Действия</th></tr></thead>
          <tbody>${pendingRows}</tbody>
        </table>
      </div>`;

    const reportsSection =
      reportItems.length === 0
        ? '<p class="empty-state">Нет открытых жалоб на видео.</p>'
        : `<div class="mod-table-wrap">
        <table class="mod-table">
          <thead><tr><th>Видео</th><th>Автор жалобы</th><th>Причина</th><th>Действия</th></tr></thead>
          <tbody>${reportRows}</tbody>
        </table>
      </div>`;

    const commentReportRows = commentReportItems
      .map(
        (r) => `
      <tr data-comment-report-id="${escapeHtml(r.id)}">
        <td>
          <a href="#/watch/${escapeHtml(r.videoId)}">${escapeHtml(r.videoTitle)}</a><br>
          <span class="muted">@${escapeHtml(r.commentAuthorName)}: ${escapeHtml(r.commentPreview)}</span>
        </td>
        <td>${escapeHtml(r.reporterName)}</td>
        <td class="mod-reason">${escapeHtml(r.reason)}</td>
        <td class="mod-actions">
          <button type="button" class="btn-secondary btn-hide-comment" data-id="${escapeHtml(r.id)}">Скрыть комментарий</button>
          <button type="button" class="btn-text btn-dismiss-comment-report" data-id="${escapeHtml(r.id)}">Отклонить жалобу</button>
        </td>
      </tr>`
      )
      .join('');

    const commentReportsSection =
      commentReportItems.length === 0
        ? '<p class="empty-state">Нет открытых жалоб на комментарии.</p>'
        : `<div class="mod-table-wrap">
        <table class="mod-table">
          <thead><tr><th>Видео / комментарий</th><th>Автор жалобы</th><th>Причина</th><th>Действия</th></tr></thead>
          <tbody>${commentReportRows}</tbody>
        </table>
      </div>`;

    appEl.innerHTML = `
      <h1 class="page-title">Модерация</h1>
      <section class="mod-section">
        <h2 class="mod-section-title">Очередь публикаций</h2>
        ${pendingSection}
      </section>
      <section class="mod-section">
        <h2 class="mod-section-title">Жалобы на видео</h2>
        ${reportsSection}
      </section>
      <section class="mod-section">
        <h2 class="mod-section-title">Жалобы на комментарии</h2>
        ${commentReportsSection}
      </section>`;

    appEl.querySelectorAll('.mod-preview-open').forEach((btn) => {
      btn.addEventListener('click', () => openModPreview(btn.dataset.id));
    });
    appEl.querySelectorAll('.btn-approve-video').forEach((btn) => {
      btn.addEventListener('click', () => moderatePublication(btn.dataset.id, 'APPROVE'));
    });
    appEl.querySelectorAll('.btn-reject-video').forEach((btn) => {
      btn.addEventListener('click', () => moderatePublication(btn.dataset.id, 'REJECT'));
    });
    appEl.querySelectorAll('.btn-hide-video').forEach((btn) => {
      btn.addEventListener('click', () => resolveReport(btn.dataset.id, 'HIDE_VIDEO'));
    });
    appEl.querySelectorAll('.btn-dismiss-report').forEach((btn) => {
      btn.addEventListener('click', () => resolveReport(btn.dataset.id, 'DISMISS'));
    });
    appEl.querySelectorAll('.btn-hide-comment').forEach((btn) => {
      btn.addEventListener('click', () => resolveCommentReport(btn.dataset.id, 'HIDE_COMMENT'));
    });
    appEl.querySelectorAll('.btn-dismiss-comment-report').forEach((btn) => {
      btn.addEventListener('click', () => resolveCommentReport(btn.dataset.id, 'DISMISS'));
    });
  } catch (e) {
    appEl.innerHTML = `<h1 class="page-title">Модерация</h1><p class="form-error">${escapeHtml(e.message)}</p>`;
  }
}

let adminTargetUser = null;

async function renderAdmin() {
  teardownFeedLayout();
  clearWatchPoll();
  if (!getToken() || !canAdmin()) {
    appEl.innerHTML =
      '<h1 class="page-title">Администрирование</h1><p class="empty-state">Доступ только для ADMIN.</p>';
    return;
  }
  adminTargetUser = null;
  appEl.innerHTML = `
    <h1 class="page-title">Роли пользователей</h1>
    <p class="muted admin-hint">Назначайте MODERATOR или ADMIN. Пользователю нужна роль USER для обычных действий.</p>
    <form class="admin-lookup-form" id="admin-lookup-form">
      <label class="field">
        <span>Email</span>
        <input type="email" id="admin-lookup-email" required autocomplete="email">
      </label>
      <button type="submit" class="btn-secondary">Найти</button>
    </form>
    <p id="admin-lookup-error" class="form-error" hidden></p>
    <section id="admin-roles-section" class="admin-roles-section" hidden>
      <p id="admin-user-summary" class="card-meta"></p>
      <form id="admin-roles-form">
        <fieldset class="admin-role-fieldset">
          <legend>Роли</legend>
          <label class="admin-role-check"><input type="checkbox" name="role" value="USER"> USER</label>
          <label class="admin-role-check"><input type="checkbox" name="role" value="MODERATOR"> MODERATOR</label>
          <label class="admin-role-check"><input type="checkbox" name="role" value="ADMIN"> ADMIN</label>
        </fieldset>
        <button type="submit" class="btn-primary">Сохранить</button>
      </form>
      <p id="admin-roles-error" class="form-error" hidden></p>
    </section>`;

  document.getElementById('admin-lookup-form').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    const errEl = document.getElementById('admin-lookup-error');
    const section = document.getElementById('admin-roles-section');
    errEl.hidden = true;
    const email = document.getElementById('admin-lookup-email').value.trim();
    try {
      const user = await api(`/admin/users?email=${encodeURIComponent(email)}`);
      adminTargetUser = user;
      section.hidden = false;
      document.getElementById('admin-user-summary').textContent = `${user.displayName || user.email} · ${user.email} · id ${user.id}`;
      const boxes = document.querySelectorAll('#admin-roles-form input[name="role"]');
      boxes.forEach((box) => {
        box.checked = user.roles.includes(box.value);
      });
    } catch (e) {
      adminTargetUser = null;
      section.hidden = true;
      errEl.textContent = e.message;
      errEl.hidden = false;
    }
  });

  document.getElementById('admin-roles-form').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    const errEl = document.getElementById('admin-roles-error');
    errEl.hidden = true;
    if (!adminTargetUser) return;
    const roles = [...document.querySelectorAll('#admin-roles-form input[name="role"]:checked')].map((el) => el.value);
    if (!roles.length) {
      errEl.textContent = 'Выберите хотя бы одну роль';
      errEl.hidden = false;
      return;
    }
    try {
      const updated = await api(`/admin/users/${adminTargetUser.id}/roles`, {
        method: 'PUT',
        body: JSON.stringify({ roles }),
      });
      adminTargetUser = updated;
      showToast('Роли обновлены. Новые права — после повторного входа.', 'success');
    } catch (e) {
      errEl.textContent = e.message;
      errEl.hidden = false;
    }
  });
}

async function resolveReport(reportId, action) {
  const note =
    action === 'HIDE_VIDEO'
      ? 'Скрыто по результатам модерации'
      : 'Жалоба отклонена';
  try {
    await api(`/moderation/reports/${reportId}`, {
      method: 'PATCH',
      body: JSON.stringify({ action, resolutionNote: note }),
    });
    await renderModeration();
  } catch (e) {
    alert(e.message);
  }
}

async function resolveCommentReport(reportId, action) {
  const note =
    action === 'HIDE_COMMENT'
      ? 'Комментарий скрыт по результатам модерации'
      : 'Жалоба отклонена';
  try {
    await api(`/moderation/comment-reports/${reportId}`, {
      method: 'PATCH',
      body: JSON.stringify({ action, resolutionNote: note }),
    });
    await renderModeration();
  } catch (e) {
    alert(e.message);
  }
}

/** @type {{ kind: 'video' | 'comment', videoId: string | null, commentId: string | null }} */
let reportTarget = { kind: 'video', videoId: null, commentId: null };

const ICON_THUMB_UP =
  '<svg class="yt-icon" width="24" height="24" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M1 21h4V9H1v12zm22-11c0-1.1-.9-2-2-2h-6.31l.95-4.57.03-.32c0-.41-.17-.79-.44-1.06L14.17 1 7.59 7.59C7.22 7.95 7 8.45 7 9v10c0 1.1.9 2 2 2h9c.83 0 1.54-.5 1.84-1.22l3.02-7.05c.09-.23.14-.47.14-.73v-2z"/></svg>';
const ICON_THUMB_DOWN =
  '<svg class="yt-icon" width="24" height="24" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M15 3H6c-.83 0-1.54.5-1.84 1.22l-3.02 7.05c-.09.23-.14.47-.14.73v2c0 1.1.9 2 2 2h6.31l-.95 4.57-.03.32c0 .41.17.79.44 1.06L9.83 23 16.41 16.41c.37-.36.59-.86.59-1.41V5c0-1.1-.9-2-2-2z"/></svg>';
const ICON_FLAG =
  '<svg class="yt-icon" width="24" height="24" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M14.4 6 14 4H5v17h2v-7h5.6l.4 2h7V6z"/></svg>';

let watchCommentSort = 'top';
let watchSidebarFilter = 'all';
const expandedCommentReplies = new Set();
let cachedViewerChannelSlug = undefined;
let cachedViewerChannelSlugUserId = null;

function openReportDialog(videoId) {
  if (!getToken()) {
    openAuth();
    return;
  }
  reportTarget = { kind: 'video', videoId, commentId: null };
  const titleEl = document.getElementById('report-dialog-title');
  if (titleEl) titleEl.textContent = 'Жалоба на видео';
  if (reportReason) {
    reportReason.placeholder = 'Опишите, что не так с видео';
  }
  reportReason.value = '';
  reportError.hidden = true;
  reportSubmit.disabled = false;
  reportDialog.showModal();
}

function openCommentReportDialog(videoId, commentId) {
  if (!getToken()) {
    openAuth();
    return;
  }
  reportTarget = { kind: 'comment', videoId, commentId };
  const titleEl = document.getElementById('report-dialog-title');
  if (titleEl) titleEl.textContent = 'Жалоба на комментарий';
  if (reportReason) {
    reportReason.placeholder = 'Опишите, что не так с комментарием';
  }
  reportReason.value = '';
  reportError.hidden = true;
  reportSubmit.disabled = false;
  reportDialog.showModal();
}

async function hideComment(commentId, videoId) {
  if (!canModerate()) return;
  try {
    await api(`/moderation/comments/${commentId}`, {
      method: 'PATCH',
      body: JSON.stringify({ hidden: true }),
    });
    await loadComments(videoId);
  } catch (e) {
    alert(e.message);
  }
}

async function toggleChannelSubscription(slug) {
  if (!getToken()) {
    openAuth();
    return;
  }
  try {
    await api(`/channels/${encodeURIComponent(slug)}/subscription`, { method: 'PUT' });
    await renderChannel(slug);
  } catch (e) {
    alert(e.message);
  }
}

async function toggleWatchSubscription(slug, owner) {
  if (!getToken()) {
    openAuth();
    return;
  }
  try {
    await api(`/channels/${encodeURIComponent(slug)}/subscription`, { method: 'PUT' });
    const subDetail = { channelSlug: slug, owner: Boolean(owner) };
    await refreshWatchSubscribe(subDetail);
    await refreshWatchChannelStats(subDetail);
  } catch (e) {
    alert(e.message);
  }
}

function formatVideoStatus(status) {
  const map = {
    UPLOADING: 'Загрузка',
    PROCESSING: 'Обработка',
    PENDING_MODERATION: 'На модерации',
    REJECTED: 'Отклонено',
    FAILED: 'Ошибка',
    HIDDEN: 'Скрыто',
  };
  return map[status] || status;
}

const CARD_MENU_ICON =
  '<svg width="24" height="24" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z"/></svg>';

function renderCardMenu(videoId) {
  if (!getToken()) {
    return '';
  }
  return `
    <div class="video-card-menu-wrap">
      <button type="button" class="video-card-menu-btn" aria-label="Действия" aria-expanded="false" aria-haspopup="menu" data-video-id="${escapeHtml(videoId)}">
        ${CARD_MENU_ICON}
      </button>
      <div class="video-card-menu" hidden role="menu">
        <button type="button" class="video-card-menu-item" role="menuitem" data-action="not-interested" data-video-id="${escapeHtml(videoId)}">Не интересует</button>
        <button type="button" class="video-card-menu-item" role="menuitem" data-action="block-channel" data-video-id="${escapeHtml(videoId)}">Не рекомендовать видео с этого канала</button>
        <button type="button" class="video-card-menu-item" role="menuitem" data-action="report" data-video-id="${escapeHtml(videoId)}">Пожаловаться</button>
      </div>
    </div>`;
}

function renderDismissedCard(videoId, channelSlug, reason) {
  return `
    <article class="video-card video-card--dismissed" data-video-id="${escapeHtml(videoId)}" data-channel-slug="${escapeHtml(channelSlug || '')}" data-dismiss-reason="${escapeHtml(reason)}">
      <div class="video-card-dismissed">
        <p class="video-card-dismissed-text">Видео удалено</p>
        <div class="video-card-dismissed-actions">
          <button type="button" class="btn-dismissed btn-dismissed--secondary" data-action="undo-dismiss">Отменить</button>
        </div>
      </div>
    </article>`;
}

function renderCardOptions(v) {
  if (typeof v === 'boolean') {
    return { showVisibility: v, showMenu: true };
  }
  if (!v || typeof v !== 'object') {
    return { showVisibility: false, showMenu: true };
  }
  return {
    showVisibility: Boolean(v.showVisibility),
    showMenu: v.showMenu !== false,
  };
}

function renderCard(v, options = {}) {
  const { showVisibility, showMenu } = renderCardOptions(options);
  const thumb = v.thumbnailUrl
    ? `<img src="${escapeHtml(v.thumbnailUrl)}" alt="" loading="lazy">`
    : '<div class="thumb-placeholder">Нет превью</div>';
  const channelTitle = v.channelTitle || '';
  const channelHref = v.channelSlug ? `#/channel/${escapeHtml(v.channelSlug)}` : null;
  const channelLine = channelHref
    ? `<a href="${channelHref}" class="channel-link">${escapeHtml(channelTitle)}</a>`
    : `<span>${escapeHtml(channelTitle)}</span>`;
  const metaParts = [formatViewsCompact(v.viewCount), formatRelativeTime(v.publishedAt)].filter(Boolean);
  const vis =
    showVisibility && v.visibility && v.visibility !== 'PUBLIC'
      ? `<span class="visibility-pill">${escapeHtml(visibilityLabel(v.visibility))}</span>`
      : '';
  const statusPill =
    v.status && v.status !== 'READY'
      ? `<span class="status-pill">${escapeHtml(formatVideoStatus(v.status))}</span>`
      : '';
  const extraMeta = [vis, statusPill].filter(Boolean).join('');
  const avatarInner = channelTitle
    ? escapeHtml(channelInitial(channelTitle))
    : '<svg width="20" height="20" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z"/></svg>';
  const avatar = channelHref
    ? `<a class="video-card-avatar" href="${channelHref}" tabindex="-1" aria-hidden="true">${avatarInner}</a>`
    : `<span class="video-card-avatar" aria-hidden="true">${avatarInner}</span>`;
  const menu = showMenu ? renderCardMenu(v.id) : '';
  return `
    <article class="video-card" data-video-id="${escapeHtml(v.id)}" data-channel-slug="${escapeHtml(v.channelSlug || '')}">
      <a class="video-card-thumb-link" href="#/watch/${escapeHtml(v.id)}">
        <div class="thumb-wrap">${thumb}</div>
      </a>
      <div class="video-card-details">
        ${avatar}
        <div class="video-card-text">
          <a class="video-card-title" href="#/watch/${escapeHtml(v.id)}">${escapeHtml(v.title)}</a>
          <div class="card-meta card-meta--feed">
            ${channelLine}${metaParts.length ? ` · ${metaParts.map((p) => escapeHtml(p)).join(' · ')}` : ''}
            ${extraMeta}
          </div>
        </div>
        ${menu}
      </div>
    </article>`;
}

let cardMenuDocListener = false;

function closeAllCardMenus() {
  document.querySelectorAll('.video-card-menu').forEach((m) => {
    m.hidden = true;
  });
  document.querySelectorAll('.video-card-menu-btn[aria-expanded="true"]').forEach((b) => {
    b.setAttribute('aria-expanded', 'false');
  });
}

function ensureCardMenuDocListener() {
  if (cardMenuDocListener) {
    return;
  }
  cardMenuDocListener = true;
  document.addEventListener('click', (e) => {
    if (!e.target.closest('.video-card-menu-wrap')) {
      closeAllCardMenus();
    }
  });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      closeAllCardMenus();
    }
  });
}

async function applyFeedDismissal(card, reason) {
  const videoId = card.dataset.videoId;
  const channelSlug = card.dataset.channelSlug || '';
  if (!videoId || !getToken()) {
    openAuth();
    return;
  }
  try {
    if (reason === 'not-interested') {
      await api(`/videos/${videoId}/not-interested`, { method: 'POST' });
    } else if (reason === 'block-channel') {
      await api(`/videos/${videoId}/block-channel`, { method: 'POST' });
    }
    const fresh = document.createElement('template');
    fresh.innerHTML = renderDismissedCard(videoId, channelSlug, reason);
    card.replaceWith(fresh.content.firstElementChild);
    wireVideoCards(document);
    if (reason === 'block-channel') {
      const current = parseRoute();
      if (current.name === 'home' || current.name === 'search' || current.name === 'channel') {
        route();
      }
    }
  } catch (e) {
    showToast(e.message || 'Не удалось выполнить действие');
  }
}

async function undoFeedDismissal(card) {
  const videoId = card.dataset.videoId;
  const channelSlug = card.dataset.channelSlug;
  const reason = card.dataset.dismissReason || 'not-interested';
  if (!videoId || !getToken()) {
    return;
  }
  try {
    if (reason === 'block-channel' && channelSlug) {
      await api(`/channels/${encodeURIComponent(channelSlug)}/recommendation-block`, { method: 'DELETE' });
    }
    await api(`/videos/${videoId}/not-interested`, { method: 'DELETE' });
    route();
  } catch (e) {
    showToast(e.message || 'Не удалось отменить');
  }
}

function wireVideoCards(root = document) {
  ensureCardMenuDocListener();
  const scope = root instanceof Element ? root : document;
  scope.querySelectorAll('.video-card:not(.video-card--dismissed) .video-card-menu-btn').forEach((btn) => {
    if (btn.dataset.wired === '1') {
      return;
    }
    btn.dataset.wired = '1';
    btn.addEventListener('click', (e) => {
      e.preventDefault();
      e.stopPropagation();
      const wrap = btn.closest('.video-card-menu-wrap');
      const menu = wrap?.querySelector('.video-card-menu');
      if (!menu) {
        return;
      }
      const open = menu.hidden;
      closeAllCardMenus();
      if (open) {
        menu.hidden = false;
        btn.setAttribute('aria-expanded', 'true');
      }
    });
  });
  scope.querySelectorAll('.video-card-menu-item').forEach((item) => {
    if (item.dataset.wired === '1') {
      return;
    }
    item.dataset.wired = '1';
    item.addEventListener('click', async (e) => {
      e.preventDefault();
      e.stopPropagation();
      closeAllCardMenus();
      const action = item.dataset.action;
      const videoId = item.dataset.videoId;
      const card = item.closest('.video-card');
      if (!card && !videoId) {
        return;
      }
      if (action === 'report') {
        if (!getToken()) {
          openAuth();
          return;
        }
        openReportDialog(videoId);
        return;
      }
      if (action === 'not-interested' || action === 'block-channel') {
        if (!getToken()) {
          openAuth();
          return;
        }
        await applyFeedDismissal(card || { dataset: { videoId, channelSlug: '' } }, action);
      }
    });
  });
  scope.querySelectorAll('.video-card--dismissed [data-action="undo-dismiss"]').forEach((btn) => {
    if (btn.dataset.wired === '1') {
      return;
    }
    btn.dataset.wired = '1';
    btn.addEventListener('click', () => {
      const card = btn.closest('.video-card--dismissed');
      if (card) {
        undoFeedDismissal(card);
      }
    });
  });
}

function resetWatchPageState() {
  watchPageState = { videoId: null, status: null, playbackUrl: null };
}

async function renderWatch(videoId) {
  clearWatchPoll();
  teardownFeedLayout();
  const sameReadyPage =
    watchPageState.videoId === videoId &&
    watchPageState.status === 'READY' &&
    watchPageState.playbackUrl &&
    document.getElementById('watch-layout');
  if (!sameReadyPage) {
    resetWatchPageState();
    appEl.innerHTML = '<p class="muted">Загрузка…</p>';
  }
  try {
    const detail = await api(`/videos/${videoId}`);
    await paintWatchPage(detail, { fullRender: !sameReadyPage });
    if (detail.status === 'PROCESSING' || detail.status === 'UPLOADING' || detail.status === 'PENDING_MODERATION') {
      watchPollTimer = setInterval(() => refreshWatchState(videoId), 4000);
    }
  } catch (e) {
    appEl.innerHTML = `<p class="form-error">${escapeHtml(e.message)}</p><a href="#/">На главную</a>`;
  }
}

async function refreshWatchState(videoId) {
  if (watchPollInFlight) {
    return;
  }
  watchPollInFlight = true;
  try {
    const detail = await api(`/videos/${videoId}`);
    const sameStatus =
      watchPageState.videoId === detail.id && watchPageState.status === detail.status;
    if (
      sameStatus &&
      (detail.status === 'PROCESSING' ||
        detail.status === 'UPLOADING' ||
        detail.status === 'PENDING_MODERATION')
    ) {
      patchWatchMeta(detail);
      return;
    }
    await paintWatchPage(detail, { fullRender: detail.status === 'READY' || !sameStatus });
    if (detail.status === 'READY') {
      clearWatchPoll();
    }
  } catch {
    /* ignore poll errors */
  } finally {
    watchPollInFlight = false;
  }
}

function watchStatusBannerText(detail) {
  if (detail.status === 'HIDDEN') {
    return 'Видео скрыто модерацией. Доступно только владельцу канала.';
  }
  switch (detail.status) {
    case 'UPLOADING':
      return 'Загрузка ещё не завершена. Подождите немного — страница обновится сама.';
    case 'PROCESSING':
      return 'Готовим видео к просмотру. Это займёт немного времени — обновим страницу автоматически.';
    case 'PENDING_MODERATION':
      return 'Видео на модерации. После одобрения оно появится в ленте (если публичное).';
    case 'REJECTED':
      if (detail.owner) {
        const note = (detail.moderationNote || '').trim();
        if (note) {
          return `Публикация отклонена. Сообщение модератора: ${note}`;
        }
      }
      return 'Публикация отклонена модератором.';
    case 'FAILED':
      return 'Не удалось обработать видео. Попробуйте загрузить файл ещё раз.';
    default:
      return detail.status === 'READY' ? '' : 'Подготавливаем видео…';
  }
}

function patchWatchStatusBanner(detail) {
  const banner = document.getElementById('watch-status-banner');
  if (!banner) return;
  const text = watchStatusBannerText(detail);
  if (detail.status === 'READY') {
    banner.hidden = true;
    banner.textContent = '';
  } else {
    banner.hidden = !text;
    banner.textContent = text;
  }
}

function patchWatchMeta(detail) {
  const statsEl = document.getElementById('watch-info-stats');
  if (statsEl) {
    const parts = [formatViews(detail.viewCount), formatRelativeTime(detail.publishedAt)].filter(Boolean);
    statsEl.textContent = parts.join(' · ');
  }
  const descEl = document.getElementById('watch-desc');
  if (descEl && descEl.dataset.bound !== '1') {
    descEl.textContent = detail.description || '';
  }
}

function updateWatchMoreMenu(detail) {
  const reportItem = document.getElementById('watch-menu-report');
  const wrap = document.getElementById('watch-more-wrap');
  const playlistWrap = document.getElementById('playlist-add-wrap');
  const flagBtn = document.getElementById('watch-more-btn');
  const showReport = Boolean(getToken()) && !isWatchVideoOwner(detail);
  if (reportItem) {
    reportItem.hidden = !showReport;
    reportItem.disabled = !showReport;
  }
  const showPlaylist = playlistWrap && !playlistWrap.hidden;
  if (wrap) {
    wrap.hidden = !(showReport || showPlaylist);
  }
  if (flagBtn) {
    if (showReport && !showPlaylist) {
      flagBtn.setAttribute('aria-label', 'Пожаловаться');
      flagBtn.removeAttribute('aria-haspopup');
    } else {
      flagBtn.setAttribute('aria-label', 'Дополнительные действия');
      flagBtn.setAttribute('aria-haspopup', 'menu');
    }
  }
}

function renderWatchRelatedItem(v, currentId) {
  if (v.id === currentId) return '';
  const thumb = v.thumbnailUrl
    ? `<img src="${escapeHtml(v.thumbnailUrl)}" alt="" loading="lazy">`
    : '<div class="thumb-placeholder">Нет превью</div>';
  const channelHref = v.channelSlug ? `#/channel/${escapeHtml(v.channelSlug)}` : null;
  const channelLine = channelHref
    ? `<a href="${channelHref}" class="channel-link">${escapeHtml(v.channelTitle || '')}</a>`
    : `<span>${escapeHtml(v.channelTitle || '')}</span>`;
  const meta = [formatViewsCompact(v.viewCount), formatRelativeTime(v.publishedAt)].filter(Boolean).join(' · ');
  return `
    <article class="watch-related-item">
      <a class="watch-related-thumb" href="#/watch/${escapeHtml(v.id)}">${thumb}</a>
      <div class="watch-related-meta">
        <a class="watch-related-title" href="#/watch/${escapeHtml(v.id)}">${escapeHtml(v.title)}</a>
        <p class="watch-related-channel muted">${channelLine}</p>
        <p class="watch-related-stats muted">${escapeHtml(meta)}</p>
      </div>
    </article>`;
}

async function loadWatchSidebar(detail, filter) {
  const list = document.getElementById('watch-related-list');
  if (!list) return;
  list.innerHTML = '<p class="muted">Загрузка…</p>';
  try {
    let items = [];
    if (filter === 'channel' && detail.channelSlug) {
      const page = await api(`/channels/${encodeURIComponent(detail.channelSlug)}/videos?page=0&size=25`);
      items = page.items || [];
    } else {
      const page = await api('/videos?page=0&size=25');
      items = page.items || [];
    }
    const html = items.map((v) => renderWatchRelatedItem(v, detail.id)).filter(Boolean).join('');
    list.innerHTML = html || '<p class="muted">Нет других видео</p>';
  } catch (e) {
    list.innerHTML = `<p class="form-error">${escapeHtml(e.message)}</p>`;
  }
}

function wireWatchSidebarFilters(detail) {
  const wrap = document.getElementById('watch-sidebar-filters');
  if (!wrap) return;
  wrap.querySelectorAll('[data-sidebar-filter]').forEach((btn) => {
    btn.classList.toggle('watch-filter-chip--active', btn.dataset.sidebarFilter === watchSidebarFilter);
    btn.addEventListener('click', () => {
      const next = btn.dataset.sidebarFilter;
      if (!next || next === watchSidebarFilter) return;
      watchSidebarFilter = next;
      wrap.querySelectorAll('[data-sidebar-filter]').forEach((b) => {
        b.classList.toggle('watch-filter-chip--active', b.dataset.sidebarFilter === watchSidebarFilter);
      });
      loadWatchSidebar(detail, watchSidebarFilter);
    });
  });
}

async function refreshWatchChannelStats(detail) {
  const el = document.getElementById('watch-channel-subs');
  if (!el) return;
  if (!detail?.channelSlug) {
    el.textContent = '';
    return;
  }
  try {
    const channel = await api(`/channels/${encodeURIComponent(detail.channelSlug)}`);
    const subs = channel.subscriberCount ?? 0;
    el.textContent = `${new Intl.NumberFormat('ru-RU').format(subs)} ${pluralRu(subs, 'подписчик', 'подписчика', 'подписчиков')}`;
  } catch {
    el.textContent = '';
  }
}

async function refreshWatchSubscribe(detail) {
  const btn = document.getElementById('watch-subscribe-btn');
  const channelRow = document.querySelector('.watch-channel-row');
  if (!btn) return;
  if (!detail?.channelSlug || isWatchVideoOwner(detail)) {
    btn.hidden = true;
    btn.setAttribute('aria-hidden', 'true');
    channelRow?.classList.add('watch-channel-row--owner');
    return;
  }
  channelRow?.classList.remove('watch-channel-row--owner');
  btn.hidden = false;
  btn.removeAttribute('aria-hidden');
  if (!getToken()) {
    btn.textContent = 'Подписаться';
    btn.className = 'btn-watch-subscribe';
    return;
  }
  try {
    const state = await api(`/channels/${encodeURIComponent(detail.channelSlug)}/subscription`);
    if (state.subscribed) {
      btn.textContent = 'Вы подписаны';
      btn.className = 'btn-watch-subscribe btn-watch-subscribe--active';
    } else {
      btn.textContent = 'Подписаться';
      btn.className = 'btn-watch-subscribe';
    }
  } catch {
    btn.textContent = 'Подписаться';
  }
}

function applyVideoReactionUi(state) {
  const likeBtn = document.getElementById('like-btn');
  const dislikeBtn = document.getElementById('dislike-btn');
  const countEl = document.getElementById('like-count');
  if (likeBtn) {
    likeBtn.classList.toggle('watch-reaction--active', Boolean(state.liked));
    likeBtn.setAttribute('aria-pressed', state.liked ? 'true' : 'false');
  }
  if (dislikeBtn) {
    dislikeBtn.classList.toggle('watch-reaction--active', Boolean(state.disliked));
    dislikeBtn.setAttribute('aria-pressed', state.disliked ? 'true' : 'false');
  }
  if (countEl) {
    countEl.textContent = formatCountNumber(state.likeCount);
  }
}

async function toggleDislike(videoId) {
  if (!getToken()) {
    openAuth();
    return;
  }
  try {
    const state = await api(`/videos/${videoId}/dislike`, { method: 'PUT' });
    applyVideoReactionUi(state);
    patchWatchMetaFromLike(state.likeCount);
  } catch (e) {
    alert(e.message);
  }
}

function formatCommentLikes(n) {
  if (!n) return '';
  return new Intl.NumberFormat('ru-RU').format(n);
}

function formatCountNumber(n) {
  if (n == null || Number(n) <= 0) return '';
  return new Intl.NumberFormat('ru-RU').format(Number(n));
}

async function ensureViewerChannelSlug() {
  const user = getUser();
  if (!user?.userId || !getToken()) {
    cachedViewerChannelSlug = undefined;
    cachedViewerChannelSlugUserId = null;
    return null;
  }
  if (cachedViewerChannelSlugUserId === user.userId && cachedViewerChannelSlug !== undefined) {
    return cachedViewerChannelSlug;
  }
  try {
    const ch = await api('/me/channel');
    cachedViewerChannelSlug = ch?.slug || null;
    cachedViewerChannelSlugUserId = user.userId;
  } catch {
    cachedViewerChannelSlug = null;
    cachedViewerChannelSlugUserId = user.userId;
  }
  return cachedViewerChannelSlug;
}

function isWatchVideoOwner(detail) {
  if (detail?.owner === true) return true;
  const layout = document.getElementById('watch-layout');
  const videoSlug = detail?.channelSlug || layout?.dataset.channelSlug || '';
  return Boolean(videoSlug && cachedViewerChannelSlug && videoSlug === cachedViewerChannelSlug);
}

async function syncWatchOwnerUi(detail) {
  if (getToken()) {
    await ensureViewerChannelSlug();
  }
  const isOwner = isWatchVideoOwner(detail);
  const layout = document.getElementById('watch-layout');
  if (layout) {
    layout.dataset.owner = isOwner ? '1' : '0';
  }
  const ctx = {
    channelSlug: detail?.channelSlug || layout?.dataset.channelSlug,
    owner: isOwner,
  };
  updateWatchMoreMenu(ctx);
  await refreshWatchSubscribe(ctx);
  return { ...detail, owner: isOwner };
}

function updateCommentsCountLabel(total) {
  const countNum = document.getElementById('comments-count-num');
  if (countNum) {
    const n = Number(total) || 0;
    if (n > 0) {
      countNum.textContent = formatCountNumber(n);
      countNum.hidden = false;
    } else {
      countNum.textContent = '';
      countNum.hidden = true;
    }
    return;
  }
  const countLabel = document.getElementById('comments-count-label');
  if (!countLabel) return;
  const n = Number(total) || 0;
  countLabel.textContent = 'Комментарии';
  if (n > 0) {
    countLabel.append(document.createTextNode(' '));
    const span = document.createElement('span');
    span.className = 'comments-count-num';
    span.textContent = formatCountNumber(n);
    countLabel.append(span);
  }
}

function applyCommentReactionUi(commentId, state) {
  const row = document.querySelector(`.comment-item[data-comment-id="${commentId}"]`);
  if (!row) return;
  const likeBtn = row.querySelector('.comment-like-btn');
  const dislikeBtn = row.querySelector('.comment-dislike-btn');
  const countEl = row.querySelector('.comment-like-count');
  if (likeBtn) likeBtn.classList.toggle('watch-reaction--active', state.liked);
  if (dislikeBtn) dislikeBtn.classList.toggle('watch-reaction--active', state.disliked);
  if (countEl) countEl.textContent = formatCommentLikes(state.likeCount);
}

async function toggleCommentReaction(videoId, commentId, type) {
  if (!getToken()) {
    openAuth();
    return;
  }
  const path =
    type === 'like'
      ? `/videos/${videoId}/comments/${commentId}/like`
      : `/videos/${videoId}/comments/${commentId}/dislike`;
  try {
    const state = await api(path, { method: 'PUT' });
    applyCommentReactionUi(commentId, state);
  } catch (e) {
    alert(e.message);
  }
}

function buildCommentRow(c, videoId, options = {}) {
  const { isReply = false } = options;
  const li = document.createElement('li');
  li.className = isReply ? 'comment-item comment-item--reply' : 'comment-item';
  li.dataset.commentId = c.id;

  const avatar = document.createElement('div');
  avatar.className = 'comment-avatar';
  avatar.textContent = channelInitial(c.authorName || 'U');
  avatar.setAttribute('aria-hidden', 'true');

  const bodyWrap = document.createElement('div');
  bodyWrap.className = 'comment-content';

  const head = document.createElement('div');
  head.className = 'comment-head';
  const author = document.createElement('span');
  author.className = 'comment-author';
  author.textContent = c.authorName || 'Пользователь';
  const time = document.createElement('span');
  time.className = 'comment-time muted';
  time.textContent = formatRelativeTime(c.createdAt);
  head.append(author, document.createTextNode(' '), time);

  if (canModerate()) {
    const hideBtn = document.createElement('button');
    hideBtn.type = 'button';
    hideBtn.className = 'btn-text comment-mod-hide-btn';
    hideBtn.textContent = 'Удалить (мод.)';
    hideBtn.addEventListener('click', () => hideComment(c.id, videoId));
    head.append(hideBtn);
  }

  const text = document.createElement('p');
  text.className = 'comment-body';
  text.textContent = c.body;

  const actions = document.createElement('div');
  actions.className = 'comment-actions';

  const likeBtn = document.createElement('button');
  likeBtn.type = 'button';
  likeBtn.className = 'btn-icon comment-like-btn' + (c.liked ? ' watch-reaction--active' : '');
  likeBtn.innerHTML = ICON_THUMB_UP;
  likeBtn.setAttribute('aria-label', 'Нравится');
  const likeCount = document.createElement('span');
  likeCount.className = 'comment-like-count';
  likeCount.textContent = formatCommentLikes(c.likeCount);

  const dislikeBtn = document.createElement('button');
  dislikeBtn.type = 'button';
  dislikeBtn.className = 'btn-icon comment-dislike-btn' + (c.disliked ? ' watch-reaction--active' : '');
  dislikeBtn.innerHTML = ICON_THUMB_DOWN;
  dislikeBtn.setAttribute('aria-label', 'Не нравится');

  if (!isReply) {
    const replyBtn = document.createElement('button');
    replyBtn.type = 'button';
    replyBtn.className = 'btn-text comment-reply-btn';
    replyBtn.textContent = 'Ответить';
    actions.append(likeBtn, likeCount, dislikeBtn, replyBtn);
  } else {
    actions.append(likeBtn, likeCount, dislikeBtn);
  }

  if (!isReply && getToken()) {
    const moreWrap = document.createElement('div');
    moreWrap.className = 'comment-menu-wrap';
    const moreBtn = document.createElement('button');
    moreBtn.type = 'button';
    moreBtn.className = 'btn-icon comment-more-btn';
    moreBtn.setAttribute('aria-label', 'Действия');
    moreBtn.innerHTML = CARD_MENU_ICON;
    const menu = document.createElement('div');
    menu.className = 'comment-menu';
    menu.hidden = true;
    menu.innerHTML = `<button type="button" class="comment-menu-report">Пожаловаться</button>`;
    moreWrap.append(moreBtn, menu);
    actions.append(moreWrap);
  }

  bodyWrap.append(head, text, actions);

  if (!isReply && c.replyCount > 0) {
    const repliesToggle = document.createElement('button');
    repliesToggle.type = 'button';
    repliesToggle.className = 'comment-replies-toggle';
    const expanded = expandedCommentReplies.has(c.id);
    repliesToggle.textContent = formatRepliesToggleLabel(c.replyCount, expanded);
    repliesToggle.setAttribute('aria-expanded', expanded ? 'true' : 'false');
    repliesToggle.dataset.parentId = c.id;
    repliesToggle.dataset.replyCount = String(c.replyCount);
    bodyWrap.appendChild(repliesToggle);

    const repliesList = document.createElement('ul');
    repliesList.className = 'comment-replies-list';
    repliesList.dataset.parentId = c.id;
    repliesList.hidden = true;
    bodyWrap.appendChild(repliesList);
    if (expanded) {
      repliesList.hidden = false;
      loadCommentReplies(videoId, c.id, repliesList);
    }
  }

  li.append(avatar, bodyWrap);
  return li;
}

function pluralRu(n, one, few, many) {
  const mod10 = n % 10;
  const mod100 = n % 100;
  if (mod10 === 1 && mod100 !== 11) return one;
  if (mod10 >= 2 && mod10 <= 4 && (mod100 < 10 || mod100 >= 20)) return few;
  return many;
}

function formatRepliesToggleLabel(count, expanded) {
  if (expanded) {
    return 'Свернуть';
  }
  const n = Number(count) || 0;
  if (n <= 0) {
    return 'Ответы';
  }
  return `Ответов ${formatCountNumber(n)}`;
}

async function loadCommentReplies(videoId, parentId, listEl) {
  listEl.innerHTML = '<li class="muted">Загрузка…</li>';
  try {
    const page = await api(`/videos/${videoId}/comments?parentId=${parentId}&page=0&size=50`);
    listEl.replaceChildren();
    for (const c of page.items || []) {
      listEl.appendChild(buildCommentRow(c, videoId, { isReply: true }));
    }
    if (!page.items?.length) {
      listEl.innerHTML = '<li class="muted">Нет ответов</li>';
    }
  } catch (e) {
    listEl.innerHTML = `<li class="form-error">${escapeHtml(e.message)}</li>`;
  }
}

async function addVideoToPlaylist(videoId, playlistId) {
  if (!playlistId) {
    showToast('Выберите плейлист в списке.', 'error');
    return;
  }
  const btn = document.getElementById('playlist-add-btn');
  if (btn) btn.disabled = true;
  try {
    await api(`/playlists/${playlistId}/items`, {
      method: 'POST',
      body: JSON.stringify({ videoId }),
    });
    const selectEl = document.getElementById('playlist-add-select');
    const name =
      selectEl && selectEl.selectedOptions.length
        ? selectEl.selectedOptions[0].textContent
        : 'плейлист';
    showToast(`Видео добавлено в «${name}».`, 'success');
  } catch (e) {
    showToast(e.message, 'error');
  } finally {
    if (btn) btn.disabled = false;
  }
}

function hidePlaylistAddUi() {
  const wrap = document.getElementById('playlist-add-wrap');
  const select = document.getElementById('playlist-add-select');
  const btn = document.getElementById('playlist-add-btn');
  const hint = document.getElementById('playlist-add-hint');
  if (wrap) wrap.hidden = true;
  if (select) select.hidden = true;
  if (btn) btn.hidden = true;
  if (hint) hint.hidden = true;
  const layout = document.getElementById('watch-layout');
  if (layout?.dataset.videoId) {
    void resyncWatchPageAfterAuthChange();
  }
}

async function refreshPlaylistAddUi(detail) {
  const wrap = document.getElementById('playlist-add-wrap');
  const select = document.getElementById('playlist-add-select');
  const btn = document.getElementById('playlist-add-btn');
  const hint = document.getElementById('playlist-add-hint');
  if (!wrap || !select || !btn || !hint) return;

  if (!getToken() || detail.owner !== true || !detail.channelSlug) {
    hidePlaylistAddUi();
    return;
  }

  try {
    const playlists = await api(`/channels/${encodeURIComponent(detail.channelSlug)}/playlists`);
    wrap.hidden = false;
    if (!playlists.length) {
      select.hidden = true;
      btn.hidden = true;
      hint.hidden = false;
      hint.innerHTML = `Сначала <a href="#/studio">создайте плейлист</a> в личном кабинете.`;
      return;
    }

    select.replaceChildren();
    const placeholder = document.createElement('option');
    placeholder.value = '';
    placeholder.textContent = 'Выберите плейлист';
    placeholder.disabled = true;
    placeholder.selected = true;
    select.appendChild(placeholder);
    for (const p of playlists) {
      const opt = document.createElement('option');
      opt.value = p.id;
      opt.textContent = p.title;
      select.appendChild(opt);
    }
    select.hidden = false;
    btn.hidden = false;
    hint.hidden = true;
    updateWatchMoreMenu(detail);
    await refreshWatchSubscribe(detail);
  } catch {
    hidePlaylistAddUi();
  }
}

function updateCommentFormVisibility() {
  const form = document.getElementById('comment-form');
  const guest = document.getElementById('comment-guest');
  if (!form || !guest) return;
  if (getToken()) {
    form.hidden = false;
    guest.hidden = true;
  } else {
    form.hidden = true;
    guest.hidden = false;
  }
}

let watchPageDelegateBound = false;

function ensureWatchPageDelegation() {
  if (watchPageDelegateBound) return;
  watchPageDelegateBound = true;
  appEl.addEventListener('click', (e) => {
    const layout = document.getElementById('watch-layout');
    if (!layout) return;
    const videoId = layout.dataset.videoId;
    if (!videoId) return;

    if (e.target.closest('#like-btn')) {
      toggleLike(videoId);
      return;
    }
    if (e.target.closest('#dislike-btn')) {
      toggleDislike(videoId);
      return;
    }
    if (e.target.closest('#watch-more-btn')) {
      e.stopPropagation();
      const menu = document.getElementById('watch-more-menu');
      const btn = document.getElementById('watch-more-btn');
      const reportItem = document.getElementById('watch-menu-report');
      const playlistWrap = document.getElementById('playlist-add-wrap');
      const showReport = reportItem && !reportItem.hidden;
      const showPlaylist = playlistWrap && !playlistWrap.hidden;
      if (showReport && !showPlaylist) {
        openReportDialog(videoId);
        return;
      }
      if (!menu) return;
      const willOpen = menu.hidden;
      document.querySelectorAll('.comment-menu').forEach((m) => {
        m.hidden = true;
      });
      menu.hidden = !willOpen;
      if (btn) btn.setAttribute('aria-expanded', willOpen ? 'true' : 'false');
      return;
    }
    if (e.target.closest('#watch-menu-report')) {
      e.preventDefault();
      const menu = document.getElementById('watch-more-menu');
      if (menu) menu.hidden = true;
      openReportDialog(videoId);
      return;
    }
    if (e.target.closest('#playlist-add-btn')) {
      e.preventDefault();
      const selectEl = document.getElementById('playlist-add-select');
      addVideoToPlaylist(videoId, selectEl ? selectEl.value : '');
      return;
    }
    if (e.target.closest('#watch-subscribe-btn')) {
      const slug = layout.dataset.channelSlug;
      const owner = layout.dataset.owner === '1';
      if (slug) toggleWatchSubscription(slug, owner);
      return;
    }

    const commentLike = e.target.closest('.comment-like-btn');
    if (commentLike) {
      const row = commentLike.closest('.comment-item');
      if (row?.dataset.commentId) toggleCommentReaction(videoId, row.dataset.commentId, 'like');
      return;
    }
    const commentDislike = e.target.closest('.comment-dislike-btn');
    if (commentDislike) {
      const row = commentDislike.closest('.comment-item');
      if (row?.dataset.commentId) toggleCommentReaction(videoId, row.dataset.commentId, 'dislike');
      return;
    }
    const replyBtn = e.target.closest('.comment-reply-btn');
    if (replyBtn) {
      const row = replyBtn.closest('.comment-item');
      openReplyForm(videoId, row?.dataset.commentId, row);
      return;
    }
    const repliesToggle = e.target.closest('.comment-replies-toggle');
    if (repliesToggle) {
      const parentId = repliesToggle.dataset.parentId;
      const list = layout.querySelector(`.comment-replies-list[data-parent-id="${parentId}"]`);
      if (!parentId || !list) return;
      const count = repliesToggle.dataset.replyCount || '0';
      if (expandedCommentReplies.has(parentId)) {
        expandedCommentReplies.delete(parentId);
        list.hidden = true;
        list.replaceChildren();
        repliesToggle.textContent = formatRepliesToggleLabel(count, false);
        repliesToggle.setAttribute('aria-expanded', 'false');
      } else {
        expandedCommentReplies.add(parentId);
        list.hidden = false;
        repliesToggle.textContent = formatRepliesToggleLabel(count, true);
        repliesToggle.setAttribute('aria-expanded', 'true');
        loadCommentReplies(videoId, parentId, list);
      }
      return;
    }
    const commentMore = e.target.closest('.comment-more-btn');
    if (commentMore) {
      e.stopPropagation();
      const menu = commentMore.parentElement?.querySelector('.comment-menu');
      if (menu) menu.hidden = !menu.hidden;
      return;
    }
    if (e.target.closest('.comment-menu-report')) {
      const row = e.target.closest('.comment-item');
      const menu = e.target.closest('.comment-menu');
      if (menu) menu.hidden = true;
      if (row?.dataset.commentId) openCommentReportDialog(videoId, row.dataset.commentId);
      return;
    }

    const revokeBtn = e.target.closest('.video-access-revoke');
    if (revokeBtn) {
      const targetUserId = revokeBtn.getAttribute('data-user-id');
      if (targetUserId) revokeVideoAccess(videoId, targetUserId);
    }
  });

  appEl.addEventListener('change', (e) => {
    if (e.target.id === 'comment-sort-select') {
      const layout = document.getElementById('watch-layout');
      watchCommentSort = e.target.value === 'newest' ? 'newest' : 'top';
      if (layout?.dataset.videoId) loadComments(layout.dataset.videoId);
    }
  });

  appEl.addEventListener('submit', (e) => {
    const layout = document.getElementById('watch-layout');
    if (!layout?.dataset.videoId) return;
    const videoId = layout.dataset.videoId;
    if (e.target.id === 'comment-form') {
      submitComment(e, videoId);
    } else if (e.target.classList.contains('comment-reply-form')) {
      submitReply(e, videoId);
    } else if (e.target.id === 'video-access-form') {
      submitVideoAccessGrant(e, videoId);
    }
  });

  document.addEventListener('click', (e) => {
    if (!e.target.closest('#watch-more-wrap')) {
      const menu = document.getElementById('watch-more-menu');
      const btn = document.getElementById('watch-more-btn');
      if (menu) menu.hidden = true;
      if (btn) btn.setAttribute('aria-expanded', 'false');
    }
    if (!e.target.closest('.comment-menu-wrap')) {
      document.querySelectorAll('.comment-menu').forEach((m) => {
        m.hidden = true;
      });
    }
  });
}

function openReplyForm(videoId, parentId, anchorRow) {
  if (!getToken()) {
    openAuth();
    return;
  }
  if (!parentId || !anchorRow) return;
  let form = anchorRow.querySelector('.comment-reply-form');
  if (form) {
    form.querySelector('textarea')?.focus();
    return;
  }
  form = document.createElement('form');
  form.className = 'comment-reply-form';
  form.innerHTML = `
    <textarea rows="2" maxlength="5000" placeholder="Добавить ответ…" required></textarea>
    <div class="comment-reply-actions">
      <button type="button" class="btn-text comment-reply-cancel">Отмена</button>
      <button type="submit" class="btn-primary">Ответить</button>
    </div>`;
  form.dataset.parentId = parentId;
  form.querySelector('.comment-reply-cancel').addEventListener('click', () => form.remove());
  const content = anchorRow.querySelector('.comment-content');
  if (content) content.appendChild(form);
  form.querySelector('textarea')?.focus();
}

async function submitReply(ev, videoId) {
  ev.preventDefault();
  const form = ev.target;
  const parentId = form.dataset.parentId;
  const textarea = form.querySelector('textarea');
  const body = textarea?.value.trim();
  if (!parentId || !body) return;
  try {
    await api(`/videos/${videoId}/comments`, {
      method: 'POST',
      body: JSON.stringify({ body, parentId }),
    });
    form.remove();
    await loadComments(videoId);
  } catch (e) {
    alert(e.message);
  }
}

function updateVideoAccessSectionVisibility(detail) {
  const section = document.getElementById('video-access-section');
  if (!section) return;
  const show =
    detail.owner === true && detail.visibility === 'PRIVATE' && detail.status === 'READY' && getToken();
  section.hidden = !show;
}

async function refreshVideoAccessList(videoId) {
  const section = document.getElementById('video-access-section');
  const list = document.getElementById('video-access-list');
  if (!section || section.hidden || !list) return;
  list.replaceChildren();
  const loading = document.createElement('li');
  loading.className = 'muted';
  loading.textContent = 'Загрузка…';
  list.appendChild(loading);
  try {
    const entries = await api(`/videos/${videoId}/access`);
    list.replaceChildren();
    if (!entries.length) {
      const li = document.createElement('li');
      li.className = 'muted';
      li.textContent = 'Добавьте email пользователя, зарегистрированного в сервисе.';
      list.appendChild(li);
      return;
    }
    for (const entry of entries) {
      const li = document.createElement('li');
      li.className = 'video-access-item';
      const label = document.createElement('span');
      label.textContent = `${entry.displayName || entry.email} (${entry.email})`;
      const revoke = document.createElement('button');
      revoke.type = 'button';
      revoke.className = 'btn-text video-access-revoke';
      revoke.setAttribute('data-user-id', entry.userId);
      revoke.textContent = 'Убрать';
      li.append(label, revoke);
      list.appendChild(li);
    }
  } catch (e) {
    list.replaceChildren();
    const li = document.createElement('li');
    li.className = 'form-error';
    li.textContent = e.message;
    list.appendChild(li);
  }
}

async function submitVideoAccessGrant(ev, videoId) {
  ev.preventDefault();
  const input = document.getElementById('video-access-email');
  const errEl = document.getElementById('video-access-error');
  if (!input || !errEl) return;
  const email = input.value.trim();
  errEl.hidden = true;
  if (!email) return;
  try {
    await api(`/videos/${videoId}/access`, {
      method: 'POST',
      body: JSON.stringify({ email }),
    });
    input.value = '';
    showToast('Доступ выдан.', 'success');
    await refreshVideoAccessList(videoId);
  } catch (e) {
    errEl.textContent = e.message;
    errEl.hidden = false;
  }
}

async function revokeVideoAccess(videoId, targetUserId) {
  try {
    await api(`/videos/${videoId}/access/${targetUserId}`, { method: 'DELETE' });
    showToast('Доступ отозван.', 'success');
    await refreshVideoAccessList(videoId);
  } catch (e) {
    showToast(e.message, 'error');
  }
}

function wireWatchEngagement(box, detail) {
  updateCommentFormVisibility();
  updateVideoAccessSectionVisibility(detail);
}

async function mountWatchEngagement(detail) {
  const section = document.querySelector('#watch-primary-body');
  if (!section || detail.status !== 'READY') {
    return;
  }
  let box = document.getElementById('watch-engagement');
  if (box && box.dataset.videoId !== detail.id) {
    box.remove();
    box = null;
  }
  if (!box) {
    box = document.createElement('div');
    box.id = 'watch-engagement';
    box.className = 'watch-engagement';
    box.dataset.videoId = detail.id;
    box.innerHTML = `
      <section id="video-access-section" class="video-access-section" hidden aria-label="Доступ к приватному видео">
        <h2 class="video-access-title">Кому доступно</h2>
        <p class="muted video-access-hint">Приватное видео видят только вы и пользователи из списка.</p>
        <form id="video-access-form" class="video-access-form">
          <input type="email" id="video-access-email" class="video-access-email" placeholder="email@example.com" required autocomplete="email">
          <button type="submit" class="btn-secondary">Добавить</button>
        </form>
        <p id="video-access-error" class="form-error" hidden></p>
        <ul id="video-access-list" class="video-access-list"></ul>
      </section>
      <section class="comments-section" aria-label="Комментарии">
        <div class="comments-header">
          <h2 class="comments-title" id="comments-count-label">Комментарии<span id="comments-count-num" class="comments-count-num" hidden></span></h2>
          <label class="comments-sort">
            <span class="muted">Упорядочить</span>
            <select id="comment-sort-select" aria-label="Сортировка комментариев">
              <option value="top">Популярные</option>
              <option value="newest">Сначала новые</option>
            </select>
          </label>
        </div>
        <form id="comment-form" class="comment-form comment-form--watch" hidden>
          <textarea id="comment-body" rows="1" maxlength="5000" placeholder="Введите комментарий" required></textarea>
          <button type="submit" class="btn-primary">Комментировать</button>
        </form>
        <p id="comment-guest" class="muted" hidden>Войдите, чтобы комментировать</p>
        <ul id="comments-list" class="comments-list"></ul>
      </section>`;
    section.appendChild(box);
  }
  const sortSelect = document.getElementById('comment-sort-select');
  if (sortSelect) sortSelect.value = watchCommentSort;
  wireWatchEngagement(box, detail);
  await refreshPlaylistAddUi(detail);
  await refreshVideoAccessList(detail.id);
  await loadComments(detail.id);
}

async function refreshLikeState(videoId) {
  try {
    const state = await api(`/videos/${videoId}/like`);
    applyVideoReactionUi(state);
  } catch {
    applyVideoReactionUi({ liked: false, disliked: false, likeCount: 0 });
  }
}

async function toggleLike(videoId) {
  if (!getToken()) {
    openAuth();
    return;
  }
  try {
    const state = await api(`/videos/${videoId}/like`, { method: 'PUT' });
    applyVideoReactionUi(state);
  } catch (e) {
    alert(e.message);
  }
}

function patchWatchMetaFromLike() {
  /* лайки отображаются только в панели реакций */
}

async function loadComments(videoId) {
  const list = document.getElementById('comments-list');
  if (!list) return;
  expandedCommentReplies.clear();
  try {
    const [page, countResp] = await Promise.all([
      api(`/videos/${videoId}/comments?page=0&size=50&sort=${watchCommentSort}`),
      api(`/videos/${videoId}/comments/count`),
    ]);
    const total = countResp?.total ?? page.totalElements ?? 0;
    updateCommentsCountLabel(total);
    if (!page.items || page.items.length === 0) {
      list.innerHTML = '<li class="muted comment-empty">Пока нет комментариев</li>';
      return;
    }
    list.replaceChildren();
    for (const c of page.items) {
      const row = buildCommentRow(c, videoId);
      const toggle = row.querySelector('.comment-replies-toggle');
      if (toggle && c.replyCount) toggle.dataset.replyCount = String(c.replyCount);
      list.appendChild(row);
    }
  } catch (e) {
    list.innerHTML = `<li class="form-error">${escapeHtml(e.message)}</li>`;
  }
}

async function submitComment(ev, videoId) {
  ev.preventDefault();
  const textarea = document.getElementById('comment-body');
  const body = textarea.value.trim();
  if (!body) return;
  try {
    await api(`/videos/${videoId}/comments`, {
      method: 'POST',
      body: JSON.stringify({ body }),
    });
    textarea.value = '';
    await loadComments(videoId);
  } catch (e) {
    alert(e.message);
  }
}

function viewRecordedStorageKey(videoId) {
  const user = getUser();
  const scope = user?.userId || 'anon';
  return `${VIEW_RECORDED_PREFIX}${scope}:${videoId}`;
}

const VIEW_COUNT_THRESHOLD = 0.8;

function hasReachedViewThreshold(videoEl) {
  const duration = videoEl.duration;
  if (!Number.isFinite(duration) || duration <= 0) {
    return false;
  }
  const ratio = videoEl.currentTime / duration;
  if (!Number.isFinite(ratio)) {
    return false;
  }
  return ratio >= VIEW_COUNT_THRESHOLD;
}

function attachViewOnProgress(videoEl, videoId) {
  const storageKey = viewRecordedStorageKey(videoId);
  let durationReady = false;

  const teardown = () => {
    videoEl.removeEventListener('timeupdate', onProgress);
    videoEl.removeEventListener('ended', onProgress);
    videoEl.removeEventListener('seeked', onProgress);
    videoEl.removeEventListener('loadedmetadata', onMetadata);
  };

  const maybeRecordView = async () => {
    if (!durationReady || sessionStorage.getItem(storageKey)) {
      return;
    }
    if (!hasReachedViewThreshold(videoEl)) {
      return;
    }
    try {
      await api(`/videos/${videoId}/views`, { method: 'POST' });
      sessionStorage.setItem(storageKey, '1');
      teardown();
      const detail = await api(`/videos/${videoId}`);
      patchWatchMeta(detail);
    } catch {
      /* не блокируем воспроизведение */
    }
  };

  const onProgress = () => {
    void maybeRecordView();
  };

  const onMetadata = () => {
    durationReady = Number.isFinite(videoEl.duration) && videoEl.duration > 0;
    if (durationReady) {
      void maybeRecordView();
    }
  };

  videoEl.addEventListener('loadedmetadata', onMetadata);
  videoEl.addEventListener('durationchange', onMetadata);
  if (videoEl.readyState >= 1) {
    onMetadata();
  }
  videoEl.addEventListener('timeupdate', onProgress);
  videoEl.addEventListener('ended', onProgress);
  videoEl.addEventListener('seeked', onProgress);
}

function renderPlayerArea(detail, playbackUrl, errorMessage) {
  const wrap = document.createElement('div');
  wrap.className = 'player-wrap';
  wrap.id = 'watch-player-wrap';
  if (detail.status === 'READY' && playbackUrl) {
    const video = document.createElement('video');
    video.controls = true;
    video.playsInline = true;
    video.preload = 'metadata';
    video.src = playbackUrl;
    attachViewOnProgress(video, detail.id);
    wrap.appendChild(video);
  } else if (detail.status === 'READY' && errorMessage) {
    const p = document.createElement('p');
    p.className = 'form-error';
    p.textContent = errorMessage;
    wrap.appendChild(p);
  } else if (
    detail.status === 'PROCESSING' ||
    detail.status === 'UPLOADING' ||
    detail.status === 'PENDING_MODERATION'
  ) {
    const p = document.createElement('p');
    p.className = 'thumb-placeholder';
    p.id = 'watch-processing-msg';
    p.textContent =
      detail.status === 'UPLOADING'
        ? 'Завершаем загрузку…'
        : 'Создаём превью и проверяем файл…';
    wrap.appendChild(p);
  } else if (detail.status === 'FAILED') {
    const p = document.createElement('p');
    p.className = 'form-error';
    p.textContent = 'Обработка не удалась';
    wrap.appendChild(p);
  } else {
    const p = document.createElement('p');
    p.className = 'status-banner';
    p.textContent = `Статус: ${detail.status}`;
    wrap.appendChild(p);
  }
  return wrap;
}

async function paintWatchPage(detail, options = { fullRender: true }) {
  let playbackUrl = watchPageState.playbackUrl;
  let playbackError = null;

  const becameReady =
    detail.status === 'READY' &&
    (watchPageState.videoId !== detail.id || watchPageState.status !== 'READY' || !playbackUrl);

  if (becameReady) {
    try {
      const playback = await api(`/videos/${detail.id}/playback`);
      playbackUrl = playback.playbackUrl;
    } catch (e) {
      playbackError = e.message;
      playbackUrl = null;
    }
  }

  watchPageState = {
    videoId: detail.id,
    status: detail.status,
    playbackUrl: detail.status === 'READY' ? playbackUrl : null,
  };

  const existingLayout = document.getElementById('watch-layout');
  if (!options.fullRender && existingLayout && becameReady) {
    const playerHost = document.getElementById('watch-player-host');
    if (playerHost) {
      playerHost.replaceChildren(renderPlayerArea(detail, playbackUrl, playbackError));
    }
    patchWatchMeta(detail);
    patchWatchStatusBanner(detail);
    await syncWatchOwnerUi(detail);
    await refreshWatchChannelStats(detail);
    await refreshLikeState(detail.id);
    await mountWatchEngagement(detail);
    return;
  }

  if (!options.fullRender && existingLayout && !becameReady) {
    patchWatchMeta(detail);
    patchWatchStatusBanner(detail);
    await syncWatchOwnerUi(detail);
    await refreshWatchChannelStats(detail);
    if (detail.status === 'READY') {
      await mountWatchEngagement(detail);
    }
    return;
  }

  expandedCommentReplies.clear();
  watchCommentSort = 'top';
  watchSidebarFilter = 'all';
  ensureWatchPageDelegation();

  const playerNode = renderPlayerArea(detail, playbackUrl, playbackError);
  appEl.replaceChildren();
  teardownFeedLayout();

  const layout = document.createElement('div');
  layout.className = 'watch-layout';
  layout.id = 'watch-layout';
  layout.dataset.videoId = detail.id;
  layout.dataset.channelSlug = detail.channelSlug || '';
  layout.dataset.owner = detail.owner ? '1' : '0';

  const channelHref = detail.channelSlug
    ? `#/channel/${escapeHtml(detail.channelSlug)}`
    : null;
  const channelInitialChar = channelInitial(detail.channelTitle || 'C');

  const section = document.createElement('section');
  section.className = 'watch-primary';

  section.innerHTML = `
    <div id="watch-player-host"></div>
    <div class="watch-primary__body" id="watch-primary-body">
      <h1 class="watch-title">${escapeHtml(detail.title)}</h1>
      <div class="watch-actions-bar">
        <div class="watch-channel-row">
          ${
            channelHref
              ? `<a class="watch-channel-avatar" href="${channelHref}" aria-hidden="true">${escapeHtml(channelInitialChar)}</a>`
              : `<span class="watch-channel-avatar" aria-hidden="true">${escapeHtml(channelInitialChar)}</span>`
          }
          <div class="watch-channel-text">
            ${
              channelHref
                ? `<a class="watch-channel-name" href="${channelHref}">${escapeHtml(detail.channelTitle || '')}</a>`
                : `<span class="watch-channel-name">${escapeHtml(detail.channelTitle || '')}</span>`
            }
            <p class="watch-channel-subs muted" id="watch-channel-subs"></p>
          </div>
          <button type="button" id="watch-subscribe-btn" class="btn-watch-subscribe" hidden>Подписаться</button>
        </div>
        <div class="watch-engagement-bar">
          <div class="watch-reactions-pill" role="group" aria-label="Оценка видео">
            <button type="button" id="like-btn" class="btn-icon watch-reaction" aria-label="Нравится">${ICON_THUMB_UP}</button>
            <span id="like-count" class="watch-like-count"></span>
            <span class="watch-reactions-divider" aria-hidden="true"></span>
            <button type="button" id="dislike-btn" class="btn-icon watch-reaction" aria-label="Не нравится">${ICON_THUMB_DOWN}</button>
          </div>
          <div id="watch-more-wrap" class="watch-more-wrap">
            <button type="button" id="watch-more-btn" class="watch-more-btn watch-flag-btn" aria-label="Пожаловаться" aria-haspopup="menu">${ICON_FLAG}</button>
            <div id="watch-more-menu" class="watch-more-menu" hidden role="menu">
              <button type="button" id="watch-menu-report" role="menuitem" hidden>Пожаловаться</button>
              <span id="playlist-add-wrap" class="playlist-add-wrap watch-more-playlist" hidden>
                <select id="playlist-add-select" class="playlist-add-select" aria-label="Плейлист" hidden>
                  <option value="">Выберите плейлист</option>
                </select>
                <button type="button" id="playlist-add-btn" class="watch-more-menu-item" role="menuitem" hidden>В плейлист</button>
                <span id="playlist-add-hint" class="playlist-add-hint muted" hidden></span>
              </span>
            </div>
          </div>
        </div>
      </div>
      <p class="status-banner" id="watch-status-banner" hidden></p>
      <div class="watch-info-panel">
        <p class="watch-info-stats" id="watch-info-stats"></p>
        <p class="watch-desc" id="watch-desc" data-bound="1"></p>
      </div>
    </div>`;

  section.querySelector('#watch-player-host').appendChild(playerNode);

  const banner = section.querySelector('#watch-status-banner');
  const statusText = watchStatusBannerText(detail);
  banner.hidden = detail.status === 'READY' || !statusText;
  banner.textContent = statusText;

  const aside = document.createElement('aside');
  aside.className = 'watch-sidebar';
  const channelFilterLabel = detail.channelTitle ? `От: ${detail.channelTitle}` : 'С этого канала';
  aside.innerHTML = `
    <div class="watch-sidebar-filters" id="watch-sidebar-filters">
      <button type="button" class="watch-filter-chip watch-filter-chip--active" data-sidebar-filter="all">Все видео</button>
      <button type="button" class="watch-filter-chip" data-sidebar-filter="channel" ${detail.channelSlug ? '' : 'hidden'}>${escapeHtml(channelFilterLabel)}</button>
    </div>
    <div id="watch-related-list" class="watch-related-list" aria-label="Другие видео"></div>`;

  layout.append(section, aside);
  appEl.appendChild(layout);

  patchWatchMeta(detail);
  await syncWatchOwnerUi(detail);
  await refreshWatchChannelStats(detail);
  await refreshLikeState(detail.id);
  wireWatchSidebarFilters(detail);
  await loadWatchSidebar(detail, watchSidebarFilter);

  if (detail.status === 'READY') {
    recordWatchHistory(detail);
    await mountWatchEngagement(detail);
  } else {
    const stale = document.getElementById('watch-engagement');
    if (stale) stale.remove();
  }
}

let uploadChannelSlug = null;

function appendUploadPlaylistOption(playlist, selectIt = false) {
  const select = document.getElementById('upload-playlist-select');
  if (!select || !playlist?.id) return;
  const exists = [...select.options].some((o) => o.value === playlist.id);
  if (!exists) {
    const opt = document.createElement('option');
    opt.value = playlist.id;
    opt.textContent = playlist.title;
    select.appendChild(opt);
  }
  if (selectIt) {
    select.value = playlist.id;
  }
}

async function createPlaylistOnUpload(title) {
  if (!uploadChannelSlug) {
    throw new Error('Не удалось определить канал');
  }
  const trimmed = (title || '').trim();
  if (!trimmed) return null;
  return api(`/channels/${encodeURIComponent(uploadChannelSlug)}/playlists`, {
    method: 'POST',
    body: JSON.stringify({ title: trimmed, visibility: 'PUBLIC' }),
  });
}

async function loadUploadPlaylists() {
  const select = document.getElementById('upload-playlist-select');
  if (!select) return;
  uploadChannelSlug = null;
  try {
    const channel = await api('/me/channel');
    uploadChannelSlug = channel.slug;
    const playlists = await api(`/channels/${encodeURIComponent(channel.slug)}/playlists`);
    for (const p of playlists || []) {
      appendUploadPlaylistOption(p);
    }
  } catch {
    /* плейлисты необязательны */
  }
}

function bindUploadPlaylistCreate() {
  const btn = document.getElementById('upload-playlist-create-btn');
  if (!btn) return;
  btn.addEventListener('click', async () => {
    const errEl = document.getElementById('upload-playlist-create-error');
    const input = document.getElementById('upload-playlist-new-title');
    errEl.hidden = true;
    btn.disabled = true;
    try {
      const created = await createPlaylistOnUpload(input.value);
      if (!created) {
        errEl.textContent = 'Введите название плейлиста';
        errEl.hidden = false;
        return;
      }
      appendUploadPlaylistOption(created, true);
      input.value = '';
    } catch (e) {
      errEl.textContent = e.message;
      errEl.hidden = false;
    } finally {
      btn.disabled = false;
    }
  });
}

function bindUploadThumbnailPreview() {
  const thumbInput = document.querySelector('#upload-form input[name="thumbnail"]');
  const preview = document.getElementById('upload-thumb-preview');
  if (!thumbInput || !preview) return;
  thumbInput.addEventListener('change', () => {
    preview.hidden = true;
    preview.innerHTML = '';
    const file = thumbInput.files?.[0];
    if (!file) return;
    const url = URL.createObjectURL(file);
    preview.innerHTML = `<img src="${url}" alt="Превью">`;
    preview.hidden = false;
  });
}

function renderUpload() {
  clearWatchPoll();
  teardownFeedLayout();
  if (!getToken()) {
    appEl.innerHTML =
      '<h1 class="page-title">Загрузка</h1><p class="empty-state">Нужен вход. <button type="button" class="btn-primary" id="open-auth">Войти</button></p>';
    document.getElementById('open-auth').addEventListener('click', openAuth);
    return;
  }

  appEl.innerHTML = `
    <div class="upload-page">
      <h1 class="page-title upload-page__title">Загрузка видео</h1>
      <form class="upload-form" id="upload-form">
        <label class="field">
          <span>Название (обязательное поле)</span>
          <input type="text" name="title" required maxlength="200">
        </label>
        <label class="field">
          <span>Описание</span>
          <textarea name="description" maxlength="5000"></textarea>
        </label>
        <label class="field">
          <span>Видимость</span>
          <select name="visibility">
            <option value="PUBLIC">Публичное — в ленте и поиске</option>
            <option value="UNLISTED">По ссылке — не в ленте, но откроется у любого с URL</option>
            <option value="PRIVATE">Приватное — только вы (и выбранные email) в «Моём канале»</option>
          </select>
          <span class="field-hint muted">После загрузки видео отправится на модерацию. «По ссылке» — не в ленте, но по URL. «Приватное» — по email на странице просмотра.</span>
        </label>
        <label class="field">
          <span>Превью</span>
          <input type="file" name="thumbnail" accept="image/jpeg,image/png,.jpg,.jpeg,.png">
          <span class="field-hint muted">Необязательно — если не выбрать, будет первый кадр из видео.</span>
        </label>
        <div id="upload-thumb-preview" class="upload-thumb-preview" hidden></div>
        <div class="field upload-playlist-wrap">
          <span>Плейлист</span>
          <select name="playlistId" id="upload-playlist-select">
            <option value="">Не добавлять</option>
          </select>
          <div class="playlist-create-form upload-playlist-create" id="upload-playlist-create-form">
            <input type="text" id="upload-playlist-new-title" placeholder="Название нового плейлиста" maxlength="200" autocomplete="off">
            <button type="button" class="btn-secondary" id="upload-playlist-create-btn">Создать</button>
          </div>
          <p id="upload-playlist-create-error" class="form-error" hidden></p>
          <span class="field-hint muted">Если в списке нет подходящего — создайте плейлист здесь или укажите название и нажмите «Загрузить».</span>
        </div>
        <label class="field">
          <span>Файл MP4</span>
          <input type="file" name="file" accept="video/mp4,.mp4" required>
        </label>
        <div class="progress" id="upload-progress-wrap" hidden aria-hidden="true"><div id="upload-progress"></div></div>
        <p id="upload-status" class="muted"></p>
        <p id="upload-error" class="form-error" hidden></p>
        <button type="submit" class="btn-primary" id="upload-submit">Загрузить</button>
      </form>
    </div>`;

  document.getElementById('upload-form').addEventListener('submit', onUploadSubmit);
  bindUploadThumbnailPreview();
  bindUploadPlaylistCreate();
  loadUploadPlaylists();
}

const UPLOAD_CONTENT_TYPE = 'video/mp4';

function uploadToPresignedUrl(url, file, onProgress, contentType = UPLOAD_CONTENT_TYPE) {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open('PUT', url);
  xhr.setRequestHeader('Content-Type', contentType);
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && onProgress) {
        onProgress(Math.round((e.loaded / e.total) * 100));
      }
    };
    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        resolve();
      } else {
        reject(
          new Error(
            `Загрузка в хранилище: HTTP ${xhr.status}. ` +
              'Проверьте MINIO_PUBLIC_ENDPOINT/CORS (см. docs/deployment.md).'
          )
        );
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
  const progressWrap = document.getElementById('upload-progress-wrap');
  errEl.hidden = true;
  submitBtn.disabled = true;
  if (progressWrap) {
    progressWrap.hidden = true;
  }
  if (bar) {
    bar.style.width = '0%';
  }

  const file = form.file.files[0];
  if (!file) {
    errEl.textContent = 'Выберите файл';
    errEl.hidden = false;
    submitBtn.disabled = false;
    return;
  }
  const nameOk = /\.mp4$/i.test(file.name);
  const typeOk = !file.type || file.type === UPLOAD_CONTENT_TYPE || file.type === 'application/octet-stream';
  if (!nameOk || !typeOk) {
    errEl.textContent = 'Нужен файл .mp4';
    errEl.hidden = false;
    submitBtn.disabled = false;
    return;
  }

  const thumbFile = form.thumbnail?.files?.[0];
  if (thumbFile) {
    const thumbType = thumbFile.type === 'image/png' ? 'image/png' : 'image/jpeg';
    const thumbNameOk = /\.(jpe?g|png)$/i.test(thumbFile.name);
    const thumbTypeOk =
      thumbFile.type === 'image/jpeg' || thumbFile.type === 'image/png' || !thumbFile.type;
    if (!thumbNameOk && !thumbTypeOk) {
      errEl.textContent = 'Превью: только JPEG или PNG';
      errEl.hidden = false;
      submitBtn.disabled = false;
      return;
    }
  }

  let playlistId = form.playlistId?.value?.trim() || '';
  const newPlaylistTitle = document.getElementById('upload-playlist-new-title')?.value?.trim() || '';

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
    if (thumbFile) {
      const contentType = thumbFile.type === 'image/png' ? 'image/png' : 'image/jpeg';
      statusEl.textContent = 'Загрузка превью…';
      const thumbInit = await api(`/videos/${init.videoId}/thumbnail/upload`, {
        method: 'POST',
        body: JSON.stringify({ contentType }),
      });
      await uploadToPresignedUrl(thumbInit.uploadUrl, thumbFile, null, contentType);
      await api(`/videos/${init.videoId}/thumbnail/complete`, { method: 'POST' });
    }
    statusEl.textContent = 'Загрузка в хранилище…';
    if (progressWrap) progressWrap.hidden = false;
    bar.style.width = '0%';
    await uploadToPresignedUrl(init.uploadUrl, file, (pct) => {
      bar.style.width = `${pct}%`;
    });
    statusEl.textContent = 'Завершение…';
    const detail = await api(`/videos/${init.videoId}/upload/complete`, { method: 'POST' });
    if (!playlistId && newPlaylistTitle) {
      try {
        const created = await createPlaylistOnUpload(newPlaylistTitle);
        if (created?.id) playlistId = created.id;
      } catch (plErr) {
        statusEl.textContent = `Загружено, но плейлист не создан: ${plErr.message}`;
      }
    }
    if (playlistId) {
      try {
        await api(`/playlists/${playlistId}/items`, {
          method: 'POST',
          body: JSON.stringify({ videoId: detail.id }),
        });
      } catch (plErr) {
        statusEl.textContent = `Загружено, но не удалось добавить в плейлист: ${plErr.message}`;
      }
    }
    statusEl.textContent = 'Видео отправлено на обработку и модерацию…';
    location.hash = `#/watch/${detail.id}`;
  } catch (e) {
    if (progressWrap) progressWrap.hidden = true;
    errEl.textContent = e.message;
    errEl.hidden = false;
    submitBtn.disabled = false;
    if ((e.status === 401 || e.status === 403) && !getToken()) {
      statusEl.textContent = '';
      setTimeout(() => openAuth(), 0);
    }
  }
}

function route() {
  const r = parseRoute();
  syncSearchInput();
  if (r.name === 'home') renderHome();
  else if (r.name === 'watch') renderWatch(r.id);
  else if (r.name === 'upload') renderUpload();
  else if (r.name === 'search') renderSearch(r.q);
  else if (r.name === 'history') renderHistory();
  else if (r.name === 'liked') renderLiked();
  else if (r.name === 'playlists') renderPlaylistsLibrary();
  else if (r.name === 'channel') renderChannel(r.slug);
  else if (r.name === 'studio') renderChannelStudio();
  else if (r.name === 'moderation') renderModeration();
  else if (r.name === 'admin') renderAdmin();
  else if (r.name === 'playlist') renderPlaylist(r.id);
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
  const user = getUser();
  if (!user) {
    openAuth();
    return;
  }
  if (userMenuOpen) {
    closeUserMenu();
    authBtn.setAttribute('aria-expanded', 'false');
    return;
  }
  buildUserMenu();
  if (userMenuEl) {
    userMenuEl.hidden = false;
  }
  userMenuOpen = true;
  authBtn.setAttribute('aria-expanded', 'true');
});

const authWrapEl = document.getElementById('auth-wrap');
document.addEventListener('click', (e) => {
  if (!userMenuOpen || !authWrapEl) {
    return;
  }
  if (!authWrapEl.contains(e.target)) {
    closeUserMenu();
    authBtn?.setAttribute('aria-expanded', 'false');
  }
});

document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape' && userMenuOpen) {
    closeUserMenu();
    authBtn?.setAttribute('aria-expanded', 'false');
  }
});

authCancel.addEventListener('click', () => authDialog.close());

if (reportCancel) {
  reportCancel.addEventListener('click', () => reportDialog.close());
}

if (reportForm) {
  reportForm.addEventListener('submit', async (ev) => {
    ev.preventDefault();
    reportError.hidden = true;
    const reason = reportReason.value.trim();
    if (!reportTarget.videoId || !reason) {
      reportError.textContent = 'Укажите причину жалобы';
      reportError.hidden = false;
      return;
    }
    reportSubmit.disabled = true;
    try {
      if (reportTarget.kind === 'comment' && reportTarget.commentId) {
        await api(`/videos/${reportTarget.videoId}/comments/${reportTarget.commentId}/reports`, {
          method: 'POST',
          body: JSON.stringify({ reason }),
        });
      } else {
        await api(`/videos/${reportTarget.videoId}/reports`, {
          method: 'POST',
          body: JSON.stringify({ reason }),
        });
      }
      reportDialog.close();
      reportTarget = { kind: 'video', videoId: null, commentId: null };
      showToast('Жалоба отправлена на рассмотрение.', 'success');
    } catch (e) {
      reportError.textContent = e.message;
      reportError.hidden = false;
    } finally {
      reportSubmit.disabled = false;
    }
  });
}

if (modPreviewClose) {
  modPreviewClose.addEventListener('click', closeModPreviewDialog);
}
if (modPreviewDialog) {
  modPreviewDialog.addEventListener('close', () => {
    if (modPreviewVideo) {
      modPreviewVideo.pause();
      modPreviewVideo.removeAttribute('src');
      modPreviewVideo.load();
    }
    modPreviewVideoId = null;
  });
}
if (modPreviewApprove) {
  modPreviewApprove.addEventListener('click', () => {
    if (!modPreviewVideoId) return;
    moderatePublication(modPreviewVideoId, 'APPROVE', { closePreview: true });
  });
}
if (modPreviewReject) {
  modPreviewReject.addEventListener('click', () => {
    if (!modPreviewVideoId) return;
    moderatePublication(modPreviewVideoId, 'REJECT', { closePreview: true });
  });
}

if (modRejectCancel) {
  modRejectCancel.addEventListener('click', () => finishModRejectPrompt(null));
}
if (modRejectDialog) {
  modRejectDialog.addEventListener('cancel', (ev) => {
    ev.preventDefault();
    finishModRejectPrompt(null);
  });
}
if (modRejectForm) {
  modRejectForm.addEventListener('submit', (ev) => {
    ev.preventDefault();
    const text = modRejectReason?.value.trim() || '';
    if (!text) {
      if (modRejectError) {
        modRejectError.textContent = 'Укажите сообщение при отклонении.';
        modRejectError.hidden = false;
      }
      return;
    }
    finishModRejectPrompt(text);
  });
}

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

const searchForm = document.getElementById('search-form');
const searchInputEl = document.getElementById('search-input');
if (searchForm) {
  searchForm.addEventListener('submit', (ev) => {
    ev.preventDefault();
    const q = searchInputEl?.value.trim() || '';
    if (q.length < 2) return;
    saveSearchQuery(q);
    hideSearchSuggestions();
    location.hash = `#/search?q=${encodeURIComponent(q)}`;
  });
}

if (searchInputEl) {
  searchInputEl.addEventListener('focus', () => renderSearchSuggestions());
  searchInputEl.addEventListener('blur', () => {
    setTimeout(hideSearchSuggestions, 150);
  });
}

document.addEventListener('click', (e) => {
  const wrap = document.querySelector('.search-form-wrap');
  if (wrap && !wrap.contains(e.target)) {
    hideSearchSuggestions();
  }
});

applyTheme(getTheme());

window.addEventListener('hashchange', route);
updateAuthButton();
route();