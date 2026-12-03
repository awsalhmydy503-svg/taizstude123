const configuredBase = (process.env.NEXT_PUBLIC_API_BASE_URL || 'http://localhost:8080/api/v1').replace(/\/$/,'');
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
  const response = await fetch(DEMO_API + '/actuator/health', {
    credentials: 'omit',
    cache: 'no-store',
    signal,
  });
  if (!response.ok || (await response.json()).status !== 'UP') {
    throw new Error('Demo API is not ready');
  }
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
  const token = typeof window !== 'undefined' ? localStorage.getItem('taiz_edu_token') : null;
  const headers = new Headers(options.headers);
  if (!(options.body instanceof FormData) && !headers.has('Content-Type')) headers.set('Content-Type','application/json');
  if (token && path !== '/auth/login') headers.set('Authorization','Bearer '+token);
  const res=await fetch(requestBase(path, options, token)+path,{...options,headers});
  if(!res.ok){
    const data=await res.json().catch(()=>null);
    throw new ApiError(data?.message_ar || (res.status===413?'حجم الملف أكبر من الحد المسموح': 'تعذر تنفيذ الطلب ('+res.status+')'), data?.code);
  }
  return res;
}
export async function apiFetch<T>(path:string,options:RequestInit={}):Promise<T>{
  const res=await apiResponse(path,options);
  return await res.json() as T;
}
