'use client';
import {useEffect,useState} from 'react';
import {apiFetch} from '@/lib/api';
import {registrationRoles} from './FirstRegistration';

type Request={id:string;fullNameAr:string;phone:string;requestedRole:string;requestStatus:string;districtId:string;schoolId?:string};
type Place={id:string;nameAr:string};
export default function OfficeAdmissions(){
  const [rows,setRows]=useState<Request[]>([]),[places,setPlaces]=useState<Record<string,string>>({});
  const [enabled,setEnabled]=useState(false),[error,setError]=useState(''),[busy,setBusy]=useState(false);
  const [revision,refresh]=useState(0);
  useEffect(()=>{
    try{if(JSON.parse(localStorage.getItem('taiz_edu_user')||'{}').role_code!=='governorate_admin'){setEnabled(false);return;}}catch{setEnabled(false);return;}
    setEnabled(true);let live=true;
    Promise.all([apiFetch<Request[]>('/enrollment-requests'),apiFetch<Place[]>('/schools'),apiFetch<Place[]>('/districts')]).then(([r,s,d])=>{
      if(live){setRows(r.filter(x=>x.requestStatus==='pending'&&['school_principal','supervisor','governorate_admin'].includes(x.requestedRole)));setPlaces(Object.fromEntries([...s,...d].map(x=>[x.id,x.nameAr])));setError('');}
    }).catch(()=>{if(live)setError('تعذر تحميل الطلبات');});
    return ()=>{live=false;};
  },[revision]);
  async function decide(r:Request,decision:string){
    if(!window.confirm((decision==='approved'?'اعتماد':'رفض')+' طلب '+r.fullNameAr+' بصفة '+registrationRoles[r.requestedRole]+'؟'))return;
    setBusy(true);
    try{await apiFetch('/enrollment-requests/'+r.id+'/approve',{method:'POST',body:JSON.stringify({decision})});refresh(v=>v+1);}
    catch(e){setError(e instanceof Error?e.message:'تعذر حفظ القرار');}finally{setBusy(false);}
  }
  if(!enabled)return <section className="teds-panel p-5"><h2 className="font-bold">طلبات الاعتماد لدى مكتب التربية</h2><p className="text-sm text-slate-600">هذه الخدمة مخصصة للإدارة العليا المخولة. يمكن لبقية الحسابات متابعة الخدمات المتاحة ضمن صلاحياتها.</p></section>;
  return <section className="bg-white p-5 rounded-xl border"><h2 className="font-bold">طلبات الاعتماد لدى مكتب التربية</h2>
    {error&&<p role="alert">{error} <button onClick={()=>refresh(v=>v+1)}>إعادة التحميل</button></p>}
    {!error&&!rows.length&&<p>لا توجد طلبات معلّقة.</p>}
    {rows.map(r=><article className="border-t py-3" key={r.id}><p>{r.fullNameAr} • {registrationRoles[r.requestedRole]} • {places[r.districtId]} {r.schoolId&&places[r.schoolId]} • {r.phone}</p>
    <button disabled={busy} onClick={()=>decide(r,'approved')}>اعتماد الحساب</button> • <button disabled={busy} onClick={()=>decide(r,'rejected')}>رفض الطلب</button></article>)}</section>;
}
