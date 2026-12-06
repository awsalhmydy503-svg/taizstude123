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
 const routes=['/users/me','/school-platforms','/school-platforms/me','/homework','/guardians/my-children','/learning-reports/schools','/exams','/results','/classrooms/my-schedule','/attendance/register','/ops/dashboard'];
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
   await page.getByText(/\d+ مدرسة نشطة مطابقة/).waitFor();
   await page.getByPlaceholder('اسم المدرسة أو الرمز الوزاري').fill('بحث-لا-يطابق-أي-مدرسة-123456');
   await page.getByText('0 مدرسة نشطة مطابقة',{exact:true}).waitFor();
   await page.getByPlaceholder('اسم المدرسة أو الرمز الوزاري').fill('');
   const hub=page.locator('.teds-service-hub').first();
   await hub.getByRole('searchbox').fill('دليل المدارس');
   await hub.getByRole('link',{name:/دليل المدارس/}).first().waitFor();
   await hub.getByRole('button',{name:'مسح البحث'}).click();
   const favorite=hub.getByRole('button',{name:'إضافة إلى المفضلة: دليل المدارس',exact:true});
   await favorite.click();
   await hub.getByRole('button',{name:/^المفضلة/}).click();
   assert.equal(await hub.locator('.teds-service-grid .teds-service-entry').count(),1);
   await hub.getByRole('button',{name:/^المفضلة/}).click();
   await hub.getByRole('button',{name:'القائمة الجانبية'}).click();
   await hub.locator('dialog').waitFor({state:'visible'});
   await hub.getByRole('button',{name:'إغلاق القائمة الجانبية'}).click();
   await page.getByRole('button',{name:'تفعيل الوضع الليلي'}).click();
   assert.equal(await page.locator('html').getAttribute('data-teds-theme'),'dark');
   await page.getByRole('button',{name:'تفعيل الوضع النهاري'}).click();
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
   await page.getByRole('link',{name:'الدخول الموحد إلى حسابك'}).click();
   await page.waitForURL('**/login?signin=1');
   await page.locator('input[type="password"]').waitFor();
   const password=page.locator('input[autocomplete="current-password"]');
   await page.getByRole('button',{name:'إظهار كلمة المرور',exact:true}).click();
   assert.equal(await password.getAttribute('type'),'text');
   await page.getByRole('button',{name:'إخفاء كلمة المرور',exact:true}).click();
   assert.equal(await password.getAttribute('type'),'password');
   await assertLayout(page,name+' login');
   await page.screenshot({path:'preview-evidence/login-'+name+'.png',fullPage:true});
   assert.deepEqual(errors,[],'Unexpected page error');
   await page.close();
  }
 }finally{await browser.close();}
}
run().catch(e=>{console.error(e);process.exitCode=1;});
