'use strict';
/* common-loading: 모든 서버 요청(fetch)에 로딩바를 공통 적용. 화면별 코드는 고칠 필요 없음 */
(function () {
  var hide = null;          // 막대를 지우는 예약
  var MAX_WAIT = 30000;    // 응답이 없어도 30초 뒤에는 화면 잠금을 풀어 줌
  var realFetch = window.fetch.bind(window);
  var total = 0, writes = 0, timer = null, bar = null, block = null;

  function layer(name) {
    var el = document.createElement('div');
    el.className = name;               // CSP 때문에 인라인 style 대신 클래스 사용
    document.body.appendChild(el);     // body 직속: Vue가 화면을 다시 그려도 유지
    return el;
  }
  function paint() {
    if (!bar) { bar = layer('load-bar'); block = layer('load-block'); }
    // 저장·수정·삭제 중에는 즉시 터치를 막아 두 번 등록되는 것을 방지
    block.classList.toggle('on', writes > 0);
    if (total === 0) {
      clearTimeout(timer); timer = null;
      clearTimeout(hide); hide = setTimeout(function () { bar.classList.remove('on'); }, 600);  // 0.6초 뒤 지움
    } else if (!timer) {
      clearTimeout(hide); bar.classList.add('on');   // 요청 즉시 표시
    }
  }
  window.fetch = function (input, init) {
    // 입력 중에 보내는 '사용 중' 신호는 로딩바와 터치 차단 없이 조용히 처리
    if (input === '/api/auth/ping') { return realFetch(input, init); }
    var method = ((init && init.method) || (input && input.method) || 'GET').toUpperCase();
    var write = method !== 'GET' && method !== 'HEAD';
    var finished = false;
    total += 1; if (write) { writes += 1; }
    paint();
    var guard = setTimeout(done, MAX_WAIT);
    function done() {
      if (finished) { return; }        // 한 요청은 한 번만 차감
      finished = true; clearTimeout(guard);
      total -= 1; if (write) { writes -= 1; }
      paint();
    }
    // 성공·실패 모두 로딩을 끄고 결과는 그대로 전달
    return realFetch(input, init).then(
      function (res) { done(); return res; },
      function (err) { done(); throw err; }
    );
  };
})();

'use strict';
const { createApp, h, reactive } = Vue;
// apis: API 관리 목록, checking: 점검 중인 API 번호(0이면 없음, 중복 클릭 방지)
// filter: API 목록의 상태 필터('' = 전체), theme: 화면 모드(auto/light/dark)
const s = reactive({ view: 'loading', posts: [], post: null, page: 0, error: '', form: {},
  apis: [], checking: 0, filter: '', theme: 'auto',
  options: null, notice: '', saving: false, detail: null, sqlView: null, descEdit: null,
  audit: { items: [], next: null, hours: 24, errorOnly: false, user: '', path: '', busy: false, again: false, loaded: false, open: 0 },
  events: [], rules: [], ruleNotice: '', savingRule: '',
  cwe: { code: '', sent: '', busy: false, result: null },
  draft: null, draftNote: '',
  admin: false, shared: [], isPublic: '',
  members: [], temp: null, done: '' });   // 회원 관리, 안내 문구   // 관리자 메뉴 표시, 공개 글   // 임시 저장: 이어 쓸 저장본, 상태 문구   // 보안 탭: 탐지 목록과 기준   // options: API 등록 화면의 선택 목록

// ---- 다국어: DB 번역 → 선택 언어 파일 → 영어 → 한국어 순 ----
const FILES = window.I18N || {};
const i18n = reactive({ lang: 'ko', db: {}, langs: Object.keys(FILES).map(c => ({ code: c, name: FILES[c]['lang.name'] })) });
const own = (d, k) => (d && Object.prototype.hasOwnProperty.call(d, k) ? d[k] : '');
const t = (key, arg) => String(own(i18n.db, key) || own(FILES[i18n.lang], key) || own(FILES.en, key) || own(FILES.ko, key) || key)
  .replace('{0}', arg === undefined ? '{0}' : arg);
// 서버의 한국어 오류 문구를 ko 사전(srv.*)에서 찾아 번역. {0} 은 서버가 끼워 넣은 값. 못 찾으면 원문
const serverText = m => {
  const key = Object.keys(FILES.ko || {}).find(k => {
    if (k.indexOf('srv.') !== 0) return false;
    const p = FILES.ko[k].split('{0}');
    return p.length === 1 ? p[0] === m
      : m.length >= p[0].length + p[1].length && m.indexOf(p[0]) === 0 && m.slice(m.length - p[1].length) === p[1];
  });
  if (!key) return m;
  const p = FILES.ko[key].split('{0}');
  return p.length === 1 ? t(key) : t(key, m.slice(p[0].length, m.length - p[1].length));
};
const setLang = code => {
  if (!/^[a-z]{2,3}(_[A-Z]{2})?$/.test(code)) return;   // 주소에 넣는 값이므로 형식 확인
  i18n.lang = code; i18n.db = {};
  document.documentElement.lang = code.replace('_', '-');   // 한·중·일 한자 글꼴을 언어에 맞게
  document.title = t('app.title');
  // 파일 사전으로 먼저 그리고, DB 번역은 도착하면 덮어씀(서버가 느려도 화면이 멈추지 않음)
  fetch('/api/i18n/' + code).then(r => (r.ok ? r.json() : {})).then(d => {
    if (i18n.lang === code) { i18n.db = d; document.title = t('app.title'); }
  }).catch(() => { /* 파일 사전 사용 */ });
};
const pickLang = code => { try { localStorage.setItem('lang', code); } catch (e) { /* 저장 불가여도 적용 */ } setLang(code); };
const firstLang = () => {
  try { const v = localStorage.getItem('lang'); if (v) return v; } catch (e) { /* 브라우저 언어 사용 */ }
  const n = String((window.navigator && window.navigator.language) || 'ko').slice(0, 2);
  return { ko: 'ko', ja: 'ja', zh: 'zh_CN' }[n] || 'en';
};
setLang(firstLang());
fetch('/api/i18n').then(r => (r.ok ? r.json() : null)).then(list => {
  if (!list || !list.length) return;
  i18n.langs = list;
  if (!list.some(l => l.code === i18n.lang)) setLang('ko');   // 사용 중지된 언어
}).catch(() => { /* 파일 목록 사용 */ });
const langSelect = () => pickBox('lang', t('lang.label'), i18n.lang, i18n.langs.map(l => [l.code, l.name]), pickLang);

// ---- 화면 모드(다크 모드) ----
const THEMES = { auto: '자동', light: '라이트', dark: '다크' };
const applyTheme = t => {
  s.theme = t;
  // 자동이면 속성을 지워서 CSS 의 prefers-color-scheme(휴대폰 설정)이 결정하게 함
  if (t === 'auto') document.documentElement.removeAttribute('data-theme');
  else document.documentElement.setAttribute('data-theme', t);
  try { localStorage.setItem('theme', t); } catch (e) { /* 저장이 막혀도(사생활 보호 모드 등) 화면은 정상 동작 */ }
};
let savedTheme = 'auto';
try { savedTheme = localStorage.getItem('theme') || 'auto'; } catch (e) { /* 읽기 실패 시 자동 */ }
// 저장값이 예상 밖이면(손상, 옛 버전) 자동으로 되돌림
applyTheme(Object.keys(THEMES).includes(savedTheme) ? savedTheme : 'auto');

// 배포된 화면 버전: index.html 이 app.js 주소 뒤에 붙인 ?v=해시. 휴대폰이 새 화면을 쓰는지 확인하는 용도
// (옵셔널 체이닝 ?. 은 서버의 구버전 node 가 문법 오류로 거부하므로 쓰지 않음)
const VERSION = (((document.querySelector('script[src*="app.js"]') || {}).src || '').match(/v=(\w+)/) || [])[1] || '개발';

// ---- 미사용 자동 로그아웃과 임시 저장 ----
const IDLE_MS = 30 * 60 * 1000;          // 서버 app.session.idle-minutes 와 같은 값
const PING_MS = 60 * 1000;               // 입력 중 서버에 알리는 간격(최대 1분에 한 번)
const DRAFT_MS = 24 * 60 * 60 * 1000;    // 임시 저장 보관 시간
// 저장소가 막혀도 화면은 동작해야 하므로 모두 try
const store = {
  get: k => { try { return localStorage.getItem(k); } catch (e) { return null; } },
  set: (k, v) => { try { localStorage.setItem(k, v); return true; } catch (e) { return false; } },
  del: k => { try { localStorage.removeItem(k); } catch (e) { /* 무시 */ } },
  keys: () => { try { return Object.keys(localStorage); } catch (e) { return []; } }
};
let knownUser = false;   // 이번에 열린 화면에서 로그인 아이디를 확인했는지
let lastInput = Date.now(), lastContact = Date.now(), dirty = false, draftTimer = null;
const loggedIn = () => !['loading', 'error', 'login', 'signup'].includes(s.view);
// 여러 탭을 열었을 때 한 탭이라도 쓰고 있으면 로그아웃하지 않도록 마지막 입력 시각을 공유
const touchNow = () => { lastInput = Date.now(); store.set('lastInput', String(lastInput)); };
const idleFor = () => Date.now() - Math.max(lastInput, Number(store.get('lastInput')) || 0);

const draftKey = () => {
  const uid = store.get('uid');          // 계정별로 분리. 모르면 임시 저장하지 않음
  return uid ? 'draft:' + uid + ':' + (s.form.id || 'new') : null;
};
const flushDraft = () => {
  clearTimeout(draftTimer);
  if (!dirty || s.view !== 'edit' || !draftKey()) return;
  const ok = store.set(draftKey(), JSON.stringify({ title: s.form.title || '', content: s.form.content || '', categoryCd: s.form.categoryCd, at: Date.now() }));
  if (ok) { dirty = false; s.draftNote = t('draft.saved'); } else s.draftNote = t('draft.failed');
};
const dropDraft = () => { clearTimeout(draftTimer); dirty = false; if (draftKey()) store.del(draftKey()); };
const readDraft = () => {
  const k = draftKey();
  try { const d = JSON.parse(k && store.get(k)); return d && Date.now() - d.at < DRAFT_MS ? d : null; } catch (e) { return null; }
};
// 24시간 지난 저장본 삭제 (all=true면 전부 삭제)
const cleanDrafts = all => store.keys().filter(k => k.indexOf('draft:') === 0).forEach(k => {
  let at = 0;
  try { at = JSON.parse(store.get(k)).at; } catch (e) { /* 손상된 값은 삭제 */ }
  if (all || Date.now() - at >= DRAFT_MS) store.del(k);
});
cleanDrafts(false);

// 화면에 남은 데이터 삭제. 쓰던 글은 먼저 임시 저장
const clearScreen = () => {
  flushDraft(); knownUser = false; s.admin = false; s.shared = []; s.members = []; s.temp = null;
  s.posts = []; s.post = null; s.form = {}; s.apis = []; s.events = []; s.rules = []; s.options = null;
  s.draft = null; s.draftNote = ''; s.notice = ''; s.view = 'login'; s.dec = null;
  s.cwe = { code: '', sent: '', busy: false, result: null };   // 공용 기기에 소스가 남지 않게
};
const autoLogout = async () => {
  clearScreen();
  s.error = t('login.idle');
  try { await raw('POST', '/api/auth/logout'); } catch (e) { /* 연결이 안 돼도 서버가 30분 규칙으로 차단 */ }
};
const checkIdle = () => { if (loggedIn() && idleFor() >= IDLE_MS) { autoLogout(); return true; } return false; };
const onActivity = () => {
  if (checkIdle()) return;               // 잠금 해제 후 첫 터치가 만료를 되살리지 않게 먼저 검사
  touchNow();
  if (loggedIn() && Date.now() - lastContact >= PING_MS) {
    lastContact = Date.now();
    api('POST', '/api/auth/ping').catch(() => { /* 만료면 api()가 로그인 화면으로 전환 */ });
  }
};
['pointerdown', 'keydown', 'input', 'touchmove', 'wheel'].forEach(n =>
  window.addEventListener(n, onActivity, { capture: true, passive: true }));
setInterval(checkIdle, 1000);
// 휴대폰 잠금 중에는 타이머가 멈추므로 돌아올 때 바로 검사
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'hidden') flushDraft(); else checkIdle(); });

// ---- 공통 API 호출: CSRF 헤더, 401이면 한 번만 재발급 ----
const xsrf = () => (document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/) || [])[1];
async function raw(method, url, body) {
  if (method !== 'GET' && !xsrf()) await fetch('/api/auth/csrf');
  const headers = {};
  if (method !== 'GET') headers['X-XSRF-TOKEN'] = decodeURIComponent(xsrf());
  if (body) headers['Content-Type'] = 'application/json';
  return fetch(url, { method, headers, body: body && JSON.stringify(body) });
}
let refreshing = null;   // 동시에 여러 번 재발급하면 재사용으로 판정되므로 하나로 묶음
async function api(method, url, body) {
  lastContact = Date.now();
  let res = await raw(method, url, body);
  if (res.status === 401) {
    refreshing = refreshing || raw('POST', '/api/auth/refresh').finally(() => { refreshing = null; });
    if ((await refreshing).ok) res = await raw(method, url, body);
  }
  if (res.status === 401) { clearScreen(); throw new Error(''); }
  if (!res.ok) {
    let message = t('error.request', res.status);
    // 400이면 서버가 알려 주는 거절 사유를 그대로 보여 줌
    try { const data = await res.json(); if (res.status === 400 && data.message) message = serverText(data.message); } catch (e) { /* 본문 없음 */ }
    throw new Error(message);
  }
  const text = await res.text(); return text ? JSON.parse(text) : null;
}
const run = fn => async () => {
  s.error = '';
  try { await fn(); } catch (e) { s.error = e.message; if (s.view === 'loading') s.view = 'error'; }
};

// ---- 화면 전환: 주소의 # 값을 사용해 휴대폰 뒤로 가기 지원 ----
const route = run(async () => {
  const [name, id] = location.hash.slice(1).split('-');
  if (name !== 'apis') s.notice = '';
  s.ruleNotice = '';
  flushDraft();                          // 뒤로 가기 전에 쓰던 글 보관
  s.draft = null; s.draftNote = '';
  s.temp = null;
  if (name === 'signup') { s.form = {}; s.done = ''; s.view = 'signup'; return; }   // 로그인 없이 보는 화면
  // 어떤 방식으로 로그인했든 서버에 아이디를 물어 임시 저장에 사용
  if (!knownUser) {
    const me = await api('GET', '/api/auth/whoami');
    store.set('uid', me.userId); s.admin = me.admin === 'Y'; knownUser = true;
  }
  if (name === 'apinew' || name === 'apiedit') {
    s.options = await api('GET', '/api/admin/apis/options');
    const a = name === 'apiedit' ? await api('GET', '/api/admin/apis/' + Number(id)) : null;
    s.form = a ? { id: a.id, method: a.method, pattern: a.pattern, accessType: a.accessType, stmtIds: a.stmtIds.slice(), roles: a.roles.slice() }
      : { method: 'GET', pattern: '/api/', accessType: 'SCOPED', stmtIds: [], roles: [], description: '' };
    s.view = 'apiform';
  }
  else if (name === 'apidetail') {
    // API 상세: 개요·특성·적용된 보안(서버의 GET /api/admin/apis/{id}/detail, ADMIN 만 허용)
    s.detail = await api('GET', '/api/admin/apis/' + Number(id) + '/detail');
    s.sqlView = null; s.descEdit = null; s.view = 'apidetail';
  }
  else if (name === 'new') { await loadCats(); s.form = { title: '', content: '', categoryCd: s.category || 'GENERAL' }; s.draft = readDraft(); s.view = 'edit'; }
  else if (name === 'shared') { await loadCats(); s.shared = await api('GET', '/api/shared/posts?page=' + s.page + catQuery()); s.view = 'shared'; }
  else if (name === 'sread') { await loadCats(); s.post = await api('GET', '/api/shared/posts/' + Number(id)); s.view = 'sread'; }
  else if (name === 'codes') { s.codeNotice = ''; await codeLoad(); s.view = 'codes'; }
  else if (name === 'members') { await loadMembers(); s.view = 'members'; }
  else if (name === 'i18n') { await i18nLoad('en'); s.view = 'i18n'; }
  else if (name === 'apis') {
    // API 관리 화면: 서버의 GET /api/admin/apis (ADMIN 역할만 허용)
    s.apis = await api('GET', '/api/admin/apis'); s.view = 'apis';
  }
  else if (name === 'audit') { await auditLoad(true); s.view = 'audit'; }   // 접속 기록: 서버의 GET /api/admin/audit (ADMIN 만 허용)
  else if (name === 'security') { s.events = await api('GET', '/api/admin/security/events'); s.view = 'security'; }
  else if (name === 'cwe') { s.view = 'cwe'; }
  else if (name === 'rules') { s.rules = await api('GET', '/api/admin/security/rules'); s.view = 'rules'; }
  else if (name === 'settings') { s.view = 'settings'; }   // 서버 호출이 없는 화면
  else if (name.indexOf('dec') === 0) { await decRoute(name, id); }
  else if (name === 'edit' || name === 'post') {
    await loadCats(); s.post = await api('GET', '/api/posts/' + Number(id));
    if (name === 'edit') s.form = { id: s.post.postId, title: s.post.title, content: s.post.content, categoryCd: s.post.categoryCd };
    if (name === 'edit') s.draft = readDraft();
    // 공개 설정은 관리자의 본인 글에만 표시
    s.isPublic = s.admin && name === 'post' ? (await api('GET', '/api/admin/posts/' + Number(id) + '/public')).publicYn : '';
    s.view = name === 'edit' ? 'edit' : 'read';
  } else {
    await loadCats(); s.posts = await api('GET', '/api/posts?page=' + s.page + catQuery()); s.view = 'list';
  }
});
const go = hash => { if (location.hash === hash) route(); else location.hash = hash; };

// ---- 마크다운: 변환 후 반드시 정화해서 삽입 (XSS 방어) ----
DOMPurify.addHook('afterSanitizeAttributes', node => {
  if (node.tagName === 'A') { node.setAttribute('target', '_blank'); node.setAttribute('rel', 'noopener noreferrer'); }
});
const markdown = text => DOMPurify.sanitize(marked.parse(text || ''),
  { USE_PROFILES: { html: true }, FORBID_TAGS: ['style', 'form', 'input', 'button', 'img'], FORBID_ATTR: ['style'] });

const login = run(async () => {
  const res = await raw('POST', '/api/auth/login', { userId: s.form.userId, password: s.form.password });
  const uid = s.form.userId;
  s.form = {};
  if (!res.ok) throw new Error(t('login.fail'));
  store.set('uid', uid); touchNow();
  go('#list');
});
const save = run(async () => {
  const body = { title: s.form.title, content: s.form.content, categoryCd: s.form.categoryCd };
  const id = s.form.id;
  flushDraft();                          // 저장에 실패해도 글이 남도록 먼저 보관
  const target = id ? (await api('PUT', '/api/posts/' + id, body), id) : (await api('POST', '/api/posts', body)).postId;
  dropDraft();                           // 등록에 성공하면 바로 삭제
  go('#post-' + target);
});
const remove = run(async () => {
  if (!confirm(t('confirm.delete'))) return;
  await api('DELETE', '/api/posts/' + s.post.postId); go('#list');
});
const logout = run(async () => {
  await raw('POST', '/api/auth/logout');
  dirty = false; cleanDrafts(true);      // 직접 로그아웃하면 임시 저장본도 삭제
  clearScreen(); store.del('uid');
});

// ---- 가입, 회원 관리, 비밀번호 ----
const signup = run(async () => {
  s.done = '';
  if (s.form.password !== s.form.password2) throw new Error(t('signup.mismatch'));
  const res = await raw('POST', '/api/auth/signup', { userId: s.form.userId, password: s.form.password });
  if (!res.ok) {
    let message = t('signup.fail');
    try { message = serverText((await res.json()).message || message); } catch (e) { /* 본문 없음 */ }
    throw new Error(message);
  }
  s.form = {}; s.done = t('login.pending');
});
const loadMembers = async () => {
  s.members = (await api('GET', '/api/admin/members')).map(m => Object.assign(m, { pick: m.role || 'MEMBER' }));
};
const memberUrl = m => '/api/admin/members/' + encodeURIComponent(m.userId);
const approve = m => run(async () => {
  if (m.pick === 'ADMIN' && !confirm(t('m.adminConfirm'))) return;
  await api('PUT', memberUrl(m), { status: 'ACTIVE', role: m.pick }); await loadMembers();
});
const stopMember = m => run(async () => {
  if (!confirm(t('m.stopConfirm'))) return;
  await api('PUT', memberUrl(m), { status: 'STOP' }); await loadMembers();
});
const rejectMember = m => run(async () => {
  if (!confirm(t('m.rejectConfirm'))) return;
  await api('DELETE', memberUrl(m)); await loadMembers();
});
const resetPassword = m => run(async () => {
  if (!confirm(t('m.tempConfirm'))) return;
  s.temp = { id: m.userId, password: (await api('POST', memberUrl(m) + '/password')).password };
});
const changePassword = run(async () => {
  await api('POST', '/api/auth/password', { current: s.form.current, next: s.form.next });
  clearScreen(); s.error = t('pw.done');
});
const memberCard = m => h('section', { class: 'card' }, [
  h('h2', m.email || m.userId),
  h('p', { class: 'muted' }, t('m.' + m.status) + ' · ' + m.userId),
  m.userId === store.get('uid') ? h('p', { class: 'muted' }, t('m.self')) : [
    h('div', { class: 'seg', role: 'group', 'aria-label': t('m.role') }, ['MEMBER', 'ADMIN'].map(r =>
      h('button', { type: 'button', class: 'seg-btn', 'aria-pressed': String(m.pick === r), onClick: () => { m.pick = r; } }, r))),
    button(m.status === 'ACTIVE' ? t('m.saveRole') : t('m.approve'), approve(m), { class: 'primary block' }),
    m.status === 'PENDING' ? button(t('m.reject'), rejectMember(m), { class: 'danger block' }) : null,
    m.status === 'ACTIVE' ? button(t('m.stop'), stopMember(m), { class: 'danger block' }) : null,
    m.status !== 'PENDING' && !m.email ? button(t('m.temp'), resetPassword(m), { class: 'block' }) : null,
    s.temp && s.temp.id === m.userId ? h('p', { role: 'status' }, t('m.tempShown') + s.temp.password) : null]]);

// ---- 글 공개 설정 ----
const togglePublic = run(async () => {
  const open = s.isPublic !== 'Y';
  if (open && !confirm(t('confirm.public'))) return;
  await api('PUT', '/api/admin/posts/' + s.post.postId + '/public', { open: open });
  s.isPublic = open ? 'Y' : 'N';
});
// ---- 게시판 카테고리(공통코드 BOARD_CATE) ----
const loadCats = async () => {
  s.cats = await api('GET', '/api/categories');
  if (s.category && !s.cats.some(c => c.code === s.category && c.useYn === 'Y')) s.category = '';
};
const catOf = code => (s.cats || []).find(c => c.code === code) || {};
// 카테고리 이름: 한국어는 공통코드 이름이 원본(화면에서 바꾸면 바로 반영). 다른 언어는 DB → 파일 → 공통코드
const catName = code => {
  const key = 'code.BOARD_CATE.' + code;
  return own(i18n.db, key) || (i18n.lang !== 'ko' && own(FILES[i18n.lang], key)) || catOf(code).name || code;
};
const catQuery = () => (s.category ? '&category=' + encodeURIComponent(s.category) : '');
// 직접 만든 선택 목록: iOS 기본 선택 창은 '완료'를 눌러야 해서 대체. items = [[값, 이름], ...]
const pickBox = (key, label, value, items, onPick) => {
  const open = s.openPick === key;
  const now = items.find(i => i[0] === value);
  return h('div', { class: 'pickbox' }, [
    button((now ? now[1] : value) + (open ? '  ▴' : '  ▾'), () => { s.openPick = open ? '' : key; },
      { 'aria-label': label + ': ' + (now ? now[1] : value), 'aria-expanded': String(open) }),
    open ? h('div', { class: 'pickbox-list' }, items.map(i => button((i[0] === value ? '✓ ' : '') + i[1],
      () => { s.openPick = ''; if (i[0] !== value) onPick(i[0]); }, { 'aria-pressed': String(i[0] === value) }))) : null]);
};
window.addEventListener('hashchange', () => { s.openPick = ''; });   // 화면을 옮기면 닫음
const catSelect = (value, onPick, all) => pickBox(all ? 'cat-filter' : 'cat-form', t('cat.label'), value,
  (all ? [['', t('cat.all')]] : []).concat((s.cats || [])
    .filter(c => c.useYn === 'Y' || (!all && c.code === value)).map(c => [c.code, catName(c.code)])), onPick);
const catFilter = () => catSelect(s.category || '', v => { s.category = v; s.page = 0; route(); }, true);
const listTabs = () => h('div', { class: 'seg sec-seg', role: 'group', 'aria-label': t('tabs.aria') },
  [['list', s.admin ? t('list.all') : t('list.mine')], ['shared', t('list.shared')]].map(([key, label]) =>
    h('button', { type: 'button', class: 'seg-btn', 'aria-pressed': String(s.view === key), onClick: () => { s.page = 0; go('#' + key); } }, label)));

// ---- API 관리: 점검 ----
// 점검 대상은 SCOPED만. NONE(권한 필드 점검이 필요 없는 API)은 서버가 점검하지 않으므로 버튼을 숨김
const checkable = a => a.accessType === 'SCOPED';
// 점검 1건: 서버가 쿼리 WHERE를 검사하고 상태를 저장한 뒤, 최신 목록을 다시 받아 화면을 갱신
const checkOne = async id => {
  await api('POST', '/api/admin/apis/' + id + '/check');
  s.apis = await api('GET', '/api/admin/apis');
};
const check = id => run(async () => {
  if (s.checking) return;                 // 점검 중에는 다른 점검을 시작하지 않음
  s.checking = id;
  try { await checkOne(id); } finally { s.checking = 0; }
})();
// 전체 점검: 하나씩 순서대로. 동시에 보내면 서버의 쿼리 정보 캐시 갱신이 겹칠 수 있어 순차 처리
const checkAll = run(async () => {
  if (s.checking) return;
  try {
    for (const a of s.apis.filter(checkable)) { s.checking = a.id; await checkOne(a.id); }
  } finally { s.checking = 0; }
});

// ---- API 관리: 등록·수정 ----
// 관리·인증 API는 서버가 수정을 거절하므로 버튼도 숨김
const editable = a => !/^\/api\/(admin|auth)(\/|$)/.test(a.pattern);
const saveApi = run(async () => {
  if (s.saving) return;   // 두 번 눌러 중복 등록되는 것을 막음
  const f = s.form;
  if (f.id && !confirm(t('api.recheck'))) return;
  s.saving = true;
  try {
    const body = { method: f.method, pattern: f.pattern.trim(), accessType: f.accessType, stmtIds: f.stmtIds, roles: f.roles };
    const r = f.id ? await api('PUT', '/api/admin/apis/' + f.id, body) : await api('POST', '/api/admin/apis', body);
    s.notice = 'API ' + r.id + ' ' + t('api.saved') + ' · ' + t('api.result') + (STATUS_TEXT[r.status] || r.status);
    // 새 API 의 설명(목적)은 별도 API 로 저장. 실패해도 API 등록은 이미 끝났으므로 안내만 덧붙임
    if (!f.id && f.description && f.description.trim()) {
      try { await api('PUT', '/api/admin/apis/' + r.id + '/description', { description: f.description }); }
      catch (e) { s.notice += ' (' + t('api.descFail') + e.message + ')'; }
    }
    s.filter = '';
    go('#apis');
  } finally { s.saving = false; }
});

// ---- 화면 조각 ----
// 버튼은 항상 type=button (나중에 form 안에 들어가도 의도치 않게 제출되지 않도록)
const button = (label, onClick, attrs) => h('button', { type: 'button', onClick, ...attrs }, label);
const field = (tag, key, attrs) => h(tag, { ...attrs, value: s.form[key] || '', onInput: e => {
  s.form[key] = e.target.value;
  if (s.view === 'edit') { dirty = true; s.draftNote = ''; clearTimeout(draftTimer); draftTimer = setTimeout(flushDraft, 1000); }
} });
const kst = at => new Date(at).toLocaleString(i18n.lang.replace('_', '-'), { timeZone: 'Asia/Seoul' });
// 읽을 때마다 번역: 상수로 두면 언어를 바꿔도 그대로 남음
const STATUS_TEXT = { get VALID() { return t('api.VALID'); }, get INVALID() { return t('api.INVALID'); },
  get STALE() { return t('api.STALE'); }, get UNCHECKED() { return t('api.UNCHECKED'); } };
const FILTERS = ['', 'VALID', 'INVALID', 'STALE', 'UNCHECKED'];

// 상태별 개수 겸 필터: 칩을 누르면 해당 상태만 보이고, 한 번 더 누르면 전체로 돌아감
const filterChips = () => {
  const n = {};
  s.apis.forEach(a => { n[a.status] = (n[a.status] || 0) + 1; });
  return h('div', { class: 'chips', role: 'group', 'aria-label': t('api.filter') }, FILTERS.map(k =>
    h('button', { type: 'button', class: 'chip', 'aria-pressed': String(s.filter === k),
      onClick: () => { s.filter = (s.filter === k ? '' : k); } },
      t('api.' + (k || 'all')) + ' ' + (k ? (n[k] || 0) : s.apis.length))));
};
// 상태 라벨은 색뿐 아니라 글자로도 구분됨. 서버 값은 항상 텍스트로만 들어가므로 XSS 위험 없음
const apiItem = a => h('div', { class: 'api-item' }, [
  h('div', { class: 'api-head' }, [
    h('span', { class: 'badge m-' + a.method }, a.method),
    h('span', { class: 'api-path' }, a.pattern)]),
  h('div', { class: 'api-meta' }, [
    h('span', { class: 'badge st-' + a.status }, STATUS_TEXT[a.status] || a.status),
    h('small', t('api.meta', a.accessType) + ' · ' + t('api.queries', a.queryCount) + ' · '
      + (a.checkedAt ? kst(a.checkedAt) : t('api.never')))]),
  a.description ? h('p', { class: 'api-desc' }, a.description) : null,
  // 문제 사유는 서버가 '; '로 이어 저장하므로 한 줄씩 나눠 보여줌
  ...(a.message ? String(a.message).split('; ').map(m => h('p', { class: 'api-msg' }, m)) : []),
  h('div', { class: 'api-actions' }, [
    button(t('api.detail'), () => go('#apidetail-' + a.id), { disabled: !!s.checking }),
    checkable(a) ? button(s.checking === a.id ? t('api.checking') : t('api.check'), () => check(a.id), { disabled: !!s.checking }) : null,
    editable(a) ? button(t('btn.edit'), () => go('#apiedit-' + a.id), { disabled: !!s.checking }) : null])
]);

// ---- API 상세: 개요·특성·적용된 보안·쿼리 보기 ----
// 서버(모두 ADMIN 전용): GET /api/admin/apis/{id}/detail, GET /api/admin/apis/{id}/sql, PUT /api/admin/apis/{id}/description
// 읽을 때마다 번역(상수로 두면 언어를 바꿔도 남음)
const trMap = (prefix, keys) => keys.reduce((o, k) => Object.defineProperty(o, k, { get: () => t(prefix + k) }), {});
const AD_METHOD = trMap('d.m.', ['GET', 'POST', 'PUT', 'DELETE']);
const AD_ACCESS = trMap('d.a.', ['NONE', 'SCOPED']);
const AD_SCOPE = trMap('d.s.', ['ALL', 'DEPT', 'SELF']);
const AD_SCOPE_SHORT = trMap('d.t.', ['SELF', 'DEPT', 'ALL']);
const AD_MODE = trMap('d.q.', ['READ', 'WRITE']);
const AD_SOURCE = trMap('d.src.', ['USER_ID', 'DEPT_ID']);
// ? 자리에 들어가는 값: common.* 은 서버가 로그인 정보로 채우고, 나머지는 요청에서 받은 값
const adParam = p => p.indexOf('common.') === 0 ? p + ' ' + t('d.byServer') : p + ' ' + t('d.byRequest');

const adBox = (title, kids) => h('section', { class: 'card' }, [h('h2', title)].concat(kids));
const adRow = (k, v) => h('p', { class: 'kv' }, [h('span', { class: 'kv-k' }, k), h('span', { class: 'kv-v' }, v)]);
const adSegBtn = (label, on, click) => h('button', { type: 'button', class: 'seg-btn', 'aria-pressed': String(on), onClick: click }, label);

// 설명(목적) 쓰기·수정
const adStartDesc = () => { s.descEdit = s.detail.description || ''; };
const adCancelDesc = () => { s.descEdit = null; };
const adSaveDesc = run(async () => {
  if (s.saving) return;   // 두 번 눌러 중복 저장되는 것을 막음
  s.saving = true;
  try {
    const r = await api('PUT', '/api/admin/apis/' + s.detail.id + '/description', { description: s.descEdit });
    s.detail.description = r.description;
    s.descEdit = null;
  } finally { s.saving = false; }
});

// 쿼리 보기: 같은 버튼을 다시 누르면 닫힘. 범위·선택 조건을 바꾸면 서버에서 다시 펼쳐 받음
const adLoadSql = async (stmt, scope, opt) => {
  s.sqlView = { stmt: stmt, scope: scope, opt: opt, data: null, error: '' };
  const view = s.sqlView;
  try {
    view.data = await api('GET', '/api/admin/apis/' + s.detail.id + '/sql?stmt=' + encodeURIComponent(stmt) + '&scope=' + scope + '&opt=' + opt);
  } catch (e) { view.error = e.message || t('d.loadFail'); }
};
const adToggleSql = stmt => run(async () => {
  if (s.sqlView && s.sqlView.stmt === stmt) { s.sqlView = null; return; }
  await adLoadSql(stmt, 'SELF', 'off');
})();
const adSetSql = (scope, opt) => run(async () => { await adLoadSql(s.sqlView.stmt, scope, opt); })();

const adSqlPanel = () => {
  const v = s.sqlView;
  const kids = [
    h('p', { class: 'muted small' }, t('d.sqlNote')),
    h('div', { class: 'seg', role: 'group', 'aria-label': t('d.scope') },
      ['SELF', 'DEPT', 'ALL'].map(k => adSegBtn(AD_SCOPE_SHORT[k], v.scope === k, () => adSetSql(k, v.opt)))),
    h('div', { class: 'seg', role: 'group', 'aria-label': t('d.optLabel') },
      [['off', t('d.optOff')], ['on', t('d.optOn')]].map(p => adSegBtn(p[1], v.opt === p[0], () => adSetSql(v.scope, p[0]))))];
  if (v.error) kids.push(h('p', { class: 'api-msg' }, v.error));
  else if (!v.data) kids.push(h('p', { class: 'muted' }, t('d.loading')));
  else {
    kids.push(h('pre', { class: 'sql-box' }, v.data.sql));
    if (v.data.params.length) v.data.params.forEach((p, i) => kids.push(h('p', { class: 'sql-param' }, t('d.param', i + 1) + adParam(p))));
    else kids.push(h('p', { class: 'sql-param' }, t('d.noParam')));
  }
  return h('div', { class: 'sql-panel' }, kids);
};
const adQueryRow = q => {
  const open = !!s.sqlView && s.sqlView.stmt === q.stmtId;
  return h('div', { class: 'q-row' }, [
    h('div', { class: 'api-head' }, [
      h('span', { class: 'badge m-' + (q.mode === 'READ' ? 'GET' : 'POST') }, AD_MODE[q.mode] || q.mode),
      h('span', { class: 'api-path' }, q.stmtId)]),
    h('small', { class: 'muted' }, t('d.type', q.type || '?') + ' · ' + t('d.print', q.fingerprint || t('d.beforeCheck'))),
    button(open ? t('d.closeSql') : t('d.openSql'), () => adToggleSql(q.stmtId), { class: 'block' }),
    open ? adSqlPanel() : null]);
};

const apiDetailView = () => {
  const d = s.detail;
  if (!d) return [h('p', { class: 'empty' }, t('d.loading'))];
  const scoped = d.accessType === 'SCOPED';
  const overview = adBox(t('d.about'), [
    h('div', { class: 'api-head' }, [h('span', { class: 'badge m-' + d.method }, d.method), h('span', { class: 'api-path' }, d.pattern)]),
    s.descEdit === null
      ? h('p', { class: d.description ? 'api-desc' : 'muted' }, d.description || t('d.noDesc'))
      : h('textarea', { class: 'desc-input', maxlength: 300, 'aria-label': t('api.descLabel'), value: s.descEdit, onInput: e => { s.descEdit = e.target.value; } }),
    s.descEdit === null
      ? button(d.description ? t('d.editDesc') : t('d.writeDesc'), adStartDesc, { class: 'block' })
      : h('div', { class: 'api-actions' }, [button(t('btn.cancel'), adCancelDesc), button(s.saving ? t('i18n.saving') : t('btn.save'), adSaveDesc, { class: 'primary', disabled: s.saving })])]);
  const traits = adBox(t('d.traits'), [
    adRow(t('d.action'), AD_METHOD[d.method] || d.method),
    adRow(t('api.access'), d.accessType + ' — ' + (AD_ACCESS[d.accessType] || '')),
    adRow(t('d.state'), scoped ? (STATUS_TEXT[d.status] || d.status) : t('d.na')),
    adRow(t('d.last'), d.checkedAt ? kst(d.checkedAt) : t('api.never')),
    adRow(t('d.count'), String(d.queries.length))]);
  const roleLines = d.roles.length
    ? d.roles.map(r => h('p', { class: 'kv-line' }, r.role + ' · ' + (AD_SCOPE[r.scope] || r.scope)))
    : [h('p', { class: 'api-msg' }, t('d.noRole'))];
  const fieldLines = d.fields.length
    ? d.fields.map(f => h('p', { class: 'kv-line' }, f.name + ' ← ' + (AD_SOURCE[f.source] || f.source) + ' ' + t('d.col') + ' ' + f.col))
    : [h('p', { class: 'muted' }, scoped ? t('d.noField') : t('d.noScope'))];
  const security = adBox(t('d.security'), [
    h('h3', t('d.roleScope')), ...roleLines,
    h('h3', t('d.fields')), ...fieldLines,
    h('h3', t('d.result')),
    scoped && d.status !== 'VALID' ? h('p', { class: 'api-msg' }, t('d.mustValid') + (STATUS_TEXT[d.status] || d.status)) : null,
    ...(d.message ? String(d.message).split('; ').map(m => h('p', { class: 'api-msg' }, m)) : []),
    d.message ? null : h('p', { class: 'kv-line' }, !scoped ? t('d.na') : d.status === 'VALID' ? t('d.noIssue') : t('d.notYet')),
    h('p', { class: 'muted small' }, t('d.common'))]);
  const queries = adBox(t('d.openSql'), d.queries.length ? d.queries.map(q => adQueryRow(q))
    : [h('p', { class: 'muted' }, scoped ? t('d.noQuery')
      : t('d.noSql'))]);
  return [overview, traits, security, queries];
};

const codesOf = group => s.options.codes.filter(c => c.group === group);
// 하나만 고르는 버튼 묶음
const choose = (key, group) => h('div', { class: 'seg', role: 'group' }, codesOf(group).map(c =>
  h('button', { type: 'button', class: 'seg-btn', 'aria-pressed': String(s.form[key] === c.code),
    onClick: () => { s.form[key] = c.code; } }, key === 'method' ? c.code : c.name)));
// 여러 개 고르는 목록: 누르면 선택, 다시 누르면 해제
const pick = (key, value, label) => {
  const on = s.form[key].includes(value);
  return h('button', { type: 'button', class: 'pick', 'aria-pressed': String(on),
    onClick: () => { s.form[key] = on ? s.form[key].filter(v => v !== value) : s.form[key].concat(value); } },
    (on ? '✓ ' : '') + label);
};
const apiForm = () => {
  const known = s.options.statements;
  // 저장돼 있지만 지금은 목록에 없는 쿼리도 보여 줘야 해제할 수 있음
  const gone = s.form.stmtIds.filter(id => !known.some(q => q.id === id));
  return [
    s.form.id ? null : h('section', { class: 'card' }, [h('h2', t('api.purpose')), field('textarea', 'description', { placeholder: t('api.purposeHint'), 'aria-label': t('api.descLabel'), maxlength: 300, class: 'desc-input' })]),
    h('section', { class: 'card' }, [h('h2', t('api.method')), choose('method', 'HTTP_METHOD')]),
    h('section', { class: 'card' }, [h('h2', t('api.url')),
      field('input', 'pattern', { placeholder: '/api/items/{id}', 'aria-label': t('api.url'), maxlength: 200, autocapitalize: 'none', autocorrect: 'off' })]),
    h('section', { class: 'card' }, [h('h2', t('api.access')), choose('accessType', 'ACCESS_TYPE')]),
    s.form.accessType === 'SCOPED' ? h('section', { class: 'card' }, [h('h2', t('api.query')),
      ...known.map(q => pick('stmtIds', q.id, q.id + ' (' + q.type + ')')),
      ...gone.map(id => pick('stmtIds', id, id + ' (' + t('api.gone') + ')')),
      h('p', { class: 'muted' }, t('api.required') + codesOf('REQ_FIELD').map(c => c.name + ' ' + c.attr2).join(', '))]) : null,
    h('section', { class: 'card' }, [h('h2', t('api.roles')), ...s.options.roles.map(r => pick('roles', r, r))])];
};

// ---- 보안: 접속 기록(모든 API 호출 이력) ----
// 서버(ADMIN 전용): GET /api/admin/audit?hours=&errorOnly=&user=&path=&before=  → { items: [30건], next: 다음 번호 또는 null }
const AUDIT_HOURS = [[1, 'au.h1'], [24, 'au.h24'], [168, 'au.d7'], [0, 'au.all']];
const auditUrl = before => {
  const a = s.audit;
  let u = '/api/admin/audit?hours=' + a.hours + '&errorOnly=' + a.errorOnly;
  if (a.user.trim()) u += '&user=' + encodeURIComponent(a.user.trim());
  if (a.path.trim()) u += '&path=' + encodeURIComponent(a.path.trim());
  if (before) u += '&before=' + before;
  return u;
};
// reset=true 면 처음부터, false 면 이어서(더 보기). 조회 중에 조건이 또 바뀌면 끝난 뒤 한 번 더 처음부터 조회
const auditLoad = async reset => {
  const a = s.audit;
  if (a.busy) { if (reset) a.again = true; return; }
  a.busy = true;
  try {
    const r = await api('GET', auditUrl(reset ? 0 : a.next));
    a.items = reset ? r.items : a.items.concat(r.items);
    a.next = r.next;
    if (reset) a.open = 0;
    a.loaded = true;
  } finally { a.busy = false; }
  if (a.again) { a.again = false; await auditLoad(true); }
};
const auditGo = run(async () => { await auditLoad(true); });
const auditMore = run(async () => { await auditLoad(false); });
const auditSet = (key, val) => { s.audit[key] = val; return auditGo(); };

// 2xx 초록, 3xx 주황, 4xx·5xx 빨강: 색뿐 아니라 숫자로도 구분됨
const auditClass = st => st >= 400 ? 'st-INVALID' : st >= 300 ? 'st-STALE' : 'st-VALID';
const auditRow = e => {
  const open = s.audit.open === e.id;
  return h('section', { class: 'card audit-row', key: e.id }, [
    h('button', { type: 'button', class: 'audit-head', 'aria-expanded': String(open), onClick: () => { s.audit.open = open ? 0 : e.id; } }, [
      h('span', { class: 'badge ' + auditClass(e.status) }, String(e.status)),
      h('span', { class: 'api-path' }, e.method + ' ' + e.path)]),
    h('small', { class: 'muted' }, kst(e.at) + ' · ' + (e.userId || t('au.anon'))),
    open ? h('div', { class: 'audit-detail' }, [
      adRow(t('au.time'), kst(e.at)),
      adRow(t('login.id'), e.userId || t('au.noUser')),
      adRow('IP', e.ip || t('au.none')),
      adRow(t('au.ms'), e.ms + ' ms'),
      adRow(t('au.note'), e.note || t('au.none')),
      adRow(t('au.no'), String(e.id))]) : null]);
};
const auditView = () => {
  const a = s.audit;
  const kids = [
    secTabs(),
    h('div', { class: 'seg sec-seg', role: 'group', 'aria-label': t('au.period') },
      AUDIT_HOURS.map(p => adSegBtn(t(p[1]), a.hours === p[0], () => auditSet('hours', p[0])))),
    h('div', { class: 'chips', role: 'group', 'aria-label': t('au.filter') }, [
      h('button', { type: 'button', class: 'chip', 'aria-pressed': String(a.errorOnly), onClick: () => auditSet('errorOnly', !a.errorOnly) }, t('au.errors'))]),
    h('div', { class: 'audit-search' }, [
      h('input', { class: 'audit-input', placeholder: t('login.id'), 'aria-label': t('login.id'), maxlength: 50, autocapitalize: 'none', autocorrect: 'off',
        value: a.user, onInput: e => { a.user = e.target.value; }, onKeyup: e => { if (e.key === 'Enter') auditGo(); } }),
      h('input', { class: 'audit-input', placeholder: t('au.path'), 'aria-label': t('api.url'), maxlength: 100, autocapitalize: 'none', autocorrect: 'off',
        value: a.path, onInput: e => { a.path = e.target.value; }, onKeyup: e => { if (e.key === 'Enter') auditGo(); } }),
      button(a.busy ? t('au.searching') : t('au.search'), auditGo, { class: 'primary block', disabled: a.busy })])];
  a.items.forEach(e => kids.push(auditRow(e)));
  if (a.loaded && !a.items.length) kids.push(h('p', { class: 'empty' }, t('au.noResult')));
  if (a.next) kids.push(button(a.busy ? t('common.loading') : t('au.more'), auditMore, { class: 'block', disabled: a.busy }));
  kids.push(h('p', { class: 'muted small' }, t('au.keep')));
  return kids;
};

// ---- 보안: CWE 점검 (POST /api/admin/cwe, ADMIN 전용) ----
// CWE 번호별 [원인, 수정 방법]. 없는 번호는 규칙의 영문 설명만 표시
// CWE 번호별 [원인, 수정 방법]은 사전(cwe.번호.why/fix). 없는 번호는 규칙의 영문 설명만 표시
const cweHelp = code => { const k = 'cwe.' + String(code).replace('CWE-', ''); return own(FILES.ko, k + '.why') ? [t(k + '.why'), t(k + '.fix')] : null; };
const cweRun = run(async () => {
  const c = s.cwe;
  if (c.busy) return;
  if (!c.code.trim()) throw new Error(t('cwe.paste'));
  c.busy = true; c.result = null;
  try { c.sent = c.code; c.result = await api('POST', '/api/admin/cwe', { code: c.sent }); }
  finally { c.busy = false; }
});
const cweItem = (f, lines) => {
  const help = cweHelp(f.cwe);
  return h('section', { class: 'card' }, [
    h('h2', t('cwe.line', f.line) + ' · ' + f.cwe),
    h('pre', { class: 'cwe-line' }, (lines[f.line - 1] || '').trim()),
    help ? h('p', t('cwe.why') + help[0]) : null,
    help ? h('p', t('cwe.fix') + help[1]) : null,
    h('p', { class: 'muted small' }, f.message)]);
};
const cweView = () => {
  const c = s.cwe, r = c.result;
  const kids = [secTabs(),
    h('textarea', { class: 'cwe-code', placeholder: t('cwe.pasteHint'), 'aria-label': t('cwe.src'), spellcheck: 'false',
      autocapitalize: 'none', autocorrect: 'off', value: c.code, onInput: e => { c.code = e.target.value; } }),
    button(c.busy ? t('api.checking') : t('sec.cwe'), cweRun, { class: 'primary block', disabled: c.busy })];
  if (!r) return kids;
  if (r.incomplete) kids.push(h('p', { class: 'error', role: 'alert' }, t('cwe.partial')));
  kids.push(h('p', { class: 'notice', role: 'status' }, t('cwe.found', r.items.length)));
  const lines = c.sent.split('\n');
  r.items.forEach(f => kids.push(cweItem(f, lines)));
  kids.push(h('section', { class: 'card' }, [h('h2', t('cwe.manual')),
    h('p', t('cwe.m1')),
    h('p', t('cwe.m2')),
    h('p', t('cwe.m3'))]));
  return kids;
};

// ---- 보안: 탐지 목록, 기준 조회·수정 ----
const secTabs = () => h('div', { class: 'seg sec-seg', role: 'group', 'aria-label': t('sec.menu') },
  ['security', 'rules', 'audit', 'cwe'].map(key =>
    h('button', { type: 'button', class: 'seg-btn', 'aria-pressed': String(s.view === key), onClick: () => go('#' + key) }, t('sec.' + key))));
const eventItem = e => h('section', { class: 'card' }, [
  h('h2', e.name + ' · ' + t('sec.event', e.count) + ' ' + t('sec.limit', e.threshold)),
  h('p', { class: 'ip' }, e.ip + (e.userId ? ' · ' + e.userId : '')),
  h('p', { class: 'ip' }, e.path),
  h('p', { class: 'muted' }, kst(e.lastAt))]);
const saveRule = r => run(async () => {
  if (s.savingRule) return;
  const windowMin = Number(r.windowMin), threshold = Number(r.threshold);
  // 빈 칸이나 소수는 보내기 전에 막음 (범위는 서버에서도 다시 확인)
  if (!Number.isInteger(windowMin) || windowMin < 1 || windowMin > 1440) throw new Error(t('rule.time'));
  if (!Number.isInteger(threshold) || threshold < 1 || threshold > 100000) throw new Error(t('rule.count'));
  s.savingRule = r.id; s.ruleNotice = '';
  try {
    await api('PUT', '/api/admin/security/rules/' + r.id, { windowMin: windowMin, threshold: threshold, use: r.useYn === 'Y' });
    s.rules = await api('GET', '/api/admin/security/rules');
    s.ruleNotice = t('rule.saved', r.name);
  } finally { s.savingRule = ''; }
})();
const numberField = (r, key, label) => h('label', { class: 'num' }, [label,
  h('input', { type: 'number', inputmode: 'numeric', min: 1, value: r[key], onInput: e => { r[key] = e.target.value; } })]);
const ruleItem = r => h('section', { class: 'card', key: r.id }, [
  h('h2', r.name),
  numberField(r, 'windowMin', t('rule.window')),
  numberField(r, 'threshold', t('rule.limit')),
  h('button', { type: 'button', class: 'pick', 'aria-pressed': String(r.useYn === 'Y'),
    onClick: () => { r.useYn = r.useYn === 'Y' ? 'N' : 'Y'; } }, r.useYn === 'Y' ? t('c.inUse') : t('c.notUse')),
  h('p', { class: 'muted' }, r.updatedAt ? t('rule.updated', kst(r.updatedAt)) + ' · ' + r.updatedBy : t('rule.default')),
  button(s.savingRule === r.id ? t('i18n.saving') : t('btn.save'), () => saveRule(r), { class: 'primary block', disabled: !!s.savingRule })]);

// ---- 공통코드 관리(ADMIN). 들어올 때마다 DB에서 다시 읽어 바로 반영 ----
const codeLoad = async () => {
  s.codeData = await api('GET', '/api/admin/codes');
  if (!s.codeGrp) s.codeGrp = 'BOARD_CATE';
  s.codeNew = { code: '', name: '', sortNo: '', attr1: '', useYn: 'Y' };
};
const codeInput = (o, key, label, max, attrs) => h('label', {}, [label, h('input', Object.assign({ class: 'audit-input', value: o[key] == null ? '' : o[key],
  maxlength: max, onInput: e => { o[key] = e.target.value; } }, attrs))]);
const codeSave = (c, isNew) => run(async () => {
  s.codeNotice = '';
  if (!/^[A-Za-z0-9_]{1,30}$/.test(c.code)) throw new Error(t('c.badCode'));
  if (!String(c.name).trim()) throw new Error(t('c.needName'));
  if (!/^[0-9]{1,4}$/.test(String(c.sortNo))) throw new Error(t('c.badSort'));
  if (isNew && s.codeData.codes.some(x => x.group === s.codeGrp && x.code === c.code)) throw new Error(t('c.exists'));
  const url = '/api/admin/codes/' + s.codeGrp;
  await api(isNew ? 'POST' : 'PUT', isNew ? url : url + '/' + c.code,
    { code: c.code, name: c.name, sortNo: Number(c.sortNo), useYn: c.useYn, attr1: c.attr1 || '' });
  await codeLoad(); s.codeNotice = t('c.saved');
})();
const codeCard = (c, isNew, locked) => h('section', { class: 'card', key: s.codeGrp + ':' + (isNew ? '+' : c.code) }, [
  h('h2', isNew ? t('c.new') : c.code),
  isNew ? codeInput(c, 'code', t('c.code'), 30, { autocapitalize: 'characters' }) : null,
  codeInput(c, 'name', t('c.name'), 50, { disabled: locked }),
  codeInput(c, 'sortNo', t('c.sort'), 4, { disabled: locked, inputmode: 'numeric' }),
  codeInput(c, 'attr1', s.codeGrp === 'BOARD_CATE' ? t('c.public') : t('c.attr'), 100, { disabled: locked }),
  locked ? null : button(c.useYn === 'Y' ? t('c.inUse') : t('c.notUse'), () => { c.useYn = c.useYn === 'Y' ? 'N' : 'Y'; }, { class: 'pick', 'aria-pressed': String(c.useYn === 'Y') }),
  locked ? null : button(isNew ? t('c.add') : t('btn.save'), () => codeSave(c, isNew), { class: 'primary block' })]);
const codesView = () => {
  const g = s.codeData.groups.find(x => x.group === s.codeGrp) || s.codeData.groups[0];
  const locked = g.sysYn === 'Y';
  return [pickBox('code-grp', t('c.group'), g.group,
      s.codeData.groups.map(x => [x.group, x.name + (x.sysYn === 'Y' ? ' (' + t('c.locked') + ')' : '')]),
      v => { s.codeGrp = v; s.codeNotice = ''; }),
    s.codeNotice ? h('p', { class: 'notice', role: 'status' }, s.codeNotice) : null,
    locked ? h('p', { class: 'muted' }, t('c.lockedNote')) : null,
    ...s.codeData.codes.filter(c => c.group === g.group).map(c => codeCard(c, false, locked)),
    locked ? null : codeCard(s.codeNew, true, false)];
};
// ---- 다국어 관리 (ADMIN): GET /api/admin/i18n?lang=, PUT /api/admin/i18n/{lang} ----
const i18nLoad = async lang => {
  const codes = await api('GET', '/api/admin/codes');
  await loadCats();
  const db = {};
  (await api('GET', '/api/admin/i18n?lang=' + encodeURIComponent(lang))).forEach(r => { db[r.key] = r.text; });
  // 사용 중지 언어도 포함: 번역을 채운 뒤 공통코드 화면에서 켤 수 있게
  s.i18nm = { lang: lang, langs: codes.codes.filter(c => c.group === 'LANG'), db: db, edit: {}, missing: false, q: '', json: '', msg: '' };
};
// 번역 대상 = ko 사전의 키 + 카테고리. 원문은 ko DB 값이 아니라 파일과 공통코드
const i18nSource = () => {
  const src = {};
  Object.keys(FILES.ko || {}).forEach(k => { if (k !== 'lang.name') src[k] = FILES.ko[k]; });
  (s.cats || []).forEach(c => { src['code.BOARD_CATE.' + c.code] = c.name; });
  return src;
};
const i18nFile = key => (key.indexOf('code.') === 0 && s.i18nm.lang === 'ko' ? i18nSource()[key] : own(FILES[s.i18nm.lang], key));
const i18nMissing = key => !own(s.i18nm.db, key) && !i18nFile(key);
// {0} 같은 자리표시자가 원문과 같은지 확인
const holes = text => (String(text).match(/\{\d+\}/g) || []).sort().join();
const i18nSet = (key, text) => {
  if (text === own(s.i18nm.db, key)) delete s.i18nm.edit[key]; else s.i18nm.edit[key] = text;
};
const i18nSave = run(async () => {
  const m = s.i18nm, src = i18nSource(), keys = Object.keys(m.edit);
  if (!keys.length || s.saving) return;
  const bad = keys.filter(k => m.edit[k] && holes(m.edit[k]) !== holes(src[k] || ''));
  if (bad.length) throw new Error(t('i18n.holes', bad.join(', ')));
  s.saving = true;
  try {
    const r = await api('PUT', '/api/admin/i18n/' + m.lang, m.edit);
    await i18nLoad(m.lang);
    s.i18nm.msg = t('i18n.saved', r.saved) + ' · ' + t('i18n.deleted', r.deleted);
    if (m.lang === i18n.lang) setLang(i18n.lang);   // 지금 보는 언어면 바로 반영
  } finally { s.saving = false; }
});
const i18nPick = lang => {
  if (Object.keys(s.i18nm.edit).length && !confirm(t('i18n.discard'))) return;
  run(async () => { await i18nLoad(lang); })();
};
// DB에 없는 항목을 JSON으로 꺼냄. 값은 지금 화면에 쓰는 파일 번역, 없으면 한국어 원문
const i18nExport = () => {
  const src = i18nSource(), out = {};
  Object.keys(src).filter(k => !own(s.i18nm.db, k)).forEach(k => { out[k] = i18nFile(k) || src[k]; });
  s.i18nm.json = JSON.stringify(out, null, 2);
  s.i18nm.msg = t('i18n.exported', Object.keys(out).length);
};
// 가져오기는 입력칸에만 반영: 눈으로 확인한 뒤 [저장]
const i18nImport = run(async () => {
  let data = null;
  try { data = JSON.parse(s.i18nm.json); } catch (e) { /* 아래에서 안내 */ }
  if (!data || typeof data !== 'object' || Array.isArray(data)) throw new Error(t('i18n.badJson'));
  const src = i18nSource();
  let n = 0, skip = 0;
  Object.keys(data).forEach(k => {
    if (Object.prototype.hasOwnProperty.call(src, k) && typeof data[k] === 'string') { i18nSet(k, data[k]); n++; } else skip++;
  });
  s.i18nm.msg = t('i18n.imported', n) + ' · ' + t('i18n.skipped', skip);
});
const i18nRow = (key, source) => {
  const m = s.i18nm;
  const value = Object.prototype.hasOwnProperty.call(m.edit, key) ? m.edit[key] : own(m.db, key);
  return h('section', { class: 'card', key: key }, [
    h('p', { class: 'muted small' }, key + (own(m.db, key) ? ' · DB' : ' · ' + (i18nFile(key) ? t('i18n.stFile') : t('i18n.stNone')))),
    h('p', {}, source),
    h('textarea', { class: 'i18n-input', rows: 2, maxlength: 1000, 'aria-label': key, value: value,
      placeholder: i18nFile(key) || t('i18n.input'), onInput: e => i18nSet(key, e.target.value) })]);
};
const i18nView = () => {
  const m = s.i18nm, src = i18nSource(), q = m.q.trim().toLowerCase();
  const keys = Object.keys(src).filter(k => (!m.missing || !own(m.db, k))
    && (!q || (k + ' ' + src[k]).toLowerCase().indexOf(q) >= 0));
  const count = Object.keys(m.edit).length;
  return [pickBox('i18n-lang', t('i18n.target'), m.lang, m.langs.map(c => [c.code, c.name + (c.useYn === 'Y' ? '' : ' (' + t('i18n.off') + ')')]), i18nPick),
    m.msg ? h('p', { class: 'notice', role: 'status' }, m.msg) : null,
    h('p', { class: 'muted' }, [t('i18n.total', Object.keys(src).length), t('i18n.noDb', Object.keys(src).filter(k => !own(m.db, k)).length),
      t('i18n.none', Object.keys(src).filter(i18nMissing).length)].join(' · ')),
    h('p', { class: 'muted small' }, t('i18n.help')),
    h('div', { class: 'chips' }, [h('button', { type: 'button', class: 'chip', 'aria-pressed': String(m.missing), onClick: () => { m.missing = !m.missing; } }, t('i18n.onlyNoDb'))]),
    h('input', { class: 'audit-input', placeholder: t('i18n.search'), 'aria-label': t('i18n.search'), value: m.q, onInput: e => { m.q = e.target.value; } }),
    h('section', { class: 'card' }, [h('h2', t('i18n.bulk')),
      h('textarea', { class: 'i18n-input', rows: 6, 'aria-label': 'JSON', value: m.json, placeholder: '{"btn.save": "Save"}', onInput: e => { m.json = e.target.value; } }),
      button(t('i18n.export'), i18nExport, { class: 'block' }), button(t('i18n.import'), i18nImport, { class: 'block' })]),
    ...keys.map(k => i18nRow(k, src[k])),
    keys.length ? null : h('p', { class: 'empty' }, t('i18n.empty')),
    button(s.saving ? t('i18n.saving') : t('i18n.save', count), i18nSave, { class: 'primary block', disabled: !count || s.saving })];
};

// ---- 의사결정 도구 ----
const DEC_NUMS = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10];   // 중요도·점수 범위 (서버 검증과 동일)
const DEC_TEMPLATES = { job: ['pay', 'grow', 'life'], buy: ['price', 'use', 'last'], move: ['price', 'commute', 'around'] };
const decBlank = () => ({ id: null, step: 0, title: '', open: false, memo: '', at: 0, current: 0, options: ['', ''],
  risks: [], fail: '', action: '', review: '', factors: [0, 1, 2].map(() => ({ name: '', weight: 6, scores: [6, 6] })) });   // 가운데 값 5에서 시작
// 'draft:' 로 시작해야 기존의 로그아웃·24시간 삭제가 함께 적용됨
const decKey = id => (store.get('uid') ? 'draft:' + store.get('uid') + ':dec:' + (id || 'new') : null);
const decKeep = () => { const f = s.dec.form, k = decKey(f.id); f.at = Date.now(); if (k) store.set(k, JSON.stringify(f)); };
const decDrop = id => { const k = decKey(id); if (k) store.del(k); };
const decDraft = id => { try { const d = JSON.parse(store.get(decKey(id))); return d && Date.now() - d.at < DRAFT_MS ? d : null; } catch (e) { return null; } };
const decParse = row => Object.assign({}, row, JSON.parse(row.body));

const decRoute = async (name, id) => {
  if (name === 'dec' || name === 'decshared') {
    const shared = name === 'decshared';
    const rows = await api('GET', (shared ? '/api/shared/decisions' : '/api/decisions') + '?page=0');
    s.dec = { shared: shared, rows: rows, page: 0, more: rows.length === 20 }; s.view = 'dec';
  } else if (name === 'decview' || name === 'decsview') {
    const row = await api('GET', (name === 'decsview' ? '/api/shared/decisions/' : '/api/decisions/') + Number(id));
    // 수정 버튼은 본인 것에만: 관리자도 남의 것은 읽기 전용
    s.dec = { item: decParse(row), shared: name === 'decsview', mine: row.ownerId === store.get('uid') }; s.view = 'decview';
  } else {
    let form = decBlank();
    if (name === 'decedit') {
      const d = decParse(await api('GET', '/api/decisions/' + Number(id)));
      Object.assign(form, { id: d.decisionId, title: d.title, open: d.publicYn === 'Y', memo: d.memo || '', risks: d.risks || [], fail: d.fail || '', action: d.action || '', review: d.review || '', chosen: d.chosen || '', expect: d.expect || '', signal: d.signal || '', checks: d.checks || [], options: d.options, factors: d.factors });
    }
    s.dec = { form: form, draft: decDraft(form.id) }; s.view = 'decform';
  }
};
const decMore = run(async () => {
  const d = s.dec, rows = await api('GET', (d.shared ? '/api/shared/decisions' : '/api/decisions') + '?page=' + (d.page + 1));
  d.page += 1; d.rows = d.rows.concat(rows); d.more = rows.length === 20;
});
const decList = () => {
  const d = s.dec;
  const pick = (on, key, hash) => button(t(key), () => go(hash), { class: on ? 'primary' : 'ghost', 'aria-pressed': String(on) });
  return [h('p', { class: 'dec-card' }, t('dec.how')),
    h('div', { class: 'dec-row' }, [pick(!d.shared, 'dec.mine', '#dec'), pick(d.shared, 'dec.shared', '#decshared')]),
    d.rows.length ? null : h('p', { class: 'dec-hint' }, t('dec.empty')),
    !d.shared && d.rows.some(r => decDue(r) && r.ownerId === store.get('uid'))
      ? h('p', { class: 'dec-card dec-warn' }, decRv().count + ': ' + d.rows.filter(r => decDue(r) && r.ownerId === store.get('uid')).length) : null,
    ...d.rows.map(r => button([h('strong', r.title), h('span', { class: 'dec-hint' },
      (decDue(r) && r.ownerId === store.get('uid') ? '⏰ ' + decRv().due + ' · ' : '') + r.createdAt.slice(0, 10) + (d.shared ? '' : ' · ' + t(r.publicYn === 'Y' ? 'dec.open' : 'dec.closed')))],
      () => go((d.shared ? '#decsview-' : '#decview-') + r.decisionId), { class: 'dec-card dec-item' })),
    d.more ? button(t('dec.more'), decMore) : null,
    button(t('dec.new'), () => go('#decnew'), { class: 'primary dec-wide' })];
};

// 100점 환산 = (중요도 x 점수의 합) / 중요도 합 x 10
const decRank = d => {
  const sum = d.factors.reduce((a, f) => a + f.weight, 0);
  return d.options.map((name, i) => ({ name: name, i: i, total: Math.round(d.factors.reduce((a, f) => a + f.weight * f.scores[i], 0) / sum * 10) }))
    .sort((a, b) => b.total - a.total);
};
// ---- 결정 후 재점검 ----
const DEC_RV = {
  ko: { title: '결정 후 점검', chosen: '실제로 무엇을 골랐나요?', expect: '기대하는 모습 한 줄', signal: '다시 생각할 신호 (예: 야근이 주 3회 이상)', when: '언제 다시 볼까요?',
    d7: '1주', d30: '1개월', d182: '6개월', d365: '1년', save: '저장', cal: '캘린더에 추가', now: '지금 점검하기', due: '점검할 때', count: '점검할 결정',
    expected: '기대대로인가요?', changed: '상황이 바뀌었나요?', signaled: '신호가 나타났나요?', y: '예', n: '아니요', keep: '유지', adjust: '조금 바꾸기', redo: '다시 결정', note: '메모', history: '점검 기록', need: '빈 항목을 골라 주세요.' },
  en: { title: 'Follow-up', chosen: 'What did you actually choose?', expect: 'What you expect, in one line', signal: 'Signal to rethink (e.g. overtime 3+ times a week)', when: 'When to check again?',
    d7: '1 week', d30: '1 month', d182: '6 months', d365: '1 year', save: 'Save', cal: 'Add to calendar', now: 'Check now', due: 'Check due', count: 'Decisions to check',
    expected: 'As expected?', changed: 'Has anything changed?', signaled: 'Did the signal appear?', y: 'Yes', n: 'No', keep: 'Keep', adjust: 'Adjust', redo: 'Decide again', note: 'Note', history: 'History', need: 'Please choose the missing items.' }
};
const decRv = () => DEC_RV[t('dec.lang')] || DEC_RV.en;
const decDay = add => { const now = new Date(); return new Date(now.getTime() - now.getTimezoneOffset() * 60000 + (add || 0) * 86400000).toISOString().slice(0, 10); };
const decDue = r => !!r.review && r.review <= decDay();
const decPut = async (d, extra) => {
  const keys = ['options', 'factors', 'memo', 'risks', 'fail', 'action', 'review', 'chosen', 'expect', 'signal', 'checks'];
  const data = {}, next = Object.assign({}, d, extra);
  keys.forEach(k => { data[k] = next[k] || (k === 'risks' || k === 'checks' ? [] : ''); });
  await api('PUT', '/api/decisions/' + d.decisionId, { title: d.title, open: d.publicYn === 'Y', data: data });
  s.dec.item = next; s.dec.rv = null;
};
// 캘린더 파일: 고민 제목은 넣지 않음 (공유 캘린더 노출 방지)
const decCalendar = d => {
  const day = d.review.replace(/-/g, '');
  const ics = ['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//decision//KO', 'BEGIN:VEVENT', 'UID:decision-' + d.decisionId + '-' + day + '@app',
    'DTSTAMP:' + day + 'T000000Z', 'DTSTART;VALUE=DATE:' + day, 'SUMMARY:' + decRv().title, 'URL:' + location.origin + '/#decview-' + d.decisionId, 'END:VEVENT', 'END:VCALENDAR'].join('\r\n');
  const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([ics], { type: 'text/calendar' })); a.download = 'decision.ics'; a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 1000);   // 내려받기가 시작된 뒤 메모리 해제
};
const decReview = () => {
  const d = s.dec.item, w = decRv(), first = !d.chosen, checking = !first && (decDue(d) || s.dec.checking);
  const rv = s.dec.rv || (s.dec.rv = { chosen: '', expect: '', signal: '', days: 0, expected: '', changed: '', signaled: '', verdict: '', note: '' });
  const pick = (key, values, label) => h('div', { class: 'dec-row' }, values.map(v => button(label(v), () => { rv[key] = v; },
    { class: rv[key] === v ? 'primary' : 'ghost', 'aria-pressed': String(rv[key] === v) })));
  const text = (key, hint) => h('input', { class: 'dec-input', value: rv[key], maxlength: 500, placeholder: hint, onInput: e => { rv[key] = e.target.value; } });
  const when = [h('p', w.when), pick('days', [7, 30, 182, 365], v => w['d' + v])];
  const save = run(async () => {
    const miss = first ? !rv.chosen || !rv.days : !rv.expected || !rv.changed || !rv.signaled || !rv.verdict || (rv.verdict !== 'redo' && !rv.days);
    s.error = miss ? w.need : '';
    if (miss || s.saving) return;
    s.saving = true;
    try {
      const review = rv.days ? decDay(rv.days) : '';
      if (first) { await decPut(d, { chosen: rv.chosen, expect: rv.expect, signal: rv.signal, review: review }); return; }
      const top = decSafe(d)[0];
      const check = { date: decDay(), expected: rv.expected, changed: rv.changed, signaled: rv.signaled, verdict: rv.verdict, note: rv.note, top: top ? top.name + ' ' + top.total : '' };
      await decPut(d, { checks: (d.checks || []).concat([check]).slice(-50), review: review });
      s.dec.checking = false;
      if (check.verdict === 'redo') go('#decedit-' + d.decisionId);   // 점수를 고쳐 다시 비교
    } finally { s.saving = false; }
  });
  const rows = [h('h2', w.title)];
  if (first) {
    rows.push(h('p', w.chosen), pick('chosen', d.options, v => v), text('expect', w.expect), text('signal', w.signal), ...when, button(w.save, save, { class: 'primary dec-wide' }));
  } else {
    rows.push(...[['chosen', d.chosen], ['expect', d.expect], ['signal', d.signal]].filter(x => x[1]).map(x => h('p', [h('strong', w[x[0]]), h('br'), x[1]])));
    if (checking) {
      rows.push(...['expected', 'changed', 'signaled'].map(k => h('div', [h('p', w[k]), pick(k, ['y', 'n'], v => w[v])])),
        pick('verdict', ['keep', 'adjust', 'redo'], v => w[v]), text('note', w.note), ...when, button(w.save, save, { class: 'primary dec-wide' }));
    } else {
      rows.push(h('div', { class: 'dec-row' }, [button(w.now, () => { s.dec.checking = true; }),
        d.review ? button(w.cal + ' (' + d.review + ')', () => decCalendar(d)) : null]));
    }
  }
  const past = (d.checks || []).slice().reverse();
  if (past.length) rows.push(h('h2', w.history), ...past.map(c => h('p', { class: 'dec-memo' },
    c.date + ' · ' + w[c.verdict] + (c.top ? ' · ' + c.top : '') + (c.note ? '\n' + c.note : ''))));
  return h('div', { class: checking && decDue(d) ? 'dec-card dec-warn' : 'dec-card' }, rows);
};

const decView = () => {
  const d = s.dec.item, rank = decRank(d), safe = decSafe(d), first = safe[0], second = safe[1], risks = d.risks || [];
  const gain = f => f.weight * (f.scores[first.i] - f.scores[second.i]);
  const strong = second ? d.factors.slice().sort((a, b) => gain(b) - gain(a))[0] : null;
  const weak = first ? d.factors.slice().sort((a, b) => a.scores[first.i] - b.scores[first.i])[0] : null;
  return [h('h2', d.title),
    h('div', { class: first ? 'dec-card dec-first' : 'dec-card dec-warn' }, first ? [h('h2', t('dec.pick', first.name)),
      h('p', t(risks[first.i] === 'ok' ? 'dec.risk.ok' : 'dec.unchecked'))] : [h('p', t('dec.none'))]),
    first ? decSay(second && first.total - second.total < 5 ? t('dec.close') + ' ' + decEasy().ten : t('dec.tip')) : null,
    ...rank.map(r => h('div', { class: 'dec-card' }, [
      h('div', { class: 'dec-between' }, [h('strong', r.name + (risks[r.i] === 'no' ? ' · ' + t('dec.out') : '')), h('strong', String(r.total))]),
      h('progress', { max: 100, value: r.total, 'aria-label': r.name })])),
    h('details', { class: 'dec-card' }, [h('summary', decEasy().why),
    first ? h('div', [strong && gain(strong) > 0 ? h('p', t('dec.strong', strong.name)) : null, h('p', t('dec.weak', weak.name))]) : null,
    d.memo ? h('div', { class: 'dec-card' }, [h('strong', t('dec.worst')), h('p', { class: 'dec-memo' }, d.memo)]) : null,
    decPlanView(d)]),
    !s.dec.shared && s.dec.mine ? decReview() : null,
    null];
};

// 말로 고르는 5단계. 저장값은 2,4,6,8,10 (기존 1~10 범위 그대로)
const decNumbers = (value, set, label, kind) => h('div', { class: 'dec-levels', role: 'group', 'aria-label': label },
  [1, 2, 3, 4, 5].map(n => { const on = Math.ceil(value / 2) === n;
    return button(t('dec.' + kind + n), () => { set(n * 2); decKeep(); }, { class: on ? 'primary' : 'ghost', 'aria-pressed': String(on) }); }));
const decInput = (tag, value, set, attrs) => h(tag, Object.assign({ class: 'dec-input', value: value, onInput: e => { set(e.target.value); decKeep(); } }, attrs));
// 추천 = 감당하기 어렵다고 한 것을 뺀 최고 점수
const decSafe = d => decRank(d).filter(r => (d.risks || [])[r.i] !== 'no');
// 상황 목록: '상황|선택지,...|따져 볼 것,...' (일본어·중국어 화면은 영어 목록 사용)
const DEC_BOOK = {
  ko: { opts: ['한다', '지금 그대로', '살짝 해 보기', '나중에 다시 정하기'], facs: ['비용', '시간', '마음의 편안함', '후회 가능성', '가족에게 좋은지', '성장'], cats: [
    ['일', ['이직|지금 회사 남기,이직하기,부서 이동,6개월 준비하기|수입,성장,일과 삶의 균형', '퇴사|계속 다니기,휴직하기,구한 뒤 퇴사,바로 퇴사|생활비,건강과 마음,다음 계획', '부서 이동|그대로 있기,이동 신청,겸해서 해 보기|하고 싶은 일,함께할 사람,성장', '부업·창업|안 하기,주말에 작게 시험,부업으로 하기,전업 창업|위험,시간,하고 싶은 정도']],
    ['돈', ['큰 구매|새것 사기,중고 사기,빌려 쓰기,안 사기|비용,자주 쓸지,오래 쓸지', '차 바꾸기|지금 차 타기,중고차,새 차,차 없이 지내기|비용,안전,편리함', '구독 정리|모두 유지,일부 해지,한 달 끊어 보기|비용,자주 쓰는지,대신할 것', '여윳돈 쓰기|비상금,빚 갚기,나를 위해 쓰기,가족과 쓰기|안심,만족,나중의 도움']],
    ['집', ['이사|지금 집 유지,이사하기,고쳐 살기,계약 끝까지 미루기|비용,통근,주변 환경', '집 고치기|그대로 살기,일부만 수리,전체 수리|비용,불편 해소,공사 부담', '집안일 나누기|지금처럼,담당 정하기,번갈아 하기,가전·서비스 쓰기|공평함,지속 가능성,비용', '반려동물|키우지 않기,임시 보호 해 보기,입양하기|돌볼 시간,비용,가족 동의']],
    ['관계', ['거리 두기|지금처럼,만남 줄이기,솔직히 말해 보기,잠시 쉬기|마음의 편안함,관계의 소중함,후회 가능성', '서운함 말하기|직접 말하기,글로 전하기,때를 기다리기,넘어가기|관계 회복,내 마음,갈등 위험', '부탁 거절|들어주기,일부만 돕기,대안 알려 주기,거절하기|내 여유,관계,후회 가능성', '먼저 화해|먼저 연락,만나서 사과,시간 두기,기다리기|관계의 소중함,마음의 편안함,진심 전달']],
    ['부부·가족', ['맞벌이·외벌이|맞벌이,외벌이,시간제로 일하기|가계,아이 돌봄,각자의 만족', '명절 일정|양가 모두,번갈아 가기,짧게 들르기,집에서 쉬기|가족 마음,이동 부담,부부 만족', '부모님 모시기|함께 살기,가까이 살기,방문 돌봄,전문 시설|부모님 뜻,돌봄 가능성,비용', '자녀 학원|다니기,한 과목만,집에서 공부,쉬어 보기|아이 의사,효과,비용']],
    ['나', ['공부 시작|학원,온라인 강의,책으로 혼자,나중에|꾸준히 할 수 있는지,비용,도움', '운동 고르기|걷기·달리기,헬스장,단체 운동,홈트|재미,꾸준함,비용', '주말 보내기|쉬기,가족과 나들이,배우기,밀린 일|회복,즐거움,보람', '계속할까|계속하기,방식 바꾸기,잠시 쉬기,그만두기|의미,부담,후회 가능성']]] },
  en: { opts: ['Do it', 'Keep as is', 'Try a little', 'Decide later'], facs: ['Cost', 'Time', 'Peace of mind', 'Risk of regret', 'Good for family', 'Growth'], cats: [
    ['Work', ['Change jobs|Stay,Move to a new company,Transfer inside,Prepare 6 months|Income,Growth,Work-life balance', 'Quit|Stay,Take leave,Quit after finding a job,Quit now|Living costs,Health,Next plan', 'Team move|Stay,Apply to move,Help part-time first|Work I want,People,Growth', 'Side business|Skip,Weekend test,Side job,Full-time startup|Risk,Time,Motivation']],
    ['Money', ['Big purchase|Buy new,Buy used,Rent,Do not buy|Cost,How often used,Durability', 'Change car|Keep,Used car,New car,No car|Cost,Safety,Convenience', 'Subscriptions|Keep all,Cancel some,Pause one month|Cost,Usage,Alternatives', 'Spare money|Emergency fund,Pay debt,Spend on me,Spend with family|Security,Joy,Future benefit']],
    ['Home', ['Move|Stay,Move,Renovate,Wait until lease ends|Cost,Commute,Neighborhood', 'Repairs|Leave it,Partial repair,Full renovation|Cost,Comfort,Hassle', 'Chores|As now,Assign,Take turns,Use appliances or services|Fairness,Sustainability,Cost', 'Pet|No pet,Foster first,Adopt|Time to care,Cost,Family consent']],
    ['Relationships', ['Keep distance|As now,Meet less,Talk honestly,Take a break|Peace of mind,Value of the bond,Risk of regret', 'Share hurt|Say it,Write it,Wait,Let it go|Repair,My feelings,Conflict risk', 'Say no|Accept,Help partly,Suggest another way,Decline|My capacity,Relationship,Risk of regret', 'Reconcile|Reach out,Apologize in person,Give it time,Wait|Value of the bond,Peace of mind,Sincerity']],
    ['Family', ['Who works|Both work,One works,Part-time|Budget,Childcare,Satisfaction', 'Holidays|Visit both,Alternate,Short visit,Rest at home|Family feelings,Travel,Our satisfaction', 'Parent care|Live together,Live nearby,Home care,Care facility|Parents’ wishes,Feasibility,Cost', 'Tutoring|Enroll,One subject,Study at home,Take a break|Child’s wish,Effect,Cost']],
    ['Me', ['Start learning|Academy,Online course,Books,Later|Consistency,Cost,Usefulness', 'Exercise|Walk or run,Gym,Team sport,Home workout|Fun,Consistency,Cost', 'Weekend|Rest,Family outing,Learn,Catch up|Recovery,Joy,Fulfilment', 'Keep going?|Continue,Change how,Pause,Quit|Meaning,Burden,Risk of regret']]] }
};
const decBook = () => DEC_BOOK[t('dec.lang')] || DEC_BOOK.en;
const decPick = (f, line, cat) => {
  const p = line.split('|');
  f.title = p[0]; f.pick = p[0]; f.options = p[1].split(','); f.risks = [];
  f.factors = p[2].split(',').map(n => ({ name: n, weight: 6, scores: f.options.map(() => 6) }));
  f.warn = cat === 3 || cat === 4;   // 관계·가족은 안전 안내 표시
  f.step = 1; decKeep(); window.scrollTo(0, 0);
};
const decChips = (names, used, add) => {
  const all = names.filter(n => used.indexOf(n) < 0).map(n => button('+ ' + n, () => { add(n); decKeep(); }, { class: 'ghost' }));
  return h('div', [h('div', { class: 'dec-chips' }, all.slice(0, 4)),
    all.length > 4 ? h('details', [h('summary', decEasy().sugg), h('div', { class: 'dec-chips' }, all.slice(4))]) : null]);
};

// 상황별 추가 '선택지|따져 볼 것' (상황 이름으로 찾음)
const DEC_MORE = {
  ko: {
    '이직': '사내에서 역할 바꾸기,조건 다시 협상하기,부업으로 먼저 경험,다른 곳 면접만 보기|상사와 동료,고용 안정,통근', '퇴사': '업무 조정 요청,부서 이동,단축 근무,날짜 정해 준비|재취업 가능성,가족의 안정,배움', '부서 이동': '한 달만 지원 근무,현재 업무 바꾸기,다음 공모 기다리기|상사,평가 영향,워라밸', '부업·창업': '고객에게 먼저 물어보기,동업 해 보기,기술부터 배우기|초기 비용,본업 영향,수익 가능성',
    '큰 구매': '수리해서 쓰기,한 달 기다리기,더 싼 모델,체험해 보기|유지비,되팔기,대신 포기할 것', '차 바꾸기': '수리해서 타기,장기 렌트,카셰어링,1년 뒤 다시|유지비,연비,가족 편의', '구독 정리': '가족 요금제,연간 결제,무료로 대체,필요할 때만 결제|겹치는 서비스,해지 편의,만족', '여윳돈 쓰기': '목표 저축,배움에 쓰기,나눠서 쓰기,석 달 보류|1년 뒤 만족,급할 때 꺼내기,가족 동의',
    '이사': '임시로 살아 보기,동네 안에서 옮기기,방 구조 바꾸기,1년 뒤 다시|학교,직장 거리,공간', '집 고치기': '직접 고치기,여러 곳 견적 받기,가구 배치 바꾸기,내년에|내구성,살 기간,생활 불편', '집안일 나누기': '기준 낮추기,일주일 시험,주말에 몰아 하기,대화 날 정하기|각자 잘하는 것,체력,갈등', '반려동물': '이웃 동물 돌봐 주기,작은 동물부터,1년 뒤 다시|15년 책임,알레르기 여부,여행 제약',
    '거리 두기': '연락 빈도 줄이기,여럿이서만 만나기,선 긋기,관계 정리|존중받는 느낌,반복 여부,주변 영향', '서운함 말하기': '질문부터 하기,제삼자에게 조언 구하기,내 기대 돌아보기|말할 시점,상대의 상황,쌓일 위험', '부탁 거절': '시간 두고 답하기,조건 정해 돕기,이번만 돕기|반복될 가능성,내 건강,공정함', '먼저 화해': '편지 쓰기,작은 호의 건네기,중재 부탁,거리 인정하기|내 책임,상대 준비,놓칠 시간',
    '맞벌이·외벌이': '육아휴직,재택·유연근무,1년만 시험,가족 도움 받기|경력,체력,부부 합의', '명절 일정': '명절 전 방문,모시고 여행,영상 통화,해마다 새로 정하기|아이 컨디션,비용,공평함', '부모님 모시기': '주야간 돌봄,형제자매 분담,자주 방문,한 달 시험|부모님 건강,내 생활,형제 합의', '자녀 학원': '인터넷 강의,과외,친구와 스터디,한 달 체험|아이 체력,스스로 하는 힘,가족 시간',
    '공부 시작': '스터디 모임,하루 10분,자격증 준비,무료 강의 맛보기|흥미,시간,써먹을 곳', '운동 고르기': '수영,자전거,요가·필라테스,2주씩 체험|몸의 무리,가까운 곳,함께할 사람', '주말 보내기': '친구 만나기,운동,혼자 시간,반씩 나누기|다음 주 컨디션,비용,가족', '계속할까': '목표 낮추기,도움 받기,기한 정해 계속,다른 것으로 바꾸기|처음 목적,잃는 것,대신 얻는 것'},
  en: {
    'Change jobs': 'New role inside,Renegotiate,Side project first,Interview only|Manager and team,Job security,Commute', 'Quit': 'Adjust duties,Transfer,Reduced hours,Set a date and prepare|Rehire chance,Family stability,Learning', 'Team move': 'One month support,Reshape current role,Wait for next opening|Manager,Review impact,Balance', 'Side business': 'Ask customers first,Partner up,Learn skills first|Start cost,Day job impact,Earning chance',
    'Big purchase': 'Repair,Wait a month,Cheaper model,Try first|Upkeep,Resale,What I give up', 'Change car': 'Repair,Long-term lease,Car sharing,Revisit in a year|Upkeep,Fuel,Family use', 'Subscriptions': 'Family plan,Pay yearly,Free option,Pay when needed|Overlap,Easy to cancel,Satisfaction', 'Spare money': 'Savings goal,Learning,Split it,Wait 3 months|Joy in a year,Easy access,Family consent',
    'Move': 'Trial stay,Move nearby,Rearrange rooms,Revisit in a year|Schools,Work distance,Space', 'Repairs': 'Do it myself,Get quotes,Rearrange furniture,Next year|Durability,Years staying,Disruption', 'Chores': 'Lower the bar,One week trial,Weekend batch,Set a talk day|Strengths,Energy,Conflict', 'Pet': 'Pet sit first,Start small,Revisit in a year|15-year duty,Allergy,Travel limits',
    'Keep distance': 'Contact less,Meet in groups,Set limits,End it|Respect,Repetition,Effect on others', 'Share hurt': 'Ask first,Seek advice,Check my expectations|Timing,Their situation,Build-up risk', 'Say no': 'Answer later,Help with limits,Just this once|Will it repeat,My health,Fairness', 'Reconcile': 'Write a letter,Small kindness,Ask a mediator,Accept distance|My part,Their readiness,Time lost',
    'Who works': 'Parental leave,Flexible work,Try one year,Family help|Career,Energy,Agreement', 'Holidays': 'Visit earlier,Trip together,Video call,Decide yearly|Child condition,Cost,Fairness', 'Parent care': 'Day care,Share with siblings,Visit often,One month trial|Parent health,My life,Sibling agreement', 'Tutoring': 'Online lessons,Private tutor,Study group,One month trial|Child energy,Self-study,Family time',
    'Start learning': 'Study group,10 minutes a day,Certificate,Free sample class|Interest,Time,Where to use it', 'Exercise': 'Swim,Cycle,Yoga,Try each 2 weeks|Strain,Nearby,Company', 'Weekend': 'See friends,Exercise,Time alone,Split the day|Next week energy,Cost,Family', 'Keep going?': 'Lower the goal,Get help,Continue with a deadline,Switch|Original purpose,What I lose,What I gain'}
};
const decExtra = (f, k) => { const v = (DEC_MORE[t('dec.lang')] || DEC_MORE.en)[f.pick]; return v ? v.split('|')[k].split(',') : []; };

// 《후회 없음》의 네 단계(선택지 넓히기·검증·거리 두기·실패 대비)를 우리 말로 풀어 단계마다 배치
const DEC_GUIDE = {
  ko: { head: '💡 잘 고르는 질문', plan: '실행 계획 (선택)', fail: '1년 뒤 실패했다면 이유가 무엇일까요?', action: '이번 주에 해 볼 작은 행동', review: '다시 생각해 볼 날짜', due: '다시 볼 때가 됐어요. 그때 예상과 지금이 같은지 확인해 보세요.', q: [
    ['‘할까 말까’로만 묻고 있지 않나요? 진짜 원하는 것을 적어 보세요.', '지금 결정하지 않으면 무슨 일이 생기나요?'],
    ['지금 선택지가 모두 사라진다면 무엇을 하겠어요?', '이 돈과 시간으로 할 수 있는 다른 일은?', '둘 다 할 방법은 없나요? (최대 5개, 빼고 넣을 수 있어요)'],
    ['5년 뒤에도 중요한 것은 무엇인가요?', '남의 눈 때문에 넣은 기준은 없나요?'],
    ['마음에 둔 쪽의 반대 증거를 찾아봤나요?', '먼저 겪은 사람에게 물어봤나요?', '짐작인 점수는 작게 시험해 확인하세요.'],
    ['이 선택을 10분 뒤, 10개월 뒤, 10년 뒤 어떻게 느낄까요?', '친한 친구라면 뭐라고 권하겠어요?']] },
  en: { head: '💡 Questions to choose well', plan: 'Action plan (optional)', fail: 'If it failed a year from now, why?', action: 'One small step this week', review: 'Date to reconsider', due: 'Time to review. Did things go as you expected?', q: [
    ['Are you only asking “yes or no”? Write what you really want.', 'What happens if you do not decide now?'],
    ['If all these options vanished, what would you do?', 'What else could this money and time do?', 'Can you do both? (Up to 5, swap as you like)'],
    ['What will still matter in 5 years?', 'Is any factor there only to please others?'],
    ['Have you looked for evidence against your favorite?', 'Have you asked someone who did it?', 'Test guesses with a small trial.'],
    ['How will you feel in 10 minutes, 10 months, 10 years?', 'What would you advise a close friend?']] }
};
const decWords = () => DEC_GUIDE[t('dec.lang')] || DEC_GUIDE.en;
const decGuide = step => h('details', { class: 'dec-card', key: 'guide' + step }, [h('summary', decWords().head), ...decWords().q[step].map(q => h('p', q))]);
const decPlan = f => { const w = decWords(); return h('div', { class: 'dec-card' }, [h('strong', w.plan),
  h('p', w.fail), decInput('textarea', f.fail || '', v => { f.fail = v; }, { maxlength: 500, rows: 2 }),
  h('p', w.action), decInput('input', f.action || '', v => { f.action = v; }, { maxlength: 500 }),
  h('p', w.review), decInput('input', f.review || '', v => { f.review = v; }, { type: 'date' })]); };
const decPlanView = d => { const w = decWords();
  const today = new Date(Date.now() - new Date().getTimezoneOffset() * 60000).toISOString().slice(0, 10);   // 휴대폰 현지 날짜
  return d.fail || d.action || d.review ? h('div', { class: d.review && d.review <= today ? 'dec-card dec-warn' : 'dec-card' }, [
    d.review && d.review <= today ? h('p', w.due) : null,
    ...[['action', d.action], ['fail', d.fail], ['review', d.review]].filter(x => x[1]).map(x => h('p', { class: 'dec-memo' }, [h('strong', w[x[0]]), '\n' + x[1]]))]) : null; };

// ---- 사용법과 맞춤 조언 ----
const DEC_EASY = {
  ko: { show: '📖 사용법 보기', hide: '📖 사용법 접기', sugg: '추천 더 보기', more: '더 꼼꼼히 (선택): 최악의 경우·실행 계획', why: '자세히 보기: 이유와 계획',
    help: [['분야를 누른 뒤 상황을 고르세요.', '없으면 아래 칸에 한 줄로 적고 ‘다음’을 누르세요.'],
      ['고를 수 있는 길을 2~5개 남기세요.', '‘+’ 버튼으로 더하고 ✕로 뺍니다.'],
      ['고를 때 따지는 것을 3개 이상 남기세요.', '각각 나에게 얼마나 중요한지 누릅니다.'],
      ['화면마다 한 가지만 봅니다.', '선택지별로 마음에 드는 정도를 누르세요. 비용은 적을수록 ‘아주 좋음’입니다.'],
      ['1위의 최악을 감당할 수 있는지 누르세요.', '나머지는 비워도 저장됩니다.']],
    two: '둘 중 하나만 고르고 있지 않나요? ‘살짝 해 보기’ 같은 다른 길을 하나 더해 보세요.', flat: '전부 똑같이 중요하면 차이가 안 보여요. 가장 중요한 하나를 정해 보세요.',
    friend: '친한 친구가 같은 고민을 한다면 뭐라고 할까요?', sure: '한쪽이 전부 ‘아주 좋음’이에요. 마음을 이미 정했다면, 반대 이유를 하나만 찾아보세요.',
    ten: '10분 뒤, 10개월 뒤, 10년 뒤에는 어떻게 느낄까요?' },
  en: { show: '📖 How to use', hide: '📖 Hide guide', sugg: 'More suggestions', more: 'Go deeper (optional): worst case and plan', why: 'Details: reasons and plan',
    help: [['Tap an area, then a situation.', 'Or type one line below and tap Next.'], ['Keep 2 to 5 options.', 'Add with “+”, remove with ✕.'],
      ['Keep 3 or more factors.', 'Tap how much each matters to you.'], ['One factor per screen.', 'Rate each option. Lower cost means “Great”.'], ['Say whether you can cope with the worst case.', 'Everything else is optional.']],
    two: 'Only two choices? Add another path, such as “Try a little”.', flat: 'If everything matters equally, nothing stands out. Pick the most important one.',
    friend: 'What would you tell a close friend?', sure: 'One option is “Great” on everything. Find one reason against it.',
    ten: 'How will you feel in 10 minutes, 10 months, 10 years?' }
};
const decEasy = () => DEC_EASY[t('dec.lang')] || DEC_EASY.en;
const decSay = text => h('p', { class: 'dec-say', role: 'note' }, '💬 ' + text);
// 처음에는 펼쳐 보여 주고, 접으면 그 단계는 다음에도 접힌 상태
const decHelp = step => {
  const w = decEasy(), key = 'dec:help:' + step, open = (s.dec.shown === undefined || s.dec.at !== step) ? !store.get(key) : s.dec.shown;
  return h('div', [button(open ? w.hide : w.show, () => { if (open) store.set(key, '1'); else store.del(key); s.dec.at = step; s.dec.shown = !open; }, { class: 'ghost', 'aria-expanded': String(open) }),
    open ? h('ol', { class: 'dec-card dec-steps' }, w.help[step].map(x => h('li', x))) : null]);
};
// 입력 내용을 보고 지금 필요한 조언 하나만
const decAdvice = f => {
  const w = decEasy();
  if (f.step === 1 && f.options.filter(o => o.trim()).length === 2) return decSay(w.two);
  if (f.step === 2 && f.factors.every(x => x.weight >= 8)) return decSay(w.flat);
  if (f.step === 3) return decSay(f.options.some((o, i) => f.factors.every(x => x.scores[i] === 10)) ? w.sure : w.friend);
  if (f.step === 4) return decSay(w.ten);
  return null;
};

const decForm = () => {
  const f = s.dec.form;
  f.risks = f.risks || [];
  const remove = fn => button('✕', () => { fn(); decKeep(); }, { class: 'ghost', 'aria-label': t('btn.delete') });
  const head = q => [h('h2', q)];   // 설명은 사용법 상자로 모음
  let body;
  if (f.step === 0) {
    const book = decBook();
    body = [...head(t('dec.q1'), t('dec.help1')),
      f.id ? null : h('div', { class: 'dec-chips' }, book.cats.map((c, i) => button(c[0], () => { f.cat = i; },
        { class: f.cat === i ? 'primary' : 'ghost', 'aria-pressed': String(f.cat === i) }))),
      !f.id && book.cats[f.cat] ? h('div', { class: 'dec-chips' }, book.cats[f.cat][1].map(line => button(line.split('|')[0], () => decPick(f, line, f.cat)))) : null,
      h('p', { class: 'dec-hint' }, t('dec.own')),
      decInput('input', f.title, v => { f.title = v; }, { maxlength: 200, placeholder: t('dec.q1hint') })];
  } else if (f.step === 1) {
    const addOption = n => {
      const i = f.options.findIndex(o => !o.trim());
      if (i >= 0) f.options[i] = n;
      else if (f.options.length < 5) { f.options.push(n); f.factors.forEach(x => x.scores.push(6)); }
    };
    body = [...head(t('dec.q2'), t('dec.help2')), f.warn ? h('p', { class: 'dec-card dec-warn' }, t('dec.safety')) : null,
      ...f.options.map((o, i) => h('div', { class: 'dec-line' }, [
        decInput('input', o, v => { f.options[i] = v; }, { maxlength: 50, placeholder: t('dec.option') + ' ' + (i + 1) }),
        f.options.length > 2 ? remove(() => { f.options.splice(i, 1); f.risks.splice(i, 1); f.factors.forEach(x => x.scores.splice(i, 1)); }) : null])),
      f.options.length < 5 || f.options.some(o => !o.trim()) ? decChips(decExtra(f, 0).concat(decBook().opts), f.options, addOption) : null,
      f.options.length < 5 ? button('+ ' + t('dec.option'), () => { f.options.push(''); f.factors.forEach(x => x.scores.push(6)); decKeep(); }) : null];
  } else if (f.step === 2) {
    body = [...head(t('dec.q3'), t('dec.help3')), ...f.factors.map((x, i) => h('div', { class: 'dec-card' }, [
      h('div', { class: 'dec-line' }, [decInput('input', x.name, v => { x.name = v; }, { maxlength: 50, placeholder: t('dec.factor') + ' ' + (i + 1) }),
        f.factors.length > 3 ? remove(() => { f.factors.splice(i, 1); }) : null]),
      decNumbers(x.weight, n => { x.weight = n; }, t('dec.weight'), 'w')])),
      f.factors.length < 10 || f.factors.some(x => !x.name.trim()) ? decChips(decExtra(f, 1).concat(decBook().facs), f.factors.map(x => x.name), n => {
        const empty = f.factors.find(x => !x.name.trim());
        if (empty) empty.name = n; else if (f.factors.length < 10) f.factors.push({ name: n, weight: 6, scores: f.options.map(() => 6) });
      }) : null,
      f.factors.length < 10 ? button('+ ' + t('dec.factor'), () => { f.factors.push({ name: '', weight: 6, scores: f.options.map(() => 6) }); decKeep(); }) : null];
  } else if (f.step === 3) {
    const x = f.factors[f.current];
    body = [...head(t('dec.q4', x.name), t('dec.help4')), h('p', { class: 'dec-hint' }, (f.current + 1) + ' / ' + f.factors.length),
      
      ...f.options.map((o, i) => h('div', { class: 'dec-card' }, [h('strong', o), decNumbers(x.scores[i], n => { x.scores[i] = n; }, o, 's')]))];
  } else {
    const top = decSafe(f)[0];
    const answer = (i, v) => { f.risks = f.options.map((o, k) => (k === i ? v : f.risks[k] || '')); decKeep(); };
    body = [...head(t('dec.q5'), t('dec.help5')),
      ...decRank(f).filter(r => f.risks[r.i] === 'no').map(r => h('div', { class: 'dec-card dec-warn' }, [
        h('p', r.name + ' · ' + t('dec.out')), button(t('dec.undo'), () => answer(r.i, ''))])),
      top ? h('div', { class: 'dec-card dec-first' }, [h('p', t('dec.ask', top.name)), h('div', { class: 'dec-row' }, ['ok', 'no'].map(v =>
        button(t('dec.risk.' + v), () => answer(top.i, v), { class: f.risks[top.i] === v ? 'primary' : 'ghost', 'aria-pressed': String(f.risks[top.i] === v) })))])
        : h('p', { class: 'dec-card dec-warn' }, t('dec.none')),
      h('details', { class: 'dec-card' }, [h('summary', decEasy().more),
        decInput('textarea', f.memo, v => { f.memo = v; }, { maxlength: 1000, rows: 3, placeholder: t('dec.memohint') }), decPlan(f)]),
      h('div', { class: 'dec-row' }, [false, true].map(v => button(t(v ? 'dec.open' : 'dec.closed'), () => { f.open = v; decKeep(); },
        { class: f.open === v ? 'primary' : 'ghost', 'aria-pressed': String(f.open === v) })))];
  }
  const end = f.step === 4;
  return [s.dec.draft ? h('div', { class: 'dec-card' }, [h('p', t('dec.draft')), h('div', { class: 'dec-row' }, [
      button(t('dec.resume'), () => { s.dec.form = s.dec.draft; s.dec.draft = null; }, { class: 'primary' }),
      button(t('btn.delete'), () => { decDrop(f.id); s.dec.draft = null; })])]) : null,
    h('progress', { max: 5, value: f.step + 1, 'aria-label': (f.step + 1) + ' / 5' }), decHelp(f.step), decAdvice(f), ...body,
    h('div', { class: 'dec-row dec-nav' }, [
      f.step ? button(t('dec.prev'), () => { s.error = ''; if (f.step === 3 && f.current) f.current -= 1; else { f.step -= 1; if (f.step === 3) f.current = f.factors.length - 1; } }) : null,
      button(t(end ? (s.saving ? 'i18n.saving' : 'btn.save') : 'dec.next'), end ? decSave : decNext, { class: 'primary', disabled: !!s.saving })])];
};
const decNext = () => {
  const f = s.dec.form, blank = v => !String(v).trim();
  if (f.step === 1 && f.options.filter(o => !blank(o)).length >= 2) {
    const keep = f.options.map((o, i) => i).filter(i => !blank(f.options[i]));
    f.risks = keep.map(i => (f.risks || [])[i] || '');
    f.factors.forEach(x => { x.scores = keep.map(i => x.scores[i]); });
    f.options = keep.map(i => f.options[i]);
  }
  if (f.step === 2 && f.factors.filter(x => !blank(x.name)).length >= 3) f.factors = f.factors.filter(x => !blank(x.name));
  const bad = (f.step === 0 && blank(f.title)) || (f.step === 1 && f.options.some(blank)) || (f.step === 2 && f.factors.some(x => blank(x.name)));
  s.error = bad ? t('dec.fill') : '';
  if (bad) return;
  if (f.step === 3 && f.current < f.factors.length - 1) f.current += 1; else { f.step += 1; f.current = 0; }
  window.scrollTo(0, 0);
};
const decSave = run(async () => {
  if (s.saving) return;   // 두 번 눌러 중복 저장되는 것 방지
  const f = s.dec.form;
  const body = { title: f.title, open: f.open, data: { options: f.options, factors: f.factors, memo: f.memo, risks: f.options.map((o, i) => (f.risks || [])[i] || ''), fail: f.fail || '', action: f.action || '', review: f.review || '', chosen: f.chosen || '', expect: f.expect || '', signal: f.signal || '', checks: f.checks || [] } };
  s.saving = true;
  try {
    const id = f.id ? (await api('PUT', '/api/decisions/' + f.id, body), f.id) : (await api('POST', '/api/decisions', body)).decisionId;
    decDrop(f.id); go('#decview-' + id);
  } finally { s.saving = false; }
});
const decDelete = run(async () => {
  if (!confirm(t('confirm.delete'))) return;
  await api('DELETE', '/api/decisions/' + s.dec.item.decisionId); decDrop(s.dec.item.decisionId); go('#dec');
});

const views = {
  dec: decList, decview: decView, decform: decForm,
  i18n: () => i18nView(),
  codes: () => codesView(),
  security: () => [secTabs(), ...s.events.map(eventItem),
    s.events.length ? null : h('p', { class: 'empty' }, t('sec.empty'))],
  rules: () => [secTabs(), s.ruleNotice ? h('p', { class: 'notice', role: 'status' }, s.ruleNotice) : null,
    h('p', { class: 'muted' }, t('sec.ruleNote')),
    ...s.rules.map(ruleItem)],
  loading: () => [h('div', { class: 'loading', role: 'status' }, [h('span', { class: 'spinner', 'aria-hidden': 'true' }), t('common.loading')])],
  error: () => [button(t('btn.retry'), route, { class: 'primary block' })],
  login: () => [h('section', { class: 'auth' }, [
    h('h1', t('app.title')), h('p', { class: 'muted' }, t('login.need')),
    field('input', 'userId', { placeholder: t('login.id'), 'aria-label': t('login.id'), autocomplete: 'username',
      autocapitalize: 'none', autocorrect: 'off', enterkeyhint: 'next' }),
    field('input', 'password', { placeholder: t('login.password'), 'aria-label': t('login.password'), type: 'password',
      autocomplete: 'current-password', enterkeyhint: 'go', onKeyup: e => { if (e.key === 'Enter') login(); } }),
    button(t('login.submit'), login, { class: 'primary block' }),
    button(t('login.google'), () => { location.href = '/api/auth/google/start?hl=' + encodeURIComponent(i18n.lang.replace('_', '-')); }, { class: 'block' }),
    button(t('login.signup'), () => go('#signup'), { class: 'ghost block' }),
    langSelect()])],
  signup: () => [h('section', { class: 'auth' }, [
    h('h1', t('login.signup')), h('p', { class: 'muted' }, t('signup.note')),
    field('input', 'userId', { placeholder: t('signup.id'), 'aria-label': t('login.id'), autocomplete: 'username',
      autocapitalize: 'none', autocorrect: 'off' }),
    field('input', 'password', { placeholder: t('signup.password'), 'aria-label': t('login.password'), type: 'password', autocomplete: 'new-password' }),
    field('input', 'password2', { placeholder: t('signup.password2'), 'aria-label': t('signup.password2'), type: 'password', autocomplete: 'new-password' }),
    s.done ? h('p', { role: 'status' }, s.done) : null,
    button(t('signup.submit'), signup, { class: 'primary block' }),
    h('p', {}, h('a', { href: i18n.lang === 'ko' ? '/privacy.html' : '/privacy.en.html' }, t('signup.privacy'))),
    button(t('signup.back'), () => go('#list'), { class: 'ghost block' }),
    langSelect()])],
  members: () => s.members.map(memberCard),
  shared: () => [listTabs(), catFilter(),
    ...s.shared.map(p => h('a', { class: 'item', href: '#sread-' + p.postId }, [h('b', p.title), h('small', catName(p.categoryCd) + ' · ' + kst(p.createdAt))])),
    s.shared.length ? null : h('p', { class: 'empty' }, t('shared.empty')),
    (s.page > 0 || s.shared.length === 20) ? h('div', { class: 'pager' }, [
      s.page > 0 ? button(t('page.prev'), () => { s.page--; route(); }) : null,
      s.shared.length === 20 ? button(t('page.next'), () => { s.page++; route(); }) : null]) : null],
  sread: () => views.read(),
  list: () => [listTabs(), catFilter(),
    ...s.posts.map(p => h('a', { class: 'item', href: '#post-' + p.postId }, [h('b', p.title), h('small', catName(p.categoryCd) + ' · ' + kst(p.createdAt))])),
    s.posts.length ? null : h('p', { class: 'empty' }, t('list.empty')),
    (s.page > 0 || s.posts.length === 20) ? h('div', { class: 'pager' }, [
      s.page > 0 ? button(t('page.prev'), () => { s.page--; route(); }) : null,
      s.posts.length === 20 ? button(t('page.next'), () => { s.page++; route(); }) : null]) : null],
  read: () => [h('article', { class: 'post' }, [
    h('h2', { class: 'post-title' }, s.post.title), h('small', catName(s.post.categoryCd) + ' · ' + kst(s.post.createdAt)),
    h('div', { class: 'md', innerHTML: markdown(s.post.content) })])],
  edit: () => s.draft ? [h('section', { class: 'card' }, [
    h('h2', t('draft.found')),
    h('p', { class: 'muted' }, kst(s.draft.at) + ' · ' + (s.draft.title || t('draft.untitled'))),
    button(t('draft.resume'), () => { s.form.title = s.draft.title; s.form.content = s.draft.content; if (s.draft.categoryCd) s.form.categoryCd = s.draft.categoryCd; s.draft = null; }, { class: 'primary block' }),
    button(t('draft.discard'), () => { dropDraft(); s.draft = null; }, { class: 'danger block' })])] : [
    s.draftNote ? h('p', { class: 'muted', role: 'status' }, s.draftNote) : null,
    catSelect(s.form.categoryCd, v => { s.form.categoryCd = v; }),
    field('input', 'title', { placeholder: t('edit.title'), 'aria-label': t('edit.title'), maxlength: 200, class: 'title-input' }),
    field('textarea', 'content', { placeholder: t('edit.markdown'), 'aria-label': t('edit.content'), maxlength: 100000, class: 'body-input' })],
  apiform: () => apiForm(),
  apidetail: () => apiDetailView(),
  audit: () => auditView(),
  cwe: () => cweView(),
  apis: () => {
    const shown = s.filter ? s.apis.filter(a => a.status === s.filter) : s.apis;
    return [s.notice ? h('p', { class: 'notice', role: 'status' }, s.notice) : null, filterChips(), ...shown.map(apiItem),
      shown.length ? null : h('p', { class: 'empty' }, s.apis.length ? t('api.emptyStatus') : t('api.emptyAll'))];
  },
  settings: () => [
    h('section', { class: 'card' }, [h('h2', t('lang.label')), langSelect()]),
    h('section', { class: 'card' }, [h('h2', t('theme.label')),
      h('div', { class: 'seg', role: 'group', 'aria-label': t('theme.label') }, Object.keys(THEMES).map(k =>
        h('button', { type: 'button', class: 'seg-btn', 'aria-pressed': String(s.theme === k), onClick: () => applyTheme(k) }, t('theme.' + k))))]),
    s.admin ? h('section', { class: 'card' }, [h('h2', t('set.members')), button(t('set.membersBtn'), () => go('#members'), { class: 'block' })]) : null,
    s.admin ? h('section', { class: 'card' }, [h('h2', t('set.codes')), button(t('set.codesBtn'), () => go('#codes'), { class: 'block' })]) : null,
    s.admin ? h('section', { class: 'card' }, [h('h2', t('i18n.title')), button(t('i18n.open'), () => go('#i18n'), { class: 'block' })]) : null,
    h('section', { class: 'card' }, [h('h2', t('pw.title')),
      field('input', 'current', { placeholder: t('pw.current'), 'aria-label': t('pw.current'), type: 'password', autocomplete: 'current-password' }),
      field('input', 'next', { placeholder: t('pw.next'), 'aria-label': t('pw.nextLabel'), type: 'password', autocomplete: 'new-password' }),
      button(t('pw.submit'), changePassword, { class: 'block' })]),
    h('section', { class: 'card' }, [h('h2', t('account.title')), button(t('account.logout'), logout, { class: 'danger block' })]),
    h('p', { class: 'ver' }, t('app.version', VERSION))]
};

// ---- 공통 틀: 상단바(제목, 현재 화면의 동작), 하단 탭(주 메뉴), 새 글 버튼 ----
const TITLES = { list: '게시판', read: '글 읽기', settings: '설정', shared: '게시판', sread: '글 읽기', signup: '회원 가입' };
// 회원 화면 제목만 사전 사용(관리 화면 제목은 TITLES 그대로)
const TITLE_KEYS = { dec: 'tab.decision', decview: 'tab.decision', decform: 'tab.decision', security: 'tab.security', rules: 'tab.security', audit: 'tab.security', cwe: 'tab.security', apis: 'tab.apis', apidetail: 'api.detailTitle', codes: 'set.codes', members: 'set.membersBtn', i18n: 'i18n.title', list: 'tab.list', shared: 'tab.list', read: 'title.read', sread: 'title.read', settings: 'tab.settings' };
const TABS = [['list', '게시판', '#list'], ['decision', '결정', '#dec'], ['apis', 'API 관리', '#apis'], ['security', '보안', '#security'], ['settings', '설정', '#settings']];
const tabOf = v => (v.indexOf('dec') === 0 ? 'decision' : v === 'read' || v === 'shared' || v === 'sread' ? 'list' : v === 'rules' || v === 'audit' || v === 'cwe' ? 'security' : v === 'members' || v === 'codes' || v === 'i18n' ? 'settings' : v === 'apidetail' ? 'apis' : v);   // 글 읽기 중에도 게시판 탭이 선택된 상태
const header = () => {
  const v = s.view; let left = null, right = [];
  if (v === 'decform') {
    left = button(t('btn.cancel'), () => go('#dec'), { class: 'ghost' });   // 쓰던 내용은 임시 저장에 남음
  } else if (v === 'decview') {
    left = button(t('btn.list'), () => go(s.dec.shared ? '#decshared' : '#dec'), { class: 'ghost' });
    right = !s.dec.shared && s.dec.mine ? [button(t('btn.edit'), () => go('#decedit-' + s.dec.item.decisionId)), button(t('btn.delete'), decDelete, { class: 'danger' })] : [];
  } else if (v === 'read') {
    left = button(t('btn.list'), () => go('#list'), { class: 'ghost' });
    right = [button(t('btn.edit'), () => go('#edit-' + s.post.postId)), button(t('btn.delete'), remove, { class: 'danger' })];
    if (s.isPublic && catOf(s.post.categoryCd).attr1 === 'Y') right.unshift(button(s.isPublic === 'Y' ? t('btn.public') : t('btn.private'), togglePublic));
  } else if (v === 'members' || v === 'codes' || v === 'i18n') {
    left = button(t('btn.settings'), () => go('#settings'), { class: 'ghost' });
  } else if (v === 'sread') {
    left = button(t('btn.list'), () => go('#shared'), { class: 'ghost' });
  } else if (v === 'edit') {
    left = button(t('btn.cancel'), () => history.back(), { class: 'ghost' });
    right = s.draft ? [] : [button(t('btn.save'), save, { class: 'primary' })];
  } else if (v === 'apiform') {
    left = button(t('btn.cancel'), () => go('#apis'), { class: 'ghost' });
    right = [button(s.saving ? t('i18n.saving') : t('btn.save'), saveApi, { class: 'primary', disabled: s.saving })];
  } else if (v === 'apidetail') {
    left = button(t('btn.list'), () => go('#apis'), { class: 'ghost' });
    right = s.detail && editable(s.detail) ? [button(t('btn.edit'), () => go('#apiedit-' + s.detail.id))] : [];
  } else if (v === 'security' || v === 'rules' || v === 'audit') {
    right = [button(t('api.refresh'), () => go('#' + v))];
  } else if (v === 'apis') {
    right = [button(t('api.refresh'), () => go('#apis'), { disabled: !!s.checking }),
      button(s.checking ? t('api.checking') : t('api.checkAll'), checkAll, { class: 'primary', disabled: !!s.checking })];
  }
  const title = v === 'edit' ? (s.form.id ? t('title.edit') : t('title.new'))
    : v === 'apiform' ? (s.form.id ? t('api.editTitle') : t('api.add')) : TITLE_KEYS[v] ? t(TITLE_KEYS[v]) : TITLES[v];
  return h('header', { class: 'bar' }, [left, h('h1', { class: 'bar-title' }, title), h('div', { class: 'bar-actions' }, right)]);
};
const tabbar = () => h('nav', { class: 'tabs', 'aria-label': t('tab.aria') }, TABS.filter(([key]) => s.admin || key === 'list' || key === 'decision' || key === 'settings').map(([key, label, hash]) =>
  h('button', { type: 'button', class: 'tab', 'aria-current': tabOf(s.view) === key ? 'page' : null, onClick: () => go(hash) }, t('tab.' + key))));

const BARE = ['loading', 'error', 'login', 'signup'];   // 상단바·탭 없이 가운데에 보이는 화면
createApp({ render: () => {
  const err = s.error ? h('p', { class: 'error', role: 'alert' }, s.error) : null;
  const body = views[s.view]();
  if (BARE.includes(s.view)) return h('main', { class: 'bare' }, [err, ...body]);
  const editing = s.view === 'edit' || s.view === 'decform' || s.view === 'apiform';   // 글을 쓰는 중에는 탭과 새 글 버튼을 숨겨 실수로 이동하는 것을 막음
  return h('div', { class: 'shell' }, [
    header(),
    h('main', { class: editing ? 'page no-tabs' : 'page' }, [err, ...body]),
    s.view === 'list' ? button(t('btn.newPost'), () => go('#new'), { class: 'fab primary' }) : null,
    s.view === 'apis' ? button(t('api.new'), () => go('#apinew'), { class: 'fab primary', disabled: !!s.checking }) : null,
    editing ? null : tabbar()]);
} }).mount('#app');
window.addEventListener('hashchange', route);
const googleFailed = location.search === '?login=fail';
const googlePending = location.search === '?login=pending';
if (googleFailed || googlePending) history.replaceState(null, '', '/');
route().then(() => {
  if (s.view !== 'login') return;
  if (googleFailed) s.error = t('login.googleFail');
  if (googlePending) s.error = t('login.pending');
});
