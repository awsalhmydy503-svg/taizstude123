'use client';
import {useEffect,useState} from 'react';
import {apiFetch} from '@/lib/api';

export const registrationRoles:Record<string,string>={student:'طالب',lecturer:'معلم',school_principal:'مدير مدرسة',guardian:'ولي أمر',supervisor:'موجّه تربوي',governorate_admin:'مسؤول مكتب التربية والتعليم'};
type District={id:string;nameAr:string};
type School=District & {districtId:string;status:string;educationStage:string};
const field='block w-full mt-1 rounded-lg border border-slate-300 p-2';
export default function FirstRegistration({onLogin}:{onLogin:(phone?:string)=>void}) {
  const [districts,setDistricts]=useState<District[]>([]),[schools,setSchools]=useState<School[]>([]);
  const [role,setRole]=useState('student'),[district,setDistrict]=useState(''),[school,setSchool]=useState('');
  const [error,setError]=useState(''),[receipt,setReceipt]=useState(''),[phone,setPhone]=useState(''),[busy,setBusy]=useState(false),[retry,setRetry]=useState(0);
  const schoolNeeded=!['supervisor','governorate_admin'].includes(role);
  const chosen=schools.find(s=>s.id===school);
  useEffect(()=>{let current=true;setError('');
    Promise.all([apiFetch<District[]>('/districts'),apiFetch<School[]>('/schools')]).then(([d,s])=>{if(current){setDistricts(d);setSchools(s);}}).catch(()=>{if(current)setError('تعذر تحميل دليل المديريات والمدارس');});
    return ()=>{current=false;};
  },[retry]);
  async function submit(e:React.FormEvent<HTMLFormElement>) {
    e.preventDefault();if(busy)return;
    const data=new FormData(e.currentTarget);
    const fullNameAr=String(data.get('name')).trim();
    const number=String(data.get('phone')).trim().replace(/[٠-٩]/g,c=>String('٠١٢٣٤٥٦٧٨٩'.indexOf(c))).replace(/^(\+967|00967)/,'');
    if(fullNameAr.split(/\s+/).length<4 || !/^7\d{8}$/.test(number)){setError('أدخل الاسم الرباعي ورقم جوال يمني من تسعة أرقام يبدأ بالرقم 7');return;}
    setBusy(true);setError('');
    try {
      const result=await apiFetch<{message_ar:string;request_id:string}>('/enrollment-requests',{method:'POST',body:JSON.stringify({fullNameAr,phone:number,districtId:district,gender:data.get('gender'),role,schoolId:schoolNeeded?school:null,requestedGradeCode:data.get('grade'),password:data.get('password')})});
      localStorage.setItem('taiz_registered','1');setPhone(number);
      setReceipt(result.message_ar+(schoolNeeded?' • '+chosen?.nameAr:'')+' — رقم الطلب '+result.request_id);
    }catch(err){setError(err instanceof Error?err.message:'تعذر إرسال الطلب');}finally{setBusy(false);}
  }
  if(receipt)return <section className="space-y-4"><h2 className="text-xl font-bold">تم إرسال طلب التسجيل</h2><p role="status">{receipt}</p><p>بعد القبول، ادخل برقم هاتفك وكلمة المرور التي اخترتها.</p><button onClick={()=>onLogin(phone)}>الانتقال إلى تسجيل الدخول</button></section>;
  return <section className="teds-registration"><h2 className="text-xl font-bold">التسجيل لأول مرة</h2><button className="my-3 underline" onClick={()=>onLogin()}>لدي حساب • تسجيل الدخول</button>
    <form onSubmit={submit} className="space-y-3">
    <label className="block">الاسم الرباعي<input required maxLength={250} name="name" autoComplete="name" className={field}/></label>
    <label className="block">رقم الهاتف<input required name="phone" type="tel" dir="ltr" autoComplete="tel" placeholder="7XXXXXXXX" className={field}/></label>
    <label className="block">المحافظة<select className={field}><option>تعز</option></select></label>
    <label className="block">المديرية<select required className={field} value={district} onChange={e=>{setDistrict(e.target.value);setSchool('');}}><option value="">اختر المديرية</option>{districts.map(d=><option key={d.id} value={d.id}>{d.nameAr}</option>)}</select></label>
    <label className="block">الجنس<select required name="gender" defaultValue="" className={field}><option value="">اختر الجنس</option><option value="male">ذكر</option><option value="female">أنثى</option></select></label>
    <label className="block">صفة الدخول<select value={role} onChange={e=>setRole(e.target.value)} className={field}>{Object.entries(registrationRoles).map(([k,v])=><option key={k} value={k}>{v}</option>)}</select></label>
    {schoolNeeded&&<label className="block">المدرسة<select required value={school} onChange={e=>setSchool(e.target.value)} className={field}><option value="">اختر المدرسة</option>{schools.filter(s=>s.districtId===district&&s.status==='active').map(s=><option key={s.id} value={s.id}>{s.nameAr}</option>)}</select></label>}
    {role==='student'&&<label className="block">الصف<select key={school} required name="grade" defaultValue="" className={field}><option value="">اختر الصف</option>{Array.from({length:12},(_,i)=>i+1).filter(n=>chosen&&(chosen.educationStage==='combined'||(n<=9?chosen.educationStage==='basic':chosen.educationStage==='secondary'))).map(n=><option key={n} value={'G'+String(n).padStart(2,'0')}>{n}</option>)}</select></label>}
    <label className="block">كلمة مرور للدخول لاحقًا<input required type="password" name="password" minLength={8} maxLength={64} autoComplete="new-password" className={field}/></label>
    {error&&<p role="alert">{error} {!districts.length&&<button type="button" onClick={()=>setRetry(x=>x+1)}>إعادة تحميل الدليل</button>}</p>}
    <button disabled={busy||!districts.length} className="w-full rounded-lg bg-[#0B2D5B] p-3 text-white">{busy?'جارٍ إرسال الطلب…':'إرسال طلب القبول'}</button></form></section>;
}
