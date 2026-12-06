const API_BASE = (process.env.NEXT_PUBLIC_API_BASE_URL ||
  (process.env.NODE_ENV !== 'production' ? 'http://localhost:8080/api/v1' : '')).replace(/\/+$/, '');

export async function apiResponse(path: string, options: RequestInit = {}): Promise<Response> {
  if (!API_BASE) throw new Error('لم يتم إعداد عنوان خادم المنصة. يرجى التواصل مع الدعم الفني.');
  const token = typeof window !== 'undefined' ? localStorage.getItem('taiz_edu_token') : null;
  const headers = new Headers(options.headers);
  if (!(options.body instanceof FormData) && !headers.has('Content-Type')) headers.set('Content-Type','application/json');
  if (token) headers.set('Authorization','Bearer '+token);
  let res: Response;
  try {
    res = await fetch(API_BASE+path,{...options,headers});
  } catch (error) {
    if (options.signal?.aborted || (error instanceof Error && error.name === 'AbortError')) throw error;
    throw new Error('تعذر الاتصال بخادم المنصة. تحقق من اتصال الإنترنت وحاول مجدداً.');
  }
  if(!res.ok){
    if ([502, 503, 504].includes(res.status)) {
      throw new Error('خادم المنصة غير متاح مؤقتاً ('+res.status+'). حاول مجدداً لاحقاً.');
    }
    const data=await res.json().catch(()=>null);
    throw new Error(data?.message_ar || (res.status===413?'حجم الملف أكبر من الحد المسموح': 'تعذر تنفيذ الطلب ('+res.status+')'));
  }
  return res;
}
export async function apiFetch<T>(path:string,options:RequestInit={}):Promise<T>{
  const res=await apiResponse(path,options);
  return await res.json() as T;
}
