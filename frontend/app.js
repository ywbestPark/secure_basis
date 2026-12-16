'use strict';
const { createApp, h, reactive } = Vue;
// apis: API 관리 화면의 목록, checking: 지금 점검 중인 API 번호(0이면 없음, 중복 클릭 방지)
const s = reactive({ view: 'loading', posts: [], post: null, page: 0, error: '', form: {}, apis: [], checking: 0 });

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
  let res = await raw(method, url, body);
  if (res.status === 401) {
    refreshing = refreshing || raw('POST', '/api/auth/refresh').finally(() => { refreshing = null; });
    if ((await refreshing).ok) res = await raw(method, url, body);
  }
  if (res.status === 401) { s.view = 'login'; throw new Error(''); }
  if (!res.ok) throw new Error('요청 실패 (' + res.status + ')');
  return res.status === 204 ? null : res.json();
}
const run = fn => async () => {
  s.error = '';
  try { await fn(); } catch (e) { s.error = e.message; if (s.view === 'loading') s.view = 'error'; }
};

// ---- 화면 전환: 주소의 # 값을 사용해 휴대폰 뒤로 가기 지원 ----
const route = run(async () => {
  const [name, id] = location.hash.slice(1).split('-');
  if (name === 'new') { s.form = { title: '', content: '' }; s.view= 'edit'; }
  else if (name === 'apis') {
    // API 관리 화면: 서버의 GET /api/admin/apis (ADMIN 역할만 허용)
    s.apis = await api('GET', '/api/admin/apis'); s.view = 'apis';
  }
  else if (name === 'edit' || name === 'post') {
    s.post = await api('GET', '/api/posts/' + Number(id));
    if (name === 'edit') s.form = { id: s.post.postId, title: s.post.title, content: s.post.content };
    s.view = name === 'edit' ? 'edit' : 'read';
  } else {
    s.posts = await api('GET', '/api/posts?page=' + s.page); s.view= 'list';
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
  s.form = {};
  if (!res.ok) throw new Error('로그인할 수 없습니다.');
  go('#list');
});
const save = run(async () => {
  const body = { title: s.form.title, content: s.form.content };
  if (s.form.id) { await api('PUT', '/api/posts/' + s.form.id, body); go('#post-' + s.form.id); }
  else go('#post-' + (await api('POST', '/api/posts', body)).postId);
});
const remove = run(async () => {
  if (!confirm('삭제할까요?')) return;
  await api('DELETE', '/api/posts/' + s.post.postId); go('#list');
});
const logout = run(async () => {
  await raw('POST', '/api/auth/logout');
  s.posts = []; s.post = null; s.form = {}; s.apis = []; s.view = 'login';   //화면에 남은 데이터 삭제
});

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

const button = (label, onClick, attrs) => h('button', { onClick, ...attrs }, label);
const field = (tag, key, attrs) => h(tag, { ...attrs, value: s.form[key] || '', onInput: e => { s.form[key] = e.target.value; } });
const kst = t => new Date(t).toLocaleString('ko-KR', { timeZone: 'Asia/Seoul' });
const STATUS_TEXT = { VALID: '정상', INVALID: '문제 있음', STALE: '변경됨', UNCHECKED: '점검 안 함' };
// 상태 요약: 상단에 정상/문제 개수를 한눈에 보여줌
const summary = () => {
  const n = {};
  s.apis.forEach(a => { n[a.status] = (n[a.status] || 0) + 1; });
  return h('p', { class: 'summary' }, ['VALID', 'INVALID', 'STALE', 'UNCHECKED']
    .map(k => STATUS_TEXT[k] + ' ' + (n[k] || 0)).join('  /  '));
};
// 상태 라벨: 색뿐 아니라 글자로도 구분됨. 값은 항상 textContent로 들어가므로 XSS 위험 없음
const apiItem = a => h('div', { class: 'api-item' }, [
  h('div', { class: 'api-head' }, [
    h('span', { class: 'badge m-' + a.method }, a.method),
    h('span', { class: 'api-path' }, a.pattern)]),
  h('div', { class: 'api-meta' }, [
    h('span', { class: 'badge st-' + a.status }, STATUS_TEXT[a.status] || a.status),
    h('small', '접근 ' + a.accessType + ' · 쿼리 ' + a.queryCount + '개 · '
      + (a.checkedAt ? kst(a.checkedAt) : '점검 기록 없음'))]),
  // 문제 사유는 서버가 '; '로 이어 저장하므로 한 줄씩 나눠 보여줌
  ...(a.message ? String(a.message).split('; ').map(m => h('p', { class: 'api-msg' }, m)) : []),
  checkable(a) ? button(s.checking === a.id ? '점검 중' : '점검', () => check(a.id),
    { disabled: !!s.checking, class: 'api-btn' }) : null
]);

const views = {
  loading: () => [h('p', '불러오는 중')],
  error: () => [button('다시 시도', route)],
  login: () => [h('h1', '로그인'),
    field('input', 'userId', { placeholder: '아이디', autocomplete:'username' }),
    field('input', 'password', { placeholder: '비밀번호', type: 'password', autocomplete: 'current-password',
      onKeyup: e => { if (e.key === 'Enter') login(); } }),
    button('로그인', login)],
  list: () => [h('nav', [button('새 글', () => go('#new')),
      h('span', [button('API 관리', () => go('#apis')), button('로그아웃', logout)])]),
    ...s.posts.map(p => h('a', { class: 'item', href: '#post-' + p.postId }, [h('b', p.title), h('br'), h('small', kst(p.createdAt))])),
    s.posts.length ? null : h('p', '글이 없습니다.'),
    s.page > 0 ? button('이전', () => { s.page--; route(); }) : null,
    s.posts.length === 20 ? button('다음', () => { s.page++; route(); }) : null],
  apis: () => [h('nav', [button('목록', () => go('#list')),
      h('span', [button('새로고침', () => go('#apis'), { disabled: !!s.checking }),
        button(s.checking ? '점검 중' : '전체 점검', checkAll, { disabled: !!s.checking })])]),
    h('h1', 'API 관리'), summary(),
    ...s.apis.map(apiItem),
    s.apis.length ? null : h('p', '등록된 API가 없습니다.')],
  read: () => [h('nav', [button('목록', () => go('#list')),
      h('span', [button('수정', () => go('#edit-' + s.post.postId)), button('삭제', remove)])]),
    h('h1', s.post.title), h('small', kst(s.post.createdAt)),
    h('div', { class: 'md', innerHTML: markdown(s.post.content) })],
  edit: () => [h('nav', [button('취소', () => history.back()), button('저장', save)]),
    field('input', 'title', { placeholder: '제목', maxlength: 200 }),
    field('textarea', 'content', { placeholder: '마크다운으로 작성', maxlength: 100000 })]
};
createApp({ render: () => h('main', [s.error ? h('p', { class: 'error' }, s.error) : null, ...views[s.view]()]) }).mount('#app');
window.addEventListener('hashchange', route);
route();
