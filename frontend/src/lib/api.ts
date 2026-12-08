const configuredBase = (process.env.NEXT_PUBLIC_API_BASE_URL ||
  (process.env.NODE_ENV !== 'production' ? 'http://localhost:8080/api/v1' : '')).replace(/\/+$/, '');
const API_BASE = configuredBase === 'https://taiz-edu-api.onrender.com' ? configuredBase + '/api/v1' : configuredBase;
const DEMO_API = 'https://taiz-education-v2-api-preview.onrender.com/api/v1';
export const isProductionPortal = API_BASE === 'https://taiz-edu-api.onrender.com/api/v1';

export const hasIsolatedDemoLogin = isProductionPortal || API_BASE === DEMO_API;

// The reserved public phone alias is routed only to the isolated demo API.
export function normalizeLoginUsername(value: string): string {
  return value.trim().replace(/[٠-٩]/g,c=>String('٠١٢٣٤٥٦٧٨٩'.indexOf(c))).replace(/^(?:\+967|00967)(7\d{8})$/,'$1');
}
export const isPublicDemoPhone = (value: string): boolean => normalizeLoginUsername(value) === '739386046';

export async function prepareDemoLogin(signal: AbortSignal): Promise<void> {
  // Render cold starts can take several minutes. Retry only anonymous health
  // requests, never credentials or login POSTs. Each probe is bounded.
  while (!signal.aborted) {
    const probe = new AbortController();
    const cancel = () => probe.abort();
    signal.addEventListener('abort', cancel, { once: true });
    const timer = setTimeout(cancel, 12_000);
    try {
      const response = await fetch(DEMO_API + '/actuator/health', {
        credentials: 'omit', cache: 'no-store', signal: probe.signal,
      });
      if (response.ok && (await response.json()).status === 'UP') return;
    } catch { /* Retry a transient network error or a starting instance. */ }
    finally { clearTimeout(timer); signal.removeEventListener('abort', cancel); }
    if (signal.aborted) break;
    await new Promise<void>(resolve => {
      const done = () => { clearTimeout(delay); signal.removeEventListener('abort', done); resolve(); };
      const delay = setTimeout(done, 3000);
      signal.addEventListener('abort', done, { once: true });
    });
  }
  throw new DOMException('Demo readiness check cancelled', 'AbortError');
}

function requestBase(path: string, options: RequestInit, token: string | null): string {
  if (!isProductionPortal || typeof window === 'undefined') return API_BASE;
  try {
    // Login routes only the reserved demo username; real credentials never leave production.
    const user = path === '/auth/login'
      ? JSON.parse(typeof options.body === 'string' ? options.body : '{}')
      : token ? JSON.parse(localStorage.getItem('taiz_edu_user') || '{}') : {};
    return typeof user.username === 'string' && (user.username.trim() === 'demo.taiz' || (path === '/auth/login' && user.roleCode && isPublicDemoPhone(user.username))) ? DEMO_API : API_BASE;
  } catch { return API_BASE; }
}

export class ApiError extends Error {
  constructor(message: string, readonly code?: string) { super(message); Object.setPrototypeOf(this, new.target.prototype); }
}

export async function apiResponse(path: string, options: RequestInit = {}): Promise<Response> {
  if (!API_BASE) throw new Error('لم يتم إعداد عنوان خادم المنصة. يرجى التواصل مع الدعم الفني.');
  const token = typeof window !== 'undefined' ? localStorage.getItem('taiz_edu_token') : null;
  const headers = new Headers(options.headers);
  if (!(options.body instanceof FormData) && !headers.has('Content-Type')) headers.set('Content-Type','application/json');
  if (token && path !== '/auth/login') headers.set('Authorization','Bearer '+token);
  let res: Response;
  try {
    res = await fetch(requestBase(path, options, token)+path,{...options,headers});
  } catch (error) {
    if (options.signal?.aborted || (error instanceof Error && error.name === 'AbortError')) throw error;
    throw new Error('تعذر الاتصال بخادم المنصة. تحقق من اتصال الإنترنت وحاول مجدداً.');
  }
  if(!res.ok){
    if ([502, 503, 504].includes(res.status)) {
      throw new Error('خادم المنصة غير متاح مؤقتاً ('+res.status+'). حاول مجدداً لاحقاً.');
    }
    const data=await res.json().catch(()=>null);
    throw new ApiError(data?.message_ar || (res.status===413?'حجم الملف أكبر من الحد المسموح': 'تعذر تنفيذ الطلب ('+res.status+')'), data?.code);
  }
  return res;
}
export async function apiFetch<T>(path:string,options:RequestInit={}):Promise<T>{
  const res=await apiResponse(path,options);
  return await res.json() as T;
}

/** Public directory only: never forward a session or write request to the edge. */
export async function publicDirectoryFetch<T>(path: '/districts' | '/schools'): Promise<T> {
  if (path !== '/districts' && path !== '/schools') throw new Error('Invalid public directory route');
  if (!API_BASE) throw new Error('لم يتم إعداد عنوان خادم المنصة.');
  const edge = 'https://taiz-edu-api.awsalhmydy503.workers.dev/api/v1';
  const enabled = isProductionPortal && process.env.NEXT_PUBLIC_DIRECTORY_EDGE_ENABLED === 'true';
  async function read(base: string, timeout: number, cache: RequestCache): Promise<T> {
    const response = await fetch(base + path, {
      method: 'GET', credentials: 'omit', redirect: 'error',
      headers: { Accept: 'application/json' }, cache,
      signal: AbortSignal.timeout(timeout)
    });
    if (!response.ok) throw new Error('Directory unavailable');
    const rows: unknown = await response.json();
    const fields = path === '/districts' ? ['id','code','nameAr'] :
      ['id','districtId','ministryCode','nameAr','educationStage','status'];
    if (!Array.isArray(rows) || rows.some(row => !row || fields.some(key => typeof row[key] !== 'string'))) {
      throw new Error('Invalid directory response');
    }
    return rows as T;
  }
  if (enabled) {
    try { return await read(edge, 5000, 'default'); }
    catch { /* Only an anonymous GET may fall back. */ }
  }
  return read(API_BASE, 20000, 'no-store');
}
