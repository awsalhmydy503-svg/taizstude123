'use client';
import {useEffect,useState} from 'react';
import Link from 'next/link';
import {usePathname,useRouter} from 'next/navigation';
import LearningAlerts from '@/components/LearningAlerts';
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
export default function MinisterialHeader(){
 const router=useRouter(),pathname=usePathname();
 const [user,setUser]=useState<StoredUser|null>(null),[menu,setMenu]=useState(false);
 useEffect(()=>{
   const read=()=>{try{const raw=localStorage.getItem('taiz_edu_user');setUser(raw&&localStorage.getItem('taiz_edu_token')?JSON.parse(raw):null);}catch{setUser(null);}};
   read();setMenu(false);window.addEventListener('storage',read);return()=>window.removeEventListener('storage',read);
 },[pathname]);
 const role=user?roles[user.role_code]:null;
 function logout(){localStorage.removeItem('taiz_edu_token');localStorage.removeItem('taiz_edu_user');setUser(null);setMenu(false);router.replace('/login');}
 return <header className="teds-header">
 <a className="teds-skip" href="#main-content">انتقل إلى المحتوى</a>
 <div className="teds-identity-bar"><div className="teds-header-inner"><span>الجمهورية اليمنية • وزارة التربية والتعليم</span><span className="hidden sm:inline">تعليم رقمي .. لمستقبل أفضل</span></div></div>
 <div className="teds-header-inner teds-brand-row">
 <Link href="/" className="flex items-center gap-3 min-w-0">
 <div className="teds-official-emblem"><img src="/images/official-emblem.jpg" alt="الشعار الرسمي" className="w-full h-full object-contain"/></div>
 <div className="min-w-0"><h1 className="text-sm sm:text-lg font-extrabold leading-tight">مكتب التربية والتعليم بمحافظة تعز</h1><p className="text-[11px] sm:text-xs text-blue-100 mt-1">الإدارة العامة للمنصة الإلكترونية</p></div>
 </Link>
 <div className="flex items-center gap-2">
 <img src="/images/taiz-digital-mark.svg" className="w-10 h-10 sm:w-12 sm:h-12" alt="علامة المنصة الرقمية"/>
 {user?<><LearningAlerts key={user.username} role={user.role_code}/><div className="hidden lg:block text-right max-w-40"><p className="text-xs truncate font-bold">{user.full_name_ar||user.username}</p><p className="text-[11px] text-[#F3D778]">{role?.name||'حساب مسجل'}</p></div><button onClick={logout} className="teds-nav-button">خروج</button></>:<Link href="/login" className="teds-header-login">الدخول الموحد</Link>}
 </div></div>
 <div className="teds-navigation"><div className="teds-header-inner flex-wrap gap-2">
 <button type="button" className="sm:hidden teds-nav-button" aria-expanded={menu} aria-controls="portal-navigation" onClick={()=>setMenu(v=>!v)}>{menu?'إغلاق القائمة':'القائمة الرئيسية'}</button>
 <nav id="portal-navigation" aria-label="التنقل الرئيسي" className={(menu?'flex':'hidden')+' sm:flex flex-wrap items-center gap-1 w-full sm:w-auto'}>
 <Link href="/" aria-current={pathname==='/'?'page':undefined} className="teds-nav-link">الرئيسية</Link>
 {role?.links.map(([href,label])=><Link key={href} href={href} aria-current={pathname===href?'page':undefined} className="teds-nav-link">{label}</Link>)}
 {!user&&<Link href="/#schools-directory" className="teds-nav-link">دليل المدارس والتسجيل</Link>}
 </nav><span className="hidden md:block text-xs text-slate-500">{user?role?.name:'المنظومة التعليمية الرقمية'}</span>
 </div></div></header>;
}
