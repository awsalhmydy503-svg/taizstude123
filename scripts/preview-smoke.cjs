// Browser smoke test against the isolated local compose stack.
const assert = require('node:assert/strict');
const {chromium} = require('playwright');
const fs = require('node:fs');
async function assertLayout(page, label){
 const layout=await page.evaluate(()=>({viewport:innerWidth,document:document.documentElement.scrollWidth,dir:document.documentElement.dir,lang:document.documentElement.lang}));
 assert.equal(layout.dir,'rtl',label+' must use RTL');
 assert.equal(layout.lang,'ar',label+' must use Arabic');
 assert.ok(layout.document<=layout.viewport+1,label+' horizontal overflow: '+JSON.stringify(layout));
 console.log(label+' layout: '+JSON.stringify(layout));
}
// Negative HTTP checks: only the disposable loopback stack, no accounts or writes.
async function assertProtectedApi(request=fetch){
 const routes=['/users/me','/school-platforms','/school-platforms/me','/homework','/guardians/my-children','/learning-reports/schools','/exams','/results','/classrooms/my-schedule','/attendance/register','/ops/dashboard','/control-center/overview','/emergency-cases'];
 let checked=0;
 for(const route of routes){
  for(const invalidToken of [false,true]){
   const response=await request('http://127.0.0.1:8080/api/v1'+route,{
    method:'GET',redirect:'error',signal:AbortSignal.timeout(5000),
    headers:invalidToken?{Authorization:'Bearer invalid-preview-token'}:{}
   });
   const status=response.status;
   await response.body?.cancel();
   assert.ok(status===401||status===403,route+' '+(invalidToken?'invalid token':'anonymous')+' must deny access; status='+status);
   checked++;
  }
 }
 console.log('Protected API negative checks: '+checked+' passed');
 return checked;
}
async function run(){
 await assertProtectedApi();
 const browser=await chromium.launch({headless:true});
 try{
  fs.mkdirSync('preview-evidence',{recursive:true});
  for(const [name,viewport] of [['desktop',{width:1440,height:1000}],['mobile',{width:390,height:844}]]){
   const page=await browser.newPage({viewport,locale:'ar-YE'});
   const errors=[];
   page.on('pageerror',e=>errors.push(e.message));
   await page.goto('http://127.0.0.1:3000/',{waitUntil:'domcontentloaded'});
   await page.getByRole('heading',{name:/رؤية تعز\s*للتعليم عن بُعد/}).waitFor();
   await page.locator('img[src="/images/official-emblem.jpg"]').first().waitFor();
   await page.waitForFunction(()=>Array.from(document.images).filter(i=>i.src.includes('official-emblem.jpg')||i.src.includes('taiz-digital-mark.svg')).every(i=>i.complete&&i.naturalWidth>0));
   // The directory now has its own screen on the same origin.
   const homeOrigin=new URL(page.url()).origin;
   await page.getByRole('link',{name:'ابحث عن مدرستك',exact:true}).click();
   await page.waitForURL('**/?service=schools-directory');
   await page.getByText(/\d+ مدرسة نشطة مطابقة/).waitFor();
   assert.equal(new URL(page.url()).origin,homeOrigin);
   assert.equal(await page.locator('[data-service-screen="workspace-overview"]').isVisible(),false);
   assert.equal(await page.locator('[data-service-screen="student-registration"]').isVisible(),false);
   await page.screenshot({path:'preview-evidence/directory-'+name+'.png',fullPage:true});
   await page.getByPlaceholder('اسم المدرسة أو الرمز الوزاري').fill('بحث-لا-يطابق-أي-مدرسة-123456');
   await page.getByText('0 مدرسة نشطة مطابقة',{exact:true}).waitFor();
   await page.getByPlaceholder('اسم المدرسة أو الرمز الوزاري').fill('');
   await assertLayout(page,name+' directory');
   await page.goBack();
   await page.getByRole('link',{name:'الدخول الموحد إلى حسابك'}).waitFor();
   await page.goForward();
   await page.getByText(/\d+ مدرسة نشطة مطابقة/).waitFor();
   await page.getByRole('link',{name:'العودة إلى الخدمات',exact:true}).click();
   await page.getByRole('link',{name:'الدخول الموحد إلى حسابك'}).waitFor();
   assert.equal(await page.locator('[data-service-screen="schools-directory"]').isVisible(),false);
   await assertLayout(page,name+' home');
   if(name==='mobile'){
    const menu=page.locator('button[aria-controls="portal-navigation"]');
    await menu.click();
    assert.equal(await menu.getAttribute('aria-expanded'),'true');
    assert.ok(await page.locator('#portal-navigation').isVisible(),'Mobile menu must open');
    await page.getByRole('button',{name:'إغلاق القائمة',exact:true}).click();
    assert.equal(await menu.getAttribute('aria-expanded'),'false');
    assert.equal(await page.locator('#portal-navigation').isVisible(),false);
   }
   await page.screenshot({path:'preview-evidence/home-'+name+'.png',fullPage:true});
   if(name==='mobile')await page.locator('button[aria-controls="portal-navigation"]').click();
   await page.getByRole('link',{name:'معرفة المهام',exact:true}).click();
   await page.waitForURL('**/dashboard/tasks');
   await page.getByRole('heading',{name:'معرفة المهام',exact:true}).waitFor();
   await page.getByText('مهامك وفق صفة حسابك',{exact:true}).waitFor();
   await assertLayout(page,name+' tasks');
   await page.goBack();
   await page.getByRole('link',{name:'الدخول الموحد إلى حسابك'}).waitFor();
   await page.getByRole('link',{name:'الدخول الموحد إلى حسابك'}).click();
   await page.waitForURL('**/login');
   await page.getByRole('button',{name:/لدي حساب/}).click();
   await page.getByRole('heading',{name:/تسجيل الدخول الموحد/}).waitFor();
   await page.locator('input[type="password"]').waitFor();
   const password=page.locator('input[autocomplete="current-password"]');
   await page.getByRole('button',{name:'إظهار كلمة المرور',exact:true}).click();
   assert.equal(await password.getAttribute('type'),'text');
   await page.getByRole('button',{name:'إخفاء كلمة المرور',exact:true}).click();
   assert.equal(await password.getAttribute('type'),'password');
   await assertLayout(page,name+' login');
   await page.screenshot({path:'preview-evidence/login-'+name+'.png',fullPage:true});

   // Direct emergency unit URL must not show administrative data to a guest.
   await page.goto(homeOrigin+'/dashboard/central?service=emergency-units',{waitUntil:'domcontentloaded'});
   const hub=page.locator('[data-service-screen="emergency-units"]');
   await hub.getByRole('alert').waitFor();
   assert.equal(await hub.locator('.teds-task-card').count(),0);
   // UI-only deterministic fixture: real role and tenant checks run in release-demo-gate.
   const unitIds=['emergency-operations','emergency-platforms','emergency-alternatives','emergency-training','emergency-evaluation'];
   const overview={districts:[],schools:[],scope:'district',canApprove:false,emergency_units:unitIds.map(id=>({id,services:['school-directory','account-readiness']}))};
   await page.route('**/control-center/overview',r=>r.fulfill({json:overview,headers:{'Access-Control-Allow-Origin':homeOrigin}}));
   await page.route('**/emergency-cases',r=>r.fulfill({json:{cases:[],counts:{total:0,drafts:0,active:0,resolved:0,cancelled:0},schools:[{id:'fixture-school',name_ar:'مدرسة اختبار',district_name:'مديرية اختبار'}],scope:'district',canApprove:false,limit:200},headers:{'Access-Control-Allow-Origin':homeOrigin}}));
   await page.reload({waitUntil:'domcontentloaded'});
   await hub.locator('.teds-task-card').first().waitFor();
   assert.equal(await hub.locator('.teds-task-card').count(),5);
   for(const id of unitIds){
    await hub.locator('a[href="?service='+id+'"]').click();
    await page.waitForURL('**/dashboard/central?service='+id);
    const unit=page.locator('[data-service-screen="'+id+'"]');
    await unit.getByText('الخدمات المتاحة الآن',{exact:true}).waitFor();
    assert.ok(await unit.isVisible());
    assert.equal(await hub.isVisible(),false);
    assert.equal(new URL(page.url()).origin,homeOrigin);
    assert.equal(await unit.locator('.teds-task-card').count(),2);
    if(id==='emergency-operations'){
     const form=unit.locator('form').filter({has:page.getByRole('heading',{name:'تسجيل حالة جديدة',exact:true})});
     await form.waitFor();
     assert.equal(await form.getByRole('button',{name:'حفظ مسودة الاستجابة'}).isEnabled(),false);
     await form.getByLabel('المدرسة',{exact:true}).selectOption('fixture-school');
     await form.getByLabel('عنوان الحالة').fill('انقطاع الاتصال - اختبار');
     await form.getByLabel('خطة الاستجابة').fill('توفير مواد تعليمية معتمدة للطلاب');
     assert.equal(await form.getByRole('button',{name:'حفظ مسودة الاستجابة'}).isEnabled(),true);
     assert.equal(await unit.getByRole('button',{name:'اعتماد وتفعيل الاستجابة'}).count(),0);
    }
    await assertLayout(page,name+' '+id);
    await unit.getByRole('link',{name:'جميع وحدات الاستجابة ←',exact:true}).click();
    await hub.locator('.teds-task-card').first().waitFor();
   }
   await page.screenshot({path:'preview-evidence/emergency-units-'+name+'.png',fullPage:true});
   assert.deepEqual(errors,[],'Unexpected page error');
   await page.close();
  }
 }finally{await browser.close();}
}
run().catch(e=>{console.error(e);process.exitCode=1;});
