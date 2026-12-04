'use client';
import {useEffect,useMemo,useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';
import AttendanceReports from '@/components/AttendanceReports';
import {downloadReport,printReport,type Cell} from '@/lib/reportExport';
type Row={id:string;name_ar:string;district_id:string;district_name:string;enrolled_students:number;ended_lessons:number;present_records:number;attendance_records:number;homework_count:number;homework_submitted:number;homework_graded:number;practice_attempts:number;published_results:number;marks_earned:number|null;marks_possible:number|null};
type Data={academic_year:{code:string;name_ar:string};schools:Row[];scope:string;generated_at:string};
const metrics:[keyof Row,string][]=[['enrolled_students','طلاب بقيد نشط'],['ended_lessons','حصص منتهية'],['present_records','سجلات حاضر'],['attendance_records','سجلات الحضور'],['homework_count','واجبات منشورة'],['homework_submitted','واجبات مسلّمة'],['homework_graded','واجبات مصححة'],['practice_attempts','محاولات تدريب'],['published_results','نتائج اختبارات منشورة']];
const fmt=(v:number)=>Number(v).toLocaleString('ar-YE');
const note='الطلاب هم أصحاب القيد النشط الحالي وليس المتصلين الآن. سجلات حاضر لا تمثل نسبة حضور جميع الطلاب، ولا تثبت مدة المشاهدة. نسبة الدرجات هي مجموع الدرجات المنشورة الصالحة مقسوماً على مجموع درجاتها العظمى؛ تُخفى عند أقل من خمسة طلاب مختلفين لهم نتائج صالحة، وليست نسبة النجاح أو ترتيب المدارس. تختلف المواد والاختبارات بين المدارس، فلا تستخدم هذه النسبة وحدها للحكم على الجودة. الإحصاءات خاصة بالمدارس النشطة والمقررات الحالية.';
const headings=['المدرسة','المديرية',...metrics.map(([,label])=>label),'نسبة الدرجات المجمعة (%)'];
const numericRate=(r:Row)=>{
 if(r.marks_earned===null||r.marks_possible===null)return null;
 const earned=Number(r.marks_earned),possible=Number(r.marks_possible);
 return Number.isFinite(earned)&&Number.isFinite(possible)&&possible>0&&earned>=0&&earned<=possible?Math.round(earned/possible*1000)/10:null;
};
const scopeLabel:Record<string,string>={governorate_admin:'الإدارة المركزية',central_ops:'إدارة المنصة',district_director:'إدارة المديرية',supervisor:'الإشراف التربوي',school_principal:'إدارة المدرسة'};
const chartMetrics:[keyof Row,string][]=[['enrolled_students','الطلاب المقيدون'],['ended_lessons','الحصص المنتهية'],['homework_graded','الواجبات المصححة'],['practice_attempts','محاولات التدريب']];
function filterSchools(rows:Row[],district:string,search:string){
 const query=search.trim();
 return rows.filter(r=>(!district||r.district_id===district)&&(!query||r.name_ar.includes(query)));
}
export default function LearningReports(){
 const [data,setData]=useState<Data|null>(null),[district,setDistrict]=useState(''),[search,setSearch]=useState(''),[error,setError]=useState(''),[loading,setLoading]=useState(true),[metric,setMetric]=useState<keyof Row>('enrolled_students'),[exportError,setExportError]=useState('');
 const loadLock=useRef(false),version=useRef(0);
 async function load(){
  const current=++version.current;
  loadLock.current=true;setLoading(true);setError('');setExportError('');setData(null);
  try{
   const result=await apiFetch<Data>('/learning-reports/schools',{cache:'no-store'});
   if(current===version.current)setData(result);
  }catch(e){if(current===version.current){setData(null);setError(e instanceof Error?e.message:'تعذر تحميل التقارير');}}
  finally{if(current===version.current){loadLock.current=false;setLoading(false);}}
 }
 useEffect(()=>{void load();return()=>{version.current++;loadLock.current=false;};},[]);
 const visible=useMemo(()=>filterSchools(data?.schools||[],district,search),[data,district,search]);
 const districts=Array.from(new Map((data?.schools||[]).map(s=>[s.district_id,s.district_name])));
 const missingDistrict=!!district&&!districts.some(([id])=>id===district);
 const sum=(key:keyof Row)=>visible.reduce((n,r)=>n+Number(r[key]||0),0);
 function rate(r:Row){const v=numericRate(r);return v===null?'—':fmt(v)+'%';}
 const grouped=Array.from(visible.reduce((acc,r)=>{const x=acc.get(r.district_id)||{name:r.district_name,value:0};x.value+=Number(r[metric]||0);acc.set(r.district_id,x);return acc;},new Map<string,{name:string;value:number}>()).values()).sort((a,b)=>b.value-a.value);
 const max=Math.max(1,...grouped.map(g=>g.value));
 const homeworkProgress=sum('homework_submitted')>0?Math.min(100,Math.round(sum('homework_graded')/sum('homework_submitted')*100)):null;
 const exportRows=():Cell[][]=>visible.map(s=>[s.name_ar,s.district_name,...metrics.map(([k])=>Number(s[k]||0)),numericRate(s)]);
 const metadata=()=>['العام الدراسي: '+data?.academic_year.name_ar,'النطاق: '+(scopeLabel[data?.scope||'']||'النطاق المخول'),'التصفية: '+(districts.find(([id])=>id===district)?.[1]||(district?'المديرية المحددة غير متاحة':'جميع المديريات المتاحة'))+'؛ بحث: '+(search.trim()||'بدون'),'عدد المدارس المطابقة: '+visible.length,'وقت إعداد البيانات: '+new Date(data!.generated_at).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})];
 const summary=():Cell[][]=>metrics.map(([key,label])=>[label,sum(key)]);
 function exportCsv(){if(!data||loading||loadLock.current||missingDistrict||!visible.length)return;setExportError('');try{downloadReport([['مكتب التربية والتعليم بمحافظة تعز'],['تقرير مؤشرات التعليم والتحصيل'],...metadata().map(v=>[v]),[],['المؤشر','القيمة'],...summary(),[],headings,...exportRows(),[],[note]],'taiz-learning-report-'+data.academic_year.code.replace(/[^a-zA-Z0-9_-]/g,'_')+'.csv');}catch(e){setExportError(e instanceof Error?e.message:'تعذر التصدير');}}
 function print(){if(!data||loading||loadLock.current||missingDistrict||!visible.length)return;setExportError('');try{printReport('تقرير مؤشرات التعليم والتحصيل',metadata(),headings,exportRows(),summary(),note);}catch(e){setExportError(e instanceof Error?e.message:'تعذر فتح التقرير');}}
 return <div className="space-y-4"><section id="learning-reports" className="teds-panel p-5 space-y-4">
 <div className="flex flex-wrap justify-between gap-2"><div><h3 className="text-2xl font-extrabold text-[#0B2D5B]">لوحة مؤشرات التعليم والتحصيل</h3><p className="text-sm text-slate-600">سجلات العام الدراسي الحالي {data?.academic_year.name_ar||''} — حسب نطاق الصلاحية</p></div><button className="teds-primary-button" disabled={loading} onClick={()=>{if(!loadLock.current)void load();}}>تحديث البيانات</button></div>
 {error&&<p role="alert" className="bg-red-50 text-red-800 rounded-xl p-3">{error}</p>}{loading&&<p role="status">جارٍ تحميل المؤشرات...</p>}
 {data&&!loading&&<><div className="grid sm:grid-cols-2 gap-3"><label className="block text-sm font-bold">المديرية<select className="w-full border rounded-lg p-2" value={district} onChange={e=>setDistrict(e.target.value)}><option value="">جميع المديريات المتاحة</option>{missingDistrict&&<option value={district} disabled>المديرية المحددة لم تعد متاحة</option>}{districts.map(([id,name])=><option key={id} value={id}>{name}</option>)}</select></label><label className="block text-sm font-bold">بحث عن مدرسة<input className="w-full border rounded-lg p-2" value={search} onChange={e=>setSearch(e.target.value)}/></label></div>
 <div className="flex flex-wrap items-center justify-between gap-3"><p className="text-sm">{fmt(visible.length)} مدرسة نشطة مطابقة</p><div className="flex flex-wrap gap-2"><button className="teds-primary-button" disabled={missingDistrict||!visible.length} onClick={exportCsv}>تصدير CSV إلى Excel</button><button className="teds-shortcut" disabled={missingDistrict||!visible.length} onClick={print}>طباعة / حفظ PDF</button></div></div>
 {missingDistrict&&<p role="alert" className="text-sm text-amber-800">المديرية التي اخترتها لم تعد ضمن النتائج المتاحة؛ اختر نطاقاً آخر صراحةً قبل التصدير.</p>}
 {exportError&&<p role="alert" className="text-sm text-red-800">{exportError}</p>}
 <p className="text-xs text-slate-500">وقت إعداد البيانات: {new Date(data.generated_at).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})} • التصدير يقتصر على المدارس المطابقة للتصفية الحالية.</p><div className="grid grid-cols-2 md:grid-cols-3 gap-3">{metrics.map(([key,label])=><div key={key} className="teds-kpi-card"><p className="teds-kpi-label">{label}</p><p className="teds-kpi-value mt-2">{fmt(sum(key))}</p></div>)}</div>
 <div className="teds-kpi-card space-y-2"><h4 className="teds-workspace-section-title">إنجاز تصحيح الواجبات</h4><div className="flex items-center justify-between gap-3"><p className="text-sm text-slate-600">{fmt(sum('homework_graded'))} مصححة من {fmt(sum('homework_submitted'))} إجابة مسلّمة</p><strong className="teds-kpi-value">{homeworkProgress===null?'—':fmt(homeworkProgress)+'%'}</strong></div>{homeworkProgress!==null&&<progress className="w-full h-2 accent-[#168578]" aria-label="نسبة تصحيح الإجابات المسلمة" max={100} value={homeworkProgress}/>}<p className="text-xs text-slate-500">مؤشر إنجاز التصحيح للبيانات المطابقة، وليس نسبة تسليم جميع الواجبات المطلوبة.</p></div>
 <section className="border border-slate-200 rounded-2xl p-4 space-y-4" aria-label="مؤشرات المديريات"><div className="flex flex-wrap justify-between items-center gap-2"><div><h4 className="font-extrabold text-[#0B2D5B]">المؤشرات حسب المديرية</h4><p className="text-xs text-slate-500">أعداد فعلية مجمعة من المدارس المطابقة؛ ليست ترتيباً لجودة التعليم.</p></div><label className="text-sm">المؤشر<select className="block border rounded-lg p-2" value={metric} onChange={e=>setMetric(e.target.value as keyof Row)}>{chartMetrics.map(([k,l])=><option key={k} value={k}>{l}</option>)}</select></label></div><div className="space-y-3 max-h-[420px] overflow-y-auto">{grouped.map((g,i)=><div key={i} className="space-y-1"><div className="flex justify-between gap-3 text-sm"><span>{g.name}</span><strong>{fmt(g.value)}</strong></div><div className="h-3 rounded-full bg-slate-100 overflow-hidden" aria-hidden="true"><div className="h-full bg-gradient-to-l from-[#0B2D5B] to-[#16A085] rounded-full" style={{width:(g.value/max*100)+'%'}}/></div></div>)}{grouped.length===0&&<p className="text-sm text-slate-500">لا توجد بيانات مطابقة.</p>}</div></section>
 <div className="overflow-x-auto"><table className="w-full text-sm text-right"><thead className="bg-[#0B2D5B] text-white"><tr>{['المدرسة','المديرية','الطلاب','الحصص','الواجبات المصححة','نتائج منشورة','نسبة الدرجات المجمعة'].map(t=><th key={t} className="p-3">{t}</th>)}</tr></thead><tbody>{visible.map(s=><tr key={s.id} className="border-b"><td className="p-3 font-bold">{s.name_ar}</td><td className="p-3">{s.district_name}</td><td className="p-3">{fmt(s.enrolled_students)}</td><td className="p-3">{fmt(s.ended_lessons)}</td><td className="p-3">{fmt(s.homework_graded)}</td><td className="p-3">{fmt(s.published_results)}</td><td className="p-3">{rate(s)}</td></tr>)}</tbody></table></div>
 {!visible.length&&<p>لا توجد مدارس مطابقة.</p>}
 <p className="text-xs leading-relaxed text-slate-600">{note}</p></>}</section><AttendanceReports /></div>;
}
