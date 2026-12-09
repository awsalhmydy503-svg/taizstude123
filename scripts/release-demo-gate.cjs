// Run only against the disposable local demo environment, never a real server.
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const BASE='http://127.0.0.1:8180/api/v1';
const roles={
 student:['/practice/quizzes','/homework','/school-library/books','/classrooms/my-schedule'],
 guardian:['/guardians/my-children'],
 lecturer:['/practice/quizzes','/homework','/homework/courses','/classrooms/my-schedule'],
 school_principal:['/schools/me/overview','/account-readiness','/school-library/books'],
 supervisor:['/supervision/my-schools','/inspection-visits','/learning-reports/schools'],
 district_director:['/account-readiness','/learning-reports/schools'],
 governorate_admin:['/account-readiness','/learning-reports/schools'],
 central_ops:['/account-readiness','/learning-reports/schools'],
 exam_committee:['/exams'],
 noc_soc_engineer:['/ops/dashboard','/support-tickets']
};
const wait=ms=>new Promise(r=>setTimeout(r,ms));
const step=()=>Math.floor(Date.now()/30000);
function code(secret,n){
 const buf=Buffer.alloc(8);buf.writeBigUInt64BE(BigInt(n));
 const h=crypto.createHmac('sha1',secret).update(buf).digest();
 return ((h.readUInt32BE(h[19]&15)&0x7fffffff)%1000000).toString().padStart(6,'0');
}
async function run(){
 const pass=process.env.TAIZ_LOCAL_DEMO_PASSWORD;
 const secret=Buffer.from(process.env.TAIZ_LOCAL_TOTP_SECRET||'','base64');
 assert.ok(pass&&pass.length>=24&&secret.length>=20,'Missing private local credentials');
 async function call(path,{token,body,expected=[200]}={}){
  const response=await fetch(BASE+path,{method:body?'POST':'GET',headers:{...(body?{'Content-Type':'application/json'}:{}),...(token?{Authorization:'Bearer '+token}:{})},...(body?{body:JSON.stringify(body)}:{}),redirect:'error',signal:AbortSignal.timeout(20000)});
  assert.ok(expected.includes(response.status),path+' HTTP '+response.status);
  if(!response.ok){await response.body?.cancel();return null;}
  return response.json();
 }
 const report=[];let last=step(),tenant,school,principalToken,emergencyId;
 for(const [role,paths] of Object.entries(roles)){
  while(step()<=last||Date.now()%30000>25000)await wait(500);
  last=step();
  const body={username:'demo.taiz',password:pass,mfaCode:code(secret,last),roleCode:role};
  const login=await call('/auth/login',{body});
  assert.equal(login.user.role_code,role);
  assert.ok(login.access_token);
  tenant??=login.user.tenant_id;school??=login.user.school_id;
  assert.equal(login.user.tenant_id,tenant);assert.equal(login.user.school_id,school);
  const me=await call('/users/me',{token:login.access_token});
  assert.equal(me.roleCode,role);assert.equal(me.userId,login.user.id);
  const results={};
  for(const path of paths)results[path]=await call(path,{token:login.access_token});
  const central=['district_director','governorate_admin','central_ops'].includes(role);
  if(central){
   const overview=await call('/control-center/overview',{token:login.access_token});
   assert.equal(overview.scope,role==='district_director'?'district':'governorate');
   assert.deepEqual(overview.emergency_units.map(u=>u.id),['emergency-operations','emergency-platforms','emergency-alternatives','emergency-training','emergency-evaluation']);
   assert.ok(overview.emergency_units.every(u=>u.services.length>0));
   if(role==='district_director')assert.ok(overview.schools.every(s=>s.district_id===login.user.district_id));
   const emergency=await call('/emergency-cases',{token:login.access_token});
   assert.equal(emergency.canApprove,role!=='district_director');
   if(role==='district_director'){
    emergencyId=crypto.randomUUID();
    assert.ok(emergency.schools.some(s=>s.id===school));
    const draft=await call('/emergency-cases',{token:login.access_token,expected:[201],body:{id:emergencyId,schoolId:school,title:'Fixture outage',cause:'connectivity',severity:'high',learningMode:'asynchronous',responsePlan:'Distribute approved learning material.'}});
    assert.equal(draft.state,'draft');
    await call('/emergency-cases/'+emergencyId+'/transition',{token:login.access_token,expected:[403],body:{version:1,action:'activate'}});
   }else if(role==='governorate_admin'){
    assert.ok(emergency.cases.some(c=>c.id===emergencyId&&c.state==='draft'));
    const active=await call('/emergency-cases/'+emergencyId+'/transition',{token:login.access_token,body:{version:1,action:'activate'}});
    assert.equal(active.state,'active');
    const closed=await call('/emergency-cases/'+emergencyId+'/transition',{token:login.access_token,body:{version:2,action:'resolve',note:'Fixture service restored'}});
    assert.equal(closed.state,'resolved');
   }
  }else{
   await call('/control-center/overview',{token:login.access_token,expected:[403]});
   await call('/emergency-cases',{token:login.access_token,expected:[403]});
  }
  if(role==='student'){
   for(const path of paths)assert.ok(Array.isArray(results[path])&&results[path].length>0,path+' missing synthetic data');
   await call('/account-readiness',{token:login.access_token,expected:[403]});
   await call('/auth/login',{body,expected:[401]}); // replay must be rejected
  }
  if(role==='school_principal') principalToken=login.access_token;
  if(role==='governorate_admin'){
   const password=crypto.randomBytes(18).toString('hex');
   const register=async(role,phone)=>call('/enrollment-requests',{expected:[201],body:{
    fullNameAr:'طالب اختبار قبول مدرسي',phone,districtId:login.user.district_id,
    schoolId:school,requestedGradeCode:role==='student'?'G09':null,role,gender:'male',password
   }});
   const studentPhone='700000123', adultPhone='700000124';
   const studentRequest=await register('student',studentPhone);
   const managerRequest=await register('school_principal',adultPhone);
   const approve=(request,token,expected=[200])=>call('/enrollment-requests/'+request.request_id+'/approve',{token,body:{decision:'approved'},expected});
   await call('/auth/login',{body:{username:studentPhone,password},expected:[401]});
   await approve(managerRequest,principalToken,[403]);
   await approve(studentRequest,login.access_token,[403]);
   await approve(studentRequest,principalToken);
   const accepted=await call('/auth/login',{body:{username:studentPhone,password}});
   assert.equal(accepted.user.school_id,school);
   assert.equal(accepted.user.role_code,'student');
   await call('/classrooms/my-schedule',{token:accepted.access_token});
   await approve(managerRequest,login.access_token);
  }
  if(role==='guardian')assert.ok(results[paths[0]].length>0,'Missing verified synthetic dependent');
  if(role==='supervisor')assert.ok(results[paths[0]].some(s=>s.id===school),'Missing assigned school');
  if(role==='noc_soc_engineer')assert.ok(results[paths[0]].tickets_open>=1,'Missing synthetic ticket');
  report.push({role,paths,result:'PASS'});console.log(role+': PASS');
 }
 for(const path of ['/users/me','/account-readiness','/guardians/my-children','/homework','/ops/dashboard','/control-center/overview','/emergency-cases'])await call(path,{expected:[401,403]});
 fs.mkdirSync('preview-evidence',{recursive:true});
 fs.writeFileSync('preview-evidence/demo-role-gate.json',JSON.stringify({roles:report,anonymousChecks:7,emergencyUnitRoleChecks:10,emergencyCaseRoleChecks:10,mfaReplayRejected:true},null,2));
}
run().catch(e=>{console.error(e.message);process.exitCode=1;});
