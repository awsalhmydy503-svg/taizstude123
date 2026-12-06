'use client';
import {useEffect,useState} from 'react';
import {usePathname} from 'next/navigation';
import Link from 'next/link';
import MinisterialHeader from '@/components/MinisterialHeader';
const allowed:Record<string,string[]>={student:['student'],studio:['lecturer'],school:['school_principal'],guardian:['guardian'],central:['governorate_admin','central_ops','district_director'],supervision:['supervisor'],exams:['student','exam_committee','governorate_admin','school_principal'],noc:['noc_soc_engineer']};
const homes:Record<string,string>={student:'student',lecturer:'studio',school_principal:'school',guardian:'guardian',governorate_admin:'central',central_ops:'central',district_director:'central',supervisor:'supervision',exam_committee:'exams',noc_soc_engineer:'noc'};
export default function DashboardLayout({children}:{children:React.ReactNode}){
 const path=usePathname(),[checked,setChecked]=useState(''),[role,setRole]=useState(''),[expired,setExpired]=useState(false);
 useEffect(()=>{setExpired(false);try{const token=localStorage.getItem('taiz_edu_token');const user=JSON.parse(localStorage.getItem('taiz_edu_user')||'null');setRole(token&&typeof user?.role_code==='string'&&Object.prototype.hasOwnProperty.call(homes,user.role_code)?user.role_code:'');}catch{setRole('');}setChecked(path);
 const expire=()=>setExpired(true);window.addEventListener('taiz-session-expired',expire);return()=>window.removeEventListener('taiz-session-expired',expire);},[path]);
 const portal=path.split('/')[2]||'';
 if(checked!==path)return <main className="teds-panel m-4 p-5" role="status">جارٍ التحقق من الجلسة...</main>;
 if(!role||!allowed[portal]?.includes(role))return <div className="flex flex-col flex-1"><MinisterialHeader/><main id="main-content" className="teds-panel m-4 p-6 space-y-3"><h2 className="text-xl font-bold">{role?'هذه البوابة غير متاحة لصلاحية حسابك':'يلزم تسجيل الدخول'}</h2><p>اختر البوابة الخاصة بحسابك أو سجّل الدخول.</p><Link href={role?'/dashboard/'+homes[role]:'/login?signin=1'} className="teds-primary-button">{role?'العودة إلى بوابتي':'تسجيل الدخول'}</Link></main></div>;
 return <>{expired&&<div role="alert" className="border border-amber-300 bg-amber-50 text-amber-900 p-4"><p>انتهت جلسة الدخول. احفظ ما تستطيع من عملك قبل الانتقال إلى تسجيل الدخول. لن تُعاد أي عملية حفظ تلقائياً.</p><Link href="/login?signin=1" className="underline font-bold">تسجيل الدخول مجدداً</Link></div>}{children}</>;
}
