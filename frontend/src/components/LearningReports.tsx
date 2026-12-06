'use client';
import {useEffect,useMemo,useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';
import {downloadReport,printReport,type Cell} from '@/lib/reportExport';
type Row={id:string;name_ar:string;district_id:string;district_name:string;enrolled_students:number;ended_lessons:number;present_records:number;attendance_records:number;late_records:number;absent_records:number;excused_records:number;homework_count:number;homework_submitted:number;homework_graded:number;practice_attempts:number;published_results:number;marks_earned:number|null;marks_possible:number|null};
type Data={academic_year:{code:string;name_ar:string};schools:Row[];scope:string;generated_at:string;attendance_period:string};
const periods:Record<string,string>={all:"العام الدراسي",day:"اليوم",week:"الأسبوع (السبت–الجمعة)",month:"الشهر"};
const metrics:[keyof Row,string][]=[['enrolled_students','طلاب بقيد نشط'],['ended_lessons','حصص منتهية'],['present_records','سجلات حاضر'],['late_records','سجلات متأخر'],['absent_records','سجلات غائب'],['excused_records','سجلات معذور'],['attendance_records','إجمالي سجلات الحضور'],['homework_count','واجبات منشورة'],['homework_submitted','واجبات مسلّمة'],['homework_graded','واجبات مصححة'],['practice_attempts','محاولات تدريب'],['published_results','نتائج اختبارات منشورة']];
const fmt=(v:number)=>Number(v).toLocaleString('ar-YE');
const note='الطلاب هم أصحاب القيد النشط الحالي وليس المتصلين الآن. سجلات الحضور تخص الحصص المنتهية، ولا تعني أن غير المسجل غائب أو تثبت مدة المشاهدة. التصفية الزمنية تخص سجلات الحضور فقط. نسبة الدرجات هي مجموع الدرجات المنشورة الصالحة مقسوماً على مجموع درجاتها العظمى؛ تُخفى عند أقل من خمسة طلاب مختلفين لهم نتائج صالحة، وليست نسبة النجاح أو ترتيب المدارس. تختلف المواد والاختبارات بين المدارس، فلا تستخدم هذه النسبة وحدها للحكم على الجودة. الإحصاءات خاصة بالمدارس النشطة والمقررات الحالية.';
const headings=['المدرسة','المديرية',...metrics.map(([,label])=>label),'نسبة الدرجات المجمعة (%)'];
const numericRate=(r:Row)=>{
 if(r.marks_earned===null||r.marks_possible===null)return null;
 const earned=Number(r.marks_earned),possible=Number(r.marks_possible);
 return Number.isFinite(earned)&&Number.isFinite(possible)&&possible>0&&earned>=0&&earned<=possible?Math.round(earned/possible*1000)/10:null;
};
const scopeLabel:Record<string,string>={governorate_admin:'الإدارة المركزية',central_ops:'إدارة المنصة',district_director:'إدارة المديرية',supervisor:'الإشراف التربوي',school_principal:'إدارة المدرسة'};
const chartMetrics:[keyof Row,string][]=[['enrolled_students','الطلاب المقيدون'],['ended_lessons','الحصص المنتهية'],['homework_graded','الواجبات المصححة'],['practice_attempts','محاولات التدريب']];
function filterSchools(rows:Row[],district:string,search:string){
 const normalize=(s:string)=>s.normalize('NFKC').replace(/[\u064B-\u065F\u0670\u0640]/g,'').replace(/[أإآٱ]/g,'ا').replace(/ى/g,'ي').trim().replace(/\s+/g,' ');
 const query=normalize(search);
 return rows.filter(r=>(!district||r.district_id===district)&&(!query||normalize(r.name_ar).includes(query)));
}
export default function LearningReports(){
 const [data,setData]=useState<Data|null>(null),[district,setDistrict]=useState(''),[search,setSearch]=useState(''),[error,setError]=useState(''),[loading,setLoading]=useState(true),[metric,setMetric]=useState<keyof Row>('enrolled_students'),[exportError,setExportError]=useState('');
 const [period,setPeriod]=useState('all');
 const loadLock=useRef(false),version=useRef(0);
 async function load(selectedPeriod='all'){
  const current=++version.current;
  loadLock.current=true;setLoading(true);setError('');setExportError('');setData(null);
  try{
   const result=await apiFetch<Data>('/learning-reports/schools?attendancePeriod='+encodeURIComponent(selectedPeriod),{cache:'no-store'});
   if(current===version.current){if(result.attendance_period!==selectedPeriod)throw new Error('نسخة الخادم لا تدعم الفترة المحددة؛ يلزم تحديث الخادم');setData(result);}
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
 const exportRows=():Cell[][]=>visible.map(s=>[s.name_ar,s.district_name,...metrics.map(([k])=>Number(s[k]||0)),numericRate(s)]);
 const metadata=()=>['العام الدراسي: '+data?.academic_year.name_ar,'النطاق: '+(scopeLabel[data?.scope||'']||'النطاق المخول'),'فترة سجلات الحضور: '+periods[data!.attendance_period]+' (توقيت اليمن)','التصفية: '+(districts.find(([id])=>id===district)?.[1]||(district?'المديرية المحددة غير متاحة':'جميع المديريات المتاحة'))+'؛ بحث: '+(search.trim()||'بدون'),'عدد المدارس المطابقة: '+visible.length,'وقت إعداد البيانات: '+new Date(data!.generated_at).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})];
 const summary=():Cell[][]=>metrics.map(([key,label])=>[label,sum(key)]);
 function exportCsv(){if(!data||loading||loadLock.current||missingDistrict||!visible.length)return;setExportError('');try{downloadReport([['مكتب التربية والتعليم بمحافظة تعز'],['تقرير مؤشرات التعليم والتحصيل'],...metadata().map(v=>[v]),[],['المؤشر','القيمة'],...summary(),[],headings,...exportRows(),[],[note]],'taiz-learning-report-'+data.academic_year.code.replace(/[^a-zA-Z0-9_-]/g,'_')+'.csv');}catch(e){setExportError(e instanceof Error?e.message:'تعذر التصدير');}}
 function print(){if(!data||loading||loadLock.current||missingDistrict||!visible.length)return;setExportError('');try{printReport('تقرير مؤشرات التعليم والتحصيل',metadata(),headings,exportRows(),summary(),note);}catch(e){setExportError(e instanceof Error?e.message:'تعذر فتح التقرير');}}
 return <section id="learning-reports" className="teds-panel teds-report-dashboard p-5 space-y-4">
 <div className="flex flex-wrap justify-between gap-2"><div><h3 className="text-2xl font-extrabold text-[#0B2D5B]">لوحة مؤشرات التعليم والتحصيل</h3><p className="text-sm text-slate-600">سجلات العام الدراسي الحالي {data?.academic_year.name_ar||''} — حسب نطاق الصلاحية</p></div><button className="teds-primary-button" disabled={loading} onClick={()=>{if(!loadLock.current)void load(period);}}>تحديث البيانات</button></div>
 <label className="block text-sm font-bold">فترة سجلات الحضور (توقيت اليمن)<select className="w-full border rounded-lg p-2" value={period} disabled={loading} onChange={e=>{const next=e.target.value;setPeriod(next);void load(next);}}>{Object.entries(periods).map(([key,label])=><option key={key} value={key}>{label}</option>)}</select></label>
 {error&&<p role="alert" className="bg-red-50 text-red-800 rounded-xl p-3">{error}</p>}{loading&&<p role="status">جارٍ تحميل المؤشرات...</p>}
 {data&&!loading&&<><div className="grid sm:grid-cols-2 gap-3"><label className="block text-sm font-bold">المديرية<select className="w-full border rounded-lg p-2" value={district} onChange={e=>setDistrict(e.target.value)}><option value="">جميع المديريات المتاحة</option>{missingDistrict&&<option value={district} disabled>المديرية المحددة لم تعد متاحة</option>}{districts.map(([id,name])=><option key={id} value={id}>{name}</option>)}</select></label><label className="block text-sm font-bold">بحث عن مدرسة<input className="w-full border rounded-lg p-2" value={search} onChange={e=>setSearch(e.target.value)}/></label></div>
 <div className="flex flex-wrap items-center justify-between gap-3"><p className="text-sm">{fmt(visible.length)} مدرسة نشطة مطابقة</p><div className="flex flex-wrap gap-2"><button className="teds-primary-button" disabled={missingDistrict||!visible.length} onClick={exportCsv}>تصدير CSV إلى Excel</button><button className="teds-shortcut" disabled={missingDistrict||!visible.length} onClick={print}>طباعة / حفظ PDF</button></div></div>
 {missingDistrict&&<p role="alert" className="text-sm text-amber-800">المديرية التي اخترتها لم تعد ضمن النتائج المتاحة؛ اختر نطاقاً آخر صراحةً قبل التصدير.</p>}
 {exportError&&<p role="alert" className="text-sm text-red-800">{exportError}</p>}
 <p className="text-xs text-slate-500">وقت إعداد البيانات: {new Date(data.generated_at).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})} • التصدير يقتصر على المدارس المطابقة للتصفية الحالية.</p><div className="teds-metric-grid">{metrics.map(([key,label])=><article key={key} className="teds-metric-card"><div className="teds-metric-heading"><span className="teds-metric-icon" aria-hidden="true"><svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round"><path d={key==="enrolled_students"?"M2 7l10-4 10 4-10 4-10-4ZM5 9v7c4 3 10 3 14 0V9":key==="ended_lessons"?"M3 5h18v13H3z M8 21h8 M12 18v3":key.includes("homework")?"M5 3h14v18H5z M8 8h8 M8 12h8 M8 16h5":"M4 4v16h16 M8 16v-4 M12 16V8 M16 16V5"}/></svg></span><p>{label}</p></div><strong>{fmt(sum(key))}</strong></article>)}</div>
 <section className="teds-report-chart border border-slate-200 rounded-2xl p-4 space-y-4" aria-label="مؤشرات المديريات"><div className="flex flex-wrap justify-between items-center gap-2"><div><h4 className="font-extrabold text-[#0B2D5B]">المؤشرات حسب المديرية</h4><p className="text-xs text-slate-500">أعداد فعلية مجمعة من المدارس المطابقة؛ ليست ترتيباً لجودة التعليم.</p></div><label className="text-sm">المؤشر<select className="block border rounded-lg p-2" value={metric} onChange={e=>setMetric(e.target.value as keyof Row)}>{chartMetrics.map(([k,l])=><option key={k} value={k}>{l}</option>)}</select></label></div><div className="space-y-3 max-h-[420px] overflow-y-auto">{grouped.map((g,i)=><div key={i} className="space-y-1"><div className="flex justify-between gap-3 text-sm"><span>{g.name}</span><strong>{fmt(g.value)}</strong></div><div className="h-3 rounded-full bg-slate-100 overflow-hidden" aria-hidden="true"><div className="teds-report-bar h-full rounded-full" style={{width:(g.value/max*100)+'%'}}/></div></div>)}{grouped.length===0&&<p className="text-sm text-slate-500">لا توجد بيانات مطابقة.</p>}</div></section>
 <div className="overflow-x-auto"><table className="w-full text-sm text-right"><thead className="bg-[#0B2D5B] text-white"><tr>{['المدرسة','المديرية','الطلاب','الحصص','حاضر','متأخر','غائب','معذور','الواجبات المصححة','نتائج منشورة','نسبة الدرجات المجمعة'].map(t=><th key={t} className="p-3">{t}</th>)}</tr></thead><tbody>{visible.map(s=><tr key={s.id} className="border-b"><td className="p-3 font-bold">{s.name_ar}</td><td className="p-3">{s.district_name}</td><td className="p-3">{fmt(s.enrolled_students)}</td><td className="p-3">{fmt(s.ended_lessons)}</td><td className="p-3">{fmt(s.present_records)}</td><td className="p-3">{fmt(s.late_records)}</td><td className="p-3">{fmt(s.absent_records)}</td><td className="p-3">{fmt(s.excused_records)}</td><td className="p-3">{fmt(s.homework_graded)}</td><td className="p-3">{fmt(s.published_results)}</td><td className="p-3">{rate(s)}</td></tr>)}</tbody></table></div>
 {!visible.length&&<p>لا توجد مدارس مطابقة.</p>}
 <p className="text-xs leading-relaxed text-slate-600">{note}</p></>}</section>;
}
