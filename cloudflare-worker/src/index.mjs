const ORIGIN = 'https://taiz-edu-api.onrender.com/api/v1';
const PORTAL = 'https://frontend-aws-041c.vercel.app';
const routes = new Map([
  ['/api/v1/districts', ['id','code','nameAr']],
  ['/api/v1/schools', ['id','districtId','ministryCode','nameAr','educationStage','status']]
]);
function json(value, status=200, cache='no-store') {
  return new Response(JSON.stringify(value), {status, headers:{
    'content-type':'application/json; charset=utf-8',
    'cache-control':cache,
    'access-control-allow-origin':PORTAL,
    'x-content-type-options':'nosniff'
  }});
}
export async function handle(request, ctx, store, upstream=fetch) {
  const url=new URL(request.url);
  if(request.method!=='GET') return json({error:'METHOD_NOT_ALLOWED'},405);
  // Allow only the known link-attribution parameter; never forward it or cache by it.
  const hasUnsupportedQuery=[...url.searchParams].some(([name,value])=>name!=='utm_source'||value!=='chatgpt.com') || url.searchParams.getAll('utm_source').length>1;
  if(request.headers.has('authorization') || request.headers.has('cookie') || hasUnsupportedQuery) {
    return json({error:'PUBLIC_REQUEST_ONLY'},400);
  }
  if(url.pathname==='/health') return json({status:'UP',service:'public-directory-edge',database:'not_checked'});
  const fields=routes.get(url.pathname);
  if(!fields) return json({error:'NOT_FOUND'},404);
  const key=new Request(url.origin+url.pathname);
  try {
    const hit=await store.match(key);
    if(hit) return hit;
  } catch {}
  try {
    const res=await upstream(ORIGIN+url.pathname.slice('/api/v1'.length),{
      headers:{accept:'application/json'}, redirect:'manual',
      signal:AbortSignal.timeout(12000)
    });
    if(!res.ok || !res.headers.get('content-type')?.includes('application/json')) throw new Error('Invalid upstream response');
    const rows=await res.json();
    if(!Array.isArray(rows) || rows.some(row=>!row || fields.some(k=>typeof row[k]!=='string'))) throw new Error('Invalid directory data');
    const selected=rows.filter(row=>url.pathname!=='/api/v1/schools'||row.status==='active')
      .map(row=>Object.fromEntries(fields.map(k=>[k,row[k]])));
    const response=json(selected,200,'public, max-age=60');
    ctx.waitUntil(store.put(key,response.clone()).catch(()=>{}));
    return response;
  } catch {return json({error:'DIRECTORY_TEMPORARILY_UNAVAILABLE'},503);}
}
export default {fetch(request, env, ctx){return handle(request,ctx,caches.default);}};
