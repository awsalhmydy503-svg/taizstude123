'use client';
import {useEffect,useMemo,useState} from 'react';
import {apiFetch} from '@/lib/api';
type Row={id:string;name_ar:string;district_id:string;district_name:string;enrolled_students:number;ended_lessons:number;present_records:number;attendance_records:number;homework_count:number;homework_submitted:number;homework_graded:number;practice_attempts:number;published_results:number;marks_earned:number|null;marks_possible:number|null};
type Data={academic_year:{code:string;name_ar:string};schools:Row[];scope:string};
const metrics:[keyof Row,string][]=[['enrolled_students','طلاب بقيد نشط'],['ended_lessons','حصص منتهية'],['present_records','سجلات حاضر'],['attendance_records','سجلات الحضور'],['homework_count','واجبات منشورة'],['homework_submitted','واجبات مسلّمة'],['homework_graded','واجبات مصححة'],['practice_attempts','محاولات تدريب'],['published_results','نتائج اختبارات منشورة']];
const fmt=(v:number)=>Number(v).toLocaleString('ar-YE');
export default function LearningReports(){
 const [data,setData]=useState<Data|null>(null),[district,setDistrict]=useState(''),[search,setSearch]=useState(''),[error,setError]=useState(''),[loading,setLoading]=useState(true);
 async function load(){setLoading(true);setError('');try{setData(await apiFetch<Data>('/learning-reports/schools'));}catch(e){setData(null);setError(e instanceof Error?e.message:'تعذر تحميل التقارير');}finally{setLoading(false);}}
 useEffect(()=>{void load();},[]);
 const visible=useMemo(()=>data?.schools.filter(s=>(!district||s.district_id===district)&&(!search.trim()||s.name_ar.includes(search.trim())))||[],[data,district,search]);
 const districts=Array.from(new Map((data?.schools||[]).map(s=>[s.district_id,s.district_name])));
 const sum=(key:keyof Row)=>visible.reduce((n,r)=>n+Number(r[key]||0),0);
 function rate(r:Row){return r.marks_earned!==null&&r.marks_possible!==null&&Number(r.marks_possible)>0?fmt(Math.round(Number(r.marks_earned)/Number(r.marks_possible)*1000)/10)+'%':'—';}
 return <section id="learning-reports" className="teds-panel p-5 space-y-4">
 <div className="flex flex-wrap justify-between gap-2"><div><h3 className="text-2xl font-extrabold text-[#0B2D5B]">لوحة مؤشرات التعليم والتحصيل</h3><p className="text-sm text-slate-600">سجلات العام الدراسي الحالي {data?.academic_year.name_ar||''} — حسب نطاق الصلاحية</p></div><button className="teds-primary-button" disabled={loading} onClick={load}>تحديث البيانات</button></div>
 {error&&<p role="alert" className="bg-red-50 text-red-800 rounded-xl p-3">{error}</p>}{loading&&<p>جارٍ تحميل المؤشرات...</p>}
 {data&&!loading&&<><div className="grid sm:grid-cols-2 gap-3"><label className="block text-sm font-bold">المديرية<select className="w-full border rounded-lg p-2" value={district} onChange={e=>setDistrict(e.target.value)}><option value="">جميع المديريات المتاحة</option>{districts.map(([id,name])=><option key={id} value={id}>{name}</option>)}</select></label><label className="block text-sm font-bold">بحث عن مدرسة<input className="w-full border rounded-lg p-2" value={search} onChange={e=>setSearch(e.target.value)}/></label></div>
 <p className="text-sm">{fmt(visible.length)} مدرسة نشطة مطابقة</p><div className="grid grid-cols-2 md:grid-cols-3 gap-2">{metrics.map(([key,label])=><div key={key} className="border rounded-xl p-3 bg-slate-50"><p className="text-xs text-slate-600">{label}</p><p className="text-xl font-extrabold text-[#0B2D5B]">{fmt(sum(key))}</p></div>)}</div>
 <div className="overflow-x-auto"><table className="w-full text-sm text-right"><thead className="bg-[#0B2D5B] text-white"><tr>{['المدرسة','المديرية','الطلاب','الحصص','الواجبات المصححة','نتائج منشورة','نسبة الدرجات المجمعة'].map(t=><th key={t} className="p-3">{t}</th>)}</tr></thead><tbody>{visible.map(s=><tr key={s.id} className="border-b"><td className="p-3 font-bold">{s.name_ar}</td><td className="p-3">{s.district_name}</td><td className="p-3">{fmt(s.enrolled_students)}</td><td className="p-3">{fmt(s.ended_lessons)}</td><td className="p-3">{fmt(s.homework_graded)}</td><td className="p-3">{fmt(s.published_results)}</td><td className="p-3">{rate(s)}</td></tr>)}</tbody></table></div>
 {!visible.length&&<p>لا توجد مدارس مطابقة.</p>}
 <p className="text-xs leading-relaxed text-slate-600">الطلاب هم أصحاب القيد النشط الحالي وليس المتصلين الآن. سجلات حاضر لا تمثل نسبة حضور جميع الطلاب، ولا تثبت مدة المشاهدة. نسبة الدرجات هي مجموع الدرجات المنشورة الصالحة مقسوماً على مجموع درجاتها العظمى؛ تُخفى عند أقل من خمس نتائج، وليست نسبة النجاح أو ترتيب المدارس. تختلف المواد والاختبارات بين المدارس، فلا تستخدم هذه النسبة وحدها للحكم على الجودة. الإحصاءات خاصة بالمدارس النشطة والمقررات الحالية.</p></>}</section>;
}
