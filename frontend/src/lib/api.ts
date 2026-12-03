const API_BASE = process.env.NEXT_PUBLIC_API_BASE_URL || 'http://localhost:8080/api/v1';

export async function apiResponse(path: string, options: RequestInit = {}): Promise<Response> {
  const token = typeof window !== 'undefined' ? localStorage.getItem('taiz_edu_token') : null;
  const headers = new Headers(options.headers);
  if (!(options.body instanceof FormData) && !headers.has('Content-Type')) headers.set('Content-Type','application/json');
  if (token && path !== '/auth/login') headers.set('Authorization','Bearer '+token);
  const res=await fetch(API_BASE.replace(/\/$/,'')+path,{...options,headers});
  if(!res.ok){
    const data=await res.json().catch(()=>null);
    throw new Error(data?.message_ar || (res.status===413?'حجم الملف أكبر من الحد المسموح': 'تعذر تنفيذ الطلب ('+res.status+')'));
  }
  return res;
}
export async function apiFetch<T>(path:string,options:RequestInit={}):Promise<T>{
  const res=await apiResponse(path,options);
  return await res.json() as T;
}
