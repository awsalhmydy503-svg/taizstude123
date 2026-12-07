const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const ts = require('typescript');
const source = fs.readFileSync(path.join(__dirname, '../src/lib/api.ts'), 'utf8');
const { outputText } = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 } });

function load(fetch, env = { NODE_ENV: 'production', NEXT_PUBLIC_API_BASE_URL: 'https://example.invalid/api/v1/' }, token = null) {
  const exports = {};
  new Function('exports', 'process', 'fetch', 'window', 'localStorage', outputText)(exports, { env }, fetch, {}, { getItem: () => token });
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

test('public directory edge is opt-in and never forwards session credentials', async () => {
  const env={NODE_ENV:'production', NEXT_PUBLIC_API_BASE_URL:'https://taiz-edu-api.onrender.com/api/v1', NEXT_PUBLIC_DIRECTORY_EDGE_ENABLED:'true'};
  const api=load(async (url,opts)=>{
    assert.equal(url,'https://taiz-edu-api.awsalhmydy503.workers.dev/api/v1/districts');
    assert.equal(opts.credentials,'omit');
    assert.equal(opts.method,'GET');
    assert.equal(new Headers(opts.headers).has('Authorization'),false);
    assert.equal(new Headers(opts.headers).has('Content-Type'),false);
    return Response.json([{id:'1',code:'001',nameAr:'مديرية'}]);
  },env,'private-token');
  assert.equal((await api.publicDirectoryFetch('/districts')).length,1);
  await assert.rejects(api.publicDirectoryFetch('/auth/login'),/Invalid public directory route/);
});
test('public edge failure falls back only to anonymous production directory', async () => {
  const env={NODE_ENV:'production', NEXT_PUBLIC_API_BASE_URL:'https://taiz-edu-api.onrender.com/api/v1', NEXT_PUBLIC_DIRECTORY_EDGE_ENABLED:'true'};
  const calls=[];
  const api=load(async (url,opts)=>{
    calls.push(url);
    assert.equal(opts.credentials,'omit');
    assert.equal(new Headers(opts.headers).has('Authorization'),false);
    return calls.length===1?Response.json({error:'unavailable'},{status:503}):Response.json([]);
  },env,'private-token');
  assert.deepEqual(await api.publicDirectoryFetch('/schools'),[]);
  assert.deepEqual(calls,['https://taiz-edu-api.awsalhmydy503.workers.dev/api/v1/schools','https://taiz-edu-api.onrender.com/api/v1/schools']);
});
test('directory stays on configured API when edge is disabled or preview is used',async()=>{
  for(const [base,enabled] of [['https://taiz-edu-api.onrender.com/api/v1','false'],['https://example.invalid/api/v1','true']]){
    const api=load(async (url,opts)=>{
      assert.equal(url,base+'/schools');
      assert.equal(opts.credentials,'omit');
      return Response.json([]);
    },{NODE_ENV:'production',NEXT_PUBLIC_API_BASE_URL:base,NEXT_PUBLIC_DIRECTORY_EDGE_ENABLED:enabled},'private-token');
    assert.deepEqual(await api.publicDirectoryFetch('/schools'),[]);
  }
});
