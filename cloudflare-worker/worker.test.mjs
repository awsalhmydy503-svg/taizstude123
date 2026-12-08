import test from 'node:test';
import assert from 'node:assert/strict';
import {handle} from './src/index.mjs';
const url='https://taiz-edu-api.awsalhmydy503.workers.dev';
function fixture(){
  const data=new Map(),pending=[];
  return {store:{async match(k){return data.get(k.url)?.clone();},async put(k,v){data.set(k.url,v);}},ctx:{waitUntil(p){pending.push(p);}},pending};
}
test('public school projection, inactive records excluded, cache hit',async()=>{
  const {store,ctx,pending}=fixture();
  const row={id:'1',districtId:'2',ministryCode:'001',nameAr:'مدرسة',educationStage:'basic',status:'active',privateField:'never publish'};
  let calls=0;
  const upstream=async (address,options)=>{
    calls++;
    assert.equal(address,'https://taiz-edu-api.onrender.com/api/v1/schools');
    assert.equal(options.redirect,'manual');
    assert.deepEqual(options.headers,{accept:'application/json'});
    return Response.json([row,{...row,id:'3',status:'pending'}]);
  };
  const req=new Request(url+'/api/v1/schools');
  const response=await handle(req,ctx,store,upstream);
  assert.equal(response.status,200);
  assert.equal(response.headers.get('cache-control'),'public, max-age=60');
  const result=await response.json();
  assert.equal(result.length,1);
  assert.equal(result[0].nameAr,'مدرسة');
  assert.equal(Object.hasOwn(result[0],'privateField'),false);
  await Promise.all(pending);
  assert.deepEqual(await (await handle(req,ctx,store,upstream)).json(),result);
  const attributed=new Request(url+'/api/v1/schools?utm_source=chatgpt.com');
  assert.deepEqual(await (await handle(attributed,ctx,store,upstream)).json(),result);
  assert.equal(calls,1);
});
test('private requests and write methods never reach upstream',async()=>{
  const {store,ctx}=fixture();
  const upstream=()=>{throw new Error('unexpected request');};
  for(const [request,status] of [
    [new Request(url+'/api/v1/auth/login'),404],
    [new Request(url+'/api/v1/schools',{method:'POST'}),405],
    [new Request(url+'/api/v1/schools',{headers:{authorization:'Bearer fake'}}),400],
    [new Request(url+'/api/v1/schools',{headers:{cookie:'session=fake'}}),400],
    [new Request(url+'/api/v1/schools?district_id=1'),400],
    [new Request(url+'/api/v1/schools?utm_source=chatgpt.com&district_id=1'),400],
    [new Request(url+'/api/v1/schools?utm_source=chatgpt.com&utm_source=chatgpt.com'),400],
    [new Request(url+'/api/v1/schools?utm_source=chatgpt.com',{headers:{authorization:'Bearer fake'}}),400]
  ]) assert.equal((await handle(request,ctx,store,upstream)).status,status);
});
test('upstream errors are not cached and edge health is explicit',async()=>{
  const {store,ctx,pending}=fixture();
  const req=new Request(url+'/api/v1/districts');
  assert.equal((await handle(req,ctx,store,async()=>new Response('unavailable',{status:503}))).status,503);
  assert.equal(pending.length,0);
  assert.equal((await (await handle(new Request(url+'/health'),ctx,store)).json()).database,'not_checked');
});

test('upstream redirects are rejected without caching or following the location',async()=>{
  const {store,ctx,pending}=fixture();
  const req=new Request(url+'/api/v1/districts');
  const upstream=async (_url,options)=>{
    assert.equal(options.redirect,'manual');
    return Response.redirect('https://example.org/',302);
  };
  assert.equal((await handle(req,ctx,store,upstream)).status,503);
  assert.equal(pending.length,0);
});
