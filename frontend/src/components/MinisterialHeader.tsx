'use client';
import {useEffect,useRef,useState} from 'react';
import Link from 'next/link';
import {usePathname,useRouter} from 'next/navigation';
import LearningAlerts from '@/components/LearningAlerts';
import {ServiceLink} from '@/components/ServiceScreen';
interface StoredUser{username:string;full_name_ar:string;role_code:string}
const roles:Record<string,{name:string;links:[string,string][]}>={
 governorate_admin:{name:'الإدارة المركزية',links:[['/dashboard/central','مركز القيادة'],['/dashboard/exams','الاختبارات']]},
 central_ops:{name:'إدارة المنصة',links:[['/dashboard/central','مركز القيادة'],['/dashboard/exams','الاختبارات']]},
 district_director:{name:'إدارة المديرية',links:[['/dashboard/central','مدارس المديرية']]},
 school_principal:{name:'إدارة المدرسة',links:[['/dashboard/school','مدرستي'],['/dashboard/exams','الاختبارات']]},
 lecturer:{name:'المعلم',links:[['/dashboard/studio','استوديو التعليم']]},
 student:{name:'الطالب',links:[['/dashboard/student','مدرستي الرقمية'],['/dashboard/exams','اختباراتي']]},
 guardian:{name:'ولي الأمر',links:[['/dashboard/guardian','متابعة أبنائي']]},
 exam_committee:{name:'لجنة الاختبارات',links:[['/dashboard/exams','إدارة الاختبارات']]},
 supervisor:{name:'التوجيه التربوي',links:[['/dashboard/supervision','الإشراف والتوجيه']]},
 noc_soc_engineer:{name:'التشغيل التقني',links:[['/dashboard/noc','مركز العمليات']]}
};
function readStoredUser(raw:string|null,token:string|null):StoredUser|null{
 if(!raw||!token?.trim())return null;
 try{
  const value=JSON.parse(raw);
  return value&&typeof value.username==='string'&&value.username.trim()&&typeof value.full_name_ar==='string'&&typeof value.role_code==='string'&&Object.prototype.hasOwnProperty.call(roles,value.role_code)?value:null;
 }catch{return null;}
}
export default function MinisterialHeader(){
 const router=useRouter(),pathname=usePathname();
 const [user,setUser]=useState<StoredUser|null>(null),[menu,setMenu]=useState(false);
 const menuButton=useRef<HTMLButtonElement>(null);
 const [ready,setReady]=useState(false);
 const [night,setNight]=useState(false),[largeText,setLargeText]=useState(false),[lite,setLite]=useState(false);
 useEffect(()=>{try{setNight(localStorage.getItem('taiz_ui_theme')==='dark');setLargeText(localStorage.getItem('taiz_ui_text')==='large');setLite(localStorage.getItem('taiz_ui_lite')==='on');}catch{/* Browser storage may be blocked. */}},[]);
 useEffect(()=>{document.documentElement.dataset.tedsTheme=night?'dark':'light';document.documentElement.dataset.tedsText=largeText?'large':'normal';document.documentElement.dataset.tedsLite=lite?'on':'off';},[night,largeText,lite]);
 function changeLite(){const next=!lite;setLite(next);try{localStorage.setItem('taiz_ui_lite',next?'on':'off');}catch{/* Active for this view. */}}
 function changeTheme(){const next=!night;setNight(next);try{localStorage.setItem('taiz_ui_theme',next?'dark':'light');}catch{/* Preference remains active for this view. */}}
 function changeText(){const next=!largeText;setLargeText(next);try{localStorage.setItem('taiz_ui_text',next?'large':'normal');}catch{/* Preference remains active for this view. */}}
 useEffect(()=>{
   const read=()=>{try{setUser(readStoredUser(localStorage.getItem('taiz_edu_user'),localStorage.getItem('taiz_edu_token')));}catch{setUser(null);}finally{setReady(true);}};
   read();setMenu(false);window.addEventListener('storage',read);return()=>window.removeEventListener('storage',read);
 },[pathname]);
 useEffect(()=>{
  if(!menu)return;
  const close=(event:KeyboardEvent)=>{if(event.key==='Escape'){setMenu(false);menuButton.current?.focus();}};
  window.addEventListener('keydown',close);
  return()=>window.removeEventListener('keydown',close);
 },[menu]);
 const role=user?roles[user.role_code]:null;
 function logout(){localStorage.removeItem('taiz_edu_token');localStorage.removeItem('taiz_edu_user');setUser(null);setMenu(false);router.replace('/login');}
 return <header className="teds-header">
 <a className="teds-skip" href="#main-content">انتقل إلى المحتوى</a>
 <div className="teds-identity-bar"><div className="teds-header-inner"><span>الجمهورية اليمنية • وزارة التربية والتعليم</span><span className="hidden sm:inline">تعليم رقمي .. لمستقبل أفضل</span></div></div>
 <div className="teds-header-inner teds-brand-row">
 <ServiceLink path="/" service="workspace-overview" className="teds-brand-link flex items-center gap-3 min-w-0">
 <div className="teds-official-emblem"><img src="/images/official-emblem.jpg" alt="الشعار الرسمي" className="w-full h-full object-contain"/></div>
 <div className="min-w-0"><h1 className="teds-ministerial-title">مكتب التربية والتعليم بمحافظة تعز</h1><p className="text-[11px] sm:text-xs text-blue-100 mt-1">الإدارة العامة للمنصة الإلكترونية</p></div>
 </ServiceLink>
 <div className="teds-header-actions flex items-center gap-2">
 <button type="button" className="teds-display-button" aria-pressed={night} onClick={changeTheme} aria-label={night?"تفعيل الوضع النهاري":"تفعيل الوضع الليلي"} title={night?"الوضع النهاري":"الوضع الليلي"}><svg aria-hidden="true" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round"><path d={night?"M12 2v2 M12 20v2 M2 12h2 M20 12h2 M5 5l2 2 M17 17l2 2 M5 19l2-2 M17 7l2-2":"M20 15A9 9 0 0 1 9 4 9 9 0 1 0 20 15Z"}/>{night&&<circle cx="12" cy="12" r="4"/>}</svg></button>
 <button type="button" className="teds-display-button" aria-pressed={largeText} onClick={changeText} aria-label={largeText?"حجم الخط العادي":"تكبير الخط"} title={largeText?"حجم الخط العادي":"تكبير الخط"}><span aria-hidden="true">ع{largeText?"−":"+"}</span></button>
 <button type="button" className="teds-display-button teds-lite-button" aria-pressed={lite} onClick={changeLite} title="تقليل الزخارف والحركة فقط؛ وضع صوت البث مستقل" aria-label={lite?"إيقاف العرض الخفيف":"تفعيل العرض الخفيف"}><svg aria-hidden="true" viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round"><path d="M4 19V15 M9 19V11 M14 19V7 M19 19V3"/></svg><span>خفيف</span></button>
 <img src="/images/taiz-digital-mark.svg" className="w-10 h-10 sm:w-12 sm:h-12" alt="علامة منصة رؤية تعز"/>
 {!ready?<span role="status" className="text-xs text-blue-100">جارٍ تحميل بيانات الحساب...</span>:user?<><LearningAlerts key={user.username} role={user.role_code}/><details className="teds-account-summary" key={pathname+':'+user.username}><summary aria-label="بطاقة الحساب"><span className="teds-account-avatar" aria-hidden="true"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.7"><circle cx="12" cy="8" r="4"/><path d="M4 22v-2a8 8 0 0 1 16 0v2"/></svg></span><span className="teds-account-caption"><strong>{user.full_name_ar||user.username}</strong><small>{role?.name||'حساب مسجل'}</small></span></summary><div className="teds-account-card"><div className="teds-account-card-heading"><img src="/images/taiz-digital-mark.svg" alt="" width="44" height="44"/><div><p>رؤية تعز للتعليم عن بُعد</p><strong>بطاقة الحساب الرقمية</strong></div></div><p className="teds-account-name">{user.full_name_ar||user.username}</p><p className="teds-account-role">{role?.name||'حساب مسجل'}</p><p className="teds-account-disclaimer">تعريف بواجهة الحساب الحالية فقط؛ ليست بطاقة هوية أو شهادة مدرسية معتمدة.</p></div></details><button type="button" onClick={logout} className="teds-nav-button">خروج</button></>:<Link href="/login" className="teds-header-login">الدخول الموحد</Link>}
 </div></div>
 <div className="teds-navigation"><div className="teds-header-inner flex-wrap gap-2">
 <button ref={menuButton} type="button" className="sm:hidden teds-nav-button" aria-expanded={menu} aria-controls="portal-navigation" onClick={()=>setMenu(v=>!v)}><svg aria-hidden="true" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round"><path d={menu?'M6 6l12 12M18 6 6 18':'M4 6h16M4 12h16M4 18h16'}/></svg>{menu?'إغلاق القائمة':'القائمة الرئيسية'}</button>
 <nav id="portal-navigation" aria-label="التنقل الرئيسي" className={(menu?'flex':'hidden')+' sm:flex flex-wrap items-center gap-1 w-full sm:w-auto'}>
 <ServiceLink path="/" service="workspace-overview" onClick={()=>setMenu(false)} className="teds-nav-link">الرئيسية</ServiceLink>
 <ServiceLink path="/" service="about" onClick={()=>setMenu(false)} className="teds-nav-link">عن المنصة</ServiceLink>
 <Link href="/dashboard/tasks" aria-current={pathname==='/dashboard/tasks'?'page':undefined} onClick={()=>setMenu(false)} className="teds-nav-link teds-tasks-link">معرفة المهام</Link>
 {user&&['governorate_admin','central_ops','district_director'].includes(user.role_code)&&<ServiceLink path="/dashboard/central" service="emergency-units" onClick={()=>setMenu(false)} className="teds-nav-link">وحدات الاستجابة</ServiceLink>}
 {role?.links.map(([href,label])=><ServiceLink key={href} path={href} service="workspace-overview" onClick={()=>setMenu(false)} className="teds-nav-link">{label}</ServiceLink>)}
 {ready&&!user&&<><Link href="/login" prefetch={false} onClick={()=>setMenu(false)} className="teds-nav-link">طلب حساب / دخول</Link><ServiceLink path="/" service="role-guide" onClick={()=>setMenu(false)} className="teds-nav-link">دليل المستخدمين</ServiceLink><ServiceLink path="/" service="schools-directory" onClick={()=>setMenu(false)} className="teds-nav-link">دليل المدارس</ServiceLink><ServiceLink path="/" service="student-registration" onClick={()=>setMenu(false)} className="teds-nav-link">الالتحاق</ServiceLink><ServiceLink path="/" service="portal-help" onClick={()=>setMenu(false)} className="teds-nav-link">المساعدة</ServiceLink></>}
 </nav><span className="teds-role-label text-xs text-slate-600">{user?role?.name:ready?'المنظومة التعليمية الرقمية':''}</span>
 </div></div></header>;
}
