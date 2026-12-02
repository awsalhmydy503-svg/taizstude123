// Browser smoke test against the isolated local compose stack.
const assert = require('node:assert/strict');
const {chromium} = require('playwright');
const fs = require('node:fs');
async function run(){
 const browser=await chromium.launch({headless:true});
 try{
  fs.mkdirSync('preview-evidence',{recursive:true});
  for(const [name,viewport] of [['desktop',{width:1440,height:1000}],['mobile',{width:390,height:844}]]){
   const page=await browser.newPage({viewport,locale:'ar-YE'});
   const errors=[];
   page.on('pageerror',e=>errors.push(e.message));
   await page.goto('http://127.0.0.1:3000/',{waitUntil:'domcontentloaded'});
   await page.getByRole('heading',{name:/تعليم رقمي\s*لمستقبل أفضل/}).waitFor();
   await page.locator('img[src="/images/official-emblem.jpg"]').first().waitFor();
   await page.waitForFunction(()=>Array.from(document.images).filter(i=>i.src.includes('official-emblem.jpg')||i.src.includes('taiz-digital-mark.svg')).every(i=>i.complete&&i.naturalWidth>0));
   await page.getByText(/\d+ مدرسة نشطة مطابقة/).waitFor();
   await page.getByPlaceholder('اسم المدرسة أو الرمز الوزاري').fill('بحث-لا-يطابق-أي-مدرسة-123456');
   await page.getByText('0 مدرسة نشطة مطابقة',{exact:true}).waitFor();
   await page.getByPlaceholder('اسم المدرسة أو الرمز الوزاري').fill('');
   await page.screenshot({path:'preview-evidence/home-'+name+'.png',fullPage:true});
   await page.getByRole('link',{name:'الدخول الموحد إلى حسابك'}).click();
   await page.waitForURL('**/login');
   await page.locator('input[type="password"]').waitFor();
   await page.screenshot({path:'preview-evidence/login-'+name+'.png',fullPage:true});
   const width=await page.evaluate(()=>({viewport:innerWidth,document:document.documentElement.scrollWidth}));
   assert.deepEqual(errors,[],'Unexpected page error');
   console.log(name+' login layout: '+JSON.stringify(width));
   await page.close();
  }
 }finally{await browser.close();}
}
run().catch(e=>{console.error(e);process.exitCode=1;});
