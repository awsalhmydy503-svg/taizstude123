const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const ts = require('typescript');
const source = fs.readFileSync(path.join(__dirname, '../src/lib/api.ts'), 'utf8');
const { outputText } = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 } });

function load(fetch, env = { NODE_ENV: 'production', NEXT_PUBLIC_API_BASE_URL: 'https://example.invalid/api/v1/' }, token = null, storage = null, browser = {}) {
  const exports = {};
  new Function('exports', 'process', 'fetch', 'window', 'localStorage', outputText)(exports, { env }, fetch, browser, storage || { getItem: () => token });
  return exports;
}

test('normalizes base URL and preserves authenticated multipart upload', async () => {
  const body = new FormData();
  body.append('file', new Blob(['synthetic']), 'test.txt');
  const api = load(async (url, options) => {
    assert.equal(url, 'https://example.invalid/api/v1/upload');
    assert.equal(options.headers.get('Authorization'), 'Bearer synthetic-token');
    assert.equal(options.headers.has('Content-Type'), false);
    assert.equal(options.body, body);
    return Response.json({ ok: true });
  }, undefined, 'synthetic-token');
  assert.deepEqual(await api.apiFetch('/upload', { method: 'POST', body }), { ok: true });
});

test('missing production URL fails without contacting localhost', async () => {
  const api = load(async () => assert.fail('unexpected request'), { NODE_ENV: 'production' });
  await assert.rejects(api.apiFetch('/schools'), /لم يتم إعداد عنوان/);
});

test('development retains local API fallback', async () => {
  const api = load(async (url) => {
    assert.equal(url, 'http://localhost:8080/api/v1/schools');
    return Response.json([]);
  }, { NODE_ENV: 'development' });
  assert.deepEqual(await api.apiFetch('/schools'), []);
});

test('network failure produces Arabic message and does not retry mutation', async () => {
  let calls = 0;
  const api = load(async () => { calls++; throw new TypeError('Failed to fetch'); });
  await assert.rejects(api.apiFetch('/grades', { method: 'POST' }), /تعذر الاتصال/);
  assert.equal(calls, 1);
});

test('gateway errors handle non-JSON responses', async () => {
  for (const status of [502, 503, 504]) {
    const api = load(async () => new Response('<html>unavailable</html>', { status }));
    await assert.rejects(api.apiFetch('/schools'), new RegExp('غير متاح مؤقتاً.*' + status));
  }
});

test('cancellation and application errors are preserved', async () => {
  const abort = new DOMException('cancelled', 'AbortError');
  await assert.rejects(load(async () => { throw abort; }).apiFetch('/schools'), error => error === abort);
  await assert.rejects(load(async () => Response.json({ message_ar: 'غير مصرح' }, { status: 403 })).apiFetch('/schools'), /غير مصرح/);
  await assert.rejects(load(async () => new Response('', { status: 413 })).apiFetch('/upload'), /حجم الملف/);
});

test('expired authenticated request clears only the matching session; no retry', async () => {
  const store=new Map([['taiz_edu_token','old'],['taiz_edu_user','{}']]);let events=0,calls=0;
  const api=load(async()=>{calls++;return new Response('',{status:401});},undefined,null,{getItem:k=>store.get(k),removeItem:k=>store.delete(k)},{dispatchEvent:()=>events++});
  await assert.rejects(api.apiFetch('/homework',{method:'POST'}),e=>e.code==='SESSION_EXPIRED');
  assert.equal(store.has('taiz_edu_token'),false);assert.equal(events,1);assert.equal(calls,1);
});
test('late 401 never clears a newer login; 403 is not session expiry', async () => {
  const store=new Map([['taiz_edu_token','old'],['taiz_edu_user','{}']]);
  const storage={getItem:k=>store.get(k),removeItem:k=>store.delete(k)};
  const api=load(async()=>{store.set('taiz_edu_token','new');return new Response('',{status:401});},undefined,null,storage,{dispatchEvent:()=>assert.fail('unexpected expiry')});
  await assert.rejects(api.apiFetch('/homework'),e=>e.code==='SESSION_EXPIRED');
  assert.equal(store.get('taiz_edu_token'),'new');
  const denied=load(async()=>new Response('',{status:403}),undefined,null,storage);
  await assert.rejects(denied.apiFetch('/homework'));assert.equal(store.get('taiz_edu_token'),'new');
});
