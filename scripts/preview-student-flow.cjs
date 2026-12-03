// Authenticated synthetic student smoke: disposable CI loopback stack only.
const BASE='http://127.0.0.1:8080/api/v1';
function check(ok,message){if(!ok)throw new Error(message);}
async function run(request,timeout,passA,passB){
 check(/^[a-f0-9]{48}$/.test(passA||'')&&/^[a-f0-9]{48}$/.test(passB||'')&&passA!==passB,'Unique synthetic passwords required');
 let passed=0;
 async function call(path,method='GET',token='',body,expected=[200]){
  const response=await request(BASE+path,{method,redirect:'error',signal:timeout(10000),headers:{'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},...(body?{body:JSON.stringify(body)}:{})});
  check(expected.includes(response.status),'Unexpected HTTP '+response.status+' for '+method+' '+path);
  passed++;
  if(response.status!==200){await response.body?.cancel();return null;}
  return await response.json();
 }
 async function student(username,password){
  const login=await call('/auth/login','POST','',{username,password});
  check(typeof login?.access_token==='string'&&login.access_token.length>0&&login.user?.role_code==='student'&&login.user?.school_id,'Student login response invalid');
  const me=await call('/users/me','GET',login.access_token);
  check(me?.userId===login.user.id&&me?.schoolId===login.user.school_id&&me?.roleCode==='student','Authenticated identity mismatch');
  const schedule=await call('/classrooms/my-schedule','GET',login.access_token);
  check(Array.isArray(schedule)&&schedule.every(s=>s.room_scope==='central_shared'||(s.room_scope==='school'&&s.school_id===login.user.school_id)),'Schedule exposes foreign school or invalid scope');
  await call('/learning-reports/schools','GET',login.access_token,undefined,[403]);
  return {token:login.access_token,user:login.user,schedule};
 }
 const a=await student('student.ahmed',passA);
 const b=await student('student.shaab',passB);
 check(a.user.id!==b.user.id&&a.user.school_id!==b.user.school_id&&a.user.tenant_id===b.user.tenant_id,'Distinct same-tenant school fixtures required');
 const room=a.schedule.find(s=>s.room_scope==='school'&&s.session_status==='live'&&s.school_id===a.user.school_id);
 check(room&&/^[a-f0-9-]{36}$/i.test(room.session_id),'Synthetic local live session missing');
 check(!b.schedule.some(s=>s.session_id===room.session_id),'Foreign classroom exposed in schedule');
 const joinPath='/live-sessions/'+room.session_id+'/join';
 await call(joinPath,'POST',b.token,undefined,[403]);
 for(const low of [false,true]){
  const joined=await call(joinPath+'?low_bandwidth='+low,'POST',a.token);
  check(joined?.session_id===room.session_id&&joined.attendance_recorded===true,'Own classroom join or attendance failed');
  check(joined.bitrate_kbps===(low?48:1200),'Connection-mode mismatch');
 }
 const attendance=await call('/attendance/register','GET',a.token);
 check(Array.isArray(attendance)&&attendance.filter(r=>r.lesson_title_ar===room.title_ar&&r.status==='present').length===1,'Expected exactly one recorded presence for synthetic lesson');
 const foreignAttendance=await call('/attendance/register','GET',b.token);
 check(Array.isArray(foreignAttendance)&&!foreignAttendance.some(r=>r.lesson_title_ar===room.title_ar),'Foreign attendance visible');
 // Verify the actual Redis-backed login admission via bounded synthetic requests.
 // Only a nonexistent synthetic identity is used; no legitimate account is locked.
 const rateUser='preview.rate-limit.nonexistent';
 const ratePassword='synthetic-invalid-password';
 async function rateAttempt(expected,username=rateUser){
  const response=await request(BASE+'/auth/login',{
   method:'POST',redirect:'error',signal:timeout(10000),
   headers:{'Content-Type':'application/json'},
   body:JSON.stringify({username,password:ratePassword})
  });
  check(response.status===expected,'Login admission expected '+expected+'; received '+response.status);
  const body=await response.json();
  check(body?.code===(expected===429?'LOGIN_RATE_LIMITED':'INVALID_CREDENTIALS'),'Unexpected login admission response');
  if(expected===429)check(response.headers.get('Retry-After')==='60','Missing rate-limit retry interval');
  passed++;
 }
 for(let i=0;i<12;i++)await rateAttempt(401);
 await rateAttempt(429);
 await rateAttempt(429);
 await rateAttempt(401,'preview.rate-limit.other-nonexistent');
 return passed;
}
module.exports={run};
if(require.main===module){
 if(process.env.GITHUB_ACTIONS!=='true')throw new Error('Disposable GitHub CI only');
 run(fetch,ms=>AbortSignal.timeout(ms),process.env.TAIZ_FIXTURE_A,process.env.TAIZ_FIXTURE_B)
 .then(n=>console.log('Authenticated synthetic student HTTP checks: '+n+' passed'))
 .catch(err=>{console.error(err.message);process.exitCode=1;});
}
