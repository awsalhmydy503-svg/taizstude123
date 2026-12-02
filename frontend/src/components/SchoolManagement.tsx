'use client';
import {useEffect,useState} from 'react';
import {apiFetch} from '@/lib/api';
type Management={
 school:{name_ar:string;ministry_code:string;district_name:string;education_stage:string};
 years:{id:string;name_ar:string}[];
 grades:{id:string;code:string;name_ar:string}[];
 sections:{id:string;grade_id:string;grade_name:string;section_name:string}[];
 subjects:{id:string;grade_id:string;name_ar:string}[];
 teachers:{id:string;full_name_ar:string;employee_number:string;specialization:string;account_status:string}[];
 students:{id:string;full_name_ar:string;student_number:string;grade_name:string|null;section_name:string|null;enrollment_status:string}[];
 courses:{id:string;title_ar:string;section_name:string;grade_name:string;teacher_names:string}[];
};
const input='w-full border rounded-xl p-3 bg-white text-sm';
const labels:Record<string,string>={active:'نشط',pending:'قيد المراجعة',transferred:'منقول',graduated:'متخرج',withdrawn:'منسحب',disabled:'معطل',locked:'مقفل',pending_verification:'بانتظار التحقق'};
export default function SchoolManagement(){
 const [data,setData]=useState<Management|null>(null);
 const [tab,setTab]=useState('courses');
 const [section,setSection]=useState('');
 const [subject,setSubject]=useState('');
 const [course,setCourse]=useState('');
 const [teacher,setTeacher]=useState('');
 const [search,setSearch]=useState('');
 const [busy,setBusy]=useState(false);
 const [error,setError]=useState('');
 const [notice,setNotice]=useState('');
 async function refresh(){setError('');try{setData(await apiFetch<Management>('/schools/me/management'));}catch(e){setData(null);setError(e instanceof Error?e.message:'تعذر تحميل إدارة المدرسة');}}
 useEffect(()=>{void refresh();},[]);
 async function submit(e:React.FormEvent,path:string,body:object){e.preventDefault();if(busy)return;setBusy(true);setNotice('');setError('');try{const r=await apiFetch<{message_ar:string}>('/schools/me/management/'+path,{method:'POST',body:JSON.stringify(body)});setNotice(r.message_ar);await refresh();}catch(e){setError(e instanceof Error?e.message:'تعذر الحفظ');}finally{setBusy(false);}}
 const selected=data?.sections.find(s=>s.id===section);
 const match=(s:string)=>s.includes(search.trim());
 return <section className="teds-panel p-6 space-y-5" id="school-management">
 <div className="flex justify-between flex-wrap gap-3"><div><h3 className="text-2xl font-extrabold text-[#0B2D5B]">الإدارة الأكاديمية للمدرسة</h3><p className="text-sm text-slate-600">{data?.school.name_ar||'المدرسة المرتبطة بالحساب'} • {data?.years.map(y=>y.name_ar).join('، ')||'العام الدراسي غير متاح'}</p></div><button onClick={refresh} disabled={busy} className="teds-primary-button">تحديث</button></div>
 {error&&<p role="alert" className="bg-red-50 text-red-800 p-3 rounded-xl">{error}</p>}{notice&&<p role="status" className="bg-emerald-50 text-emerald-800 p-3 rounded-xl">{notice}</p>}
 {data&&<>
 <div className="grid grid-cols-2 md:grid-cols-4 gap-3">{([['الشعب الحالية',data.sections.length],['المقررات الحالية',data.courses.length],['سجلات المعلمين',data.teachers.length],['سجلات الطلاب',data.students.length]] as [string,number][]).map(([l,n])=><div key={l} className="bg-slate-50 border rounded-xl p-4"><p className="text-sm">{l}</p><p className="text-2xl text-[#0B2D5B] font-extrabold">{n}</p></div>)}</div>
 <nav className="flex flex-wrap gap-2">{[['courses','المقررات وإسناد التدريس'],['teachers','سجل المعلمين'],['students','سجل الطلاب']].map(([v,l])=><button key={v} onClick={()=>{setTab(v);setSearch('');}} className={'rounded-xl px-4 py-2 border font-bold text-sm '+(tab===v?'bg-[#0B2D5B] text-white':'bg-white text-[#0B2D5B]')}>{l}</button>)}</nav>
 {tab==='courses'&&<div className="grid md:grid-cols-2 gap-3">
 <form onSubmit={e=>submit(e,'courses',{sectionId:section,subjectId:subject})} className="border rounded-xl p-4 space-y-3"><h4 className="font-bold">إنشاء مقرر من المنهج المعتمد</h4><select className={input} required value={section} onChange={e=>{setSection(e.target.value);setSubject('');}} aria-label="الشعبة"><option value="">اختر الشعبة</option>{data.sections.map(s=><option key={s.id} value={s.id}>{s.grade_name} — {s.section_name}</option>)}</select><select className={input} required value={subject} onChange={e=>setSubject(e.target.value)} aria-label="المادة"><option value="">اختر المادة</option>{data.subjects.filter(s=>s.grade_id===selected?.grade_id).map(s=><option key={s.id} value={s.id}>{s.name_ar}</option>)}</select><button disabled={busy||!section||!subject} className="teds-primary-button">إنشاء المقرر</button></form>
 <form onSubmit={e=>submit(e,'assignments',{courseId:course,teacherId:teacher})} className="border rounded-xl p-4 space-y-3"><h4 className="font-bold">إسناد مقرر إلى معلم</h4><select className={input} required value={course} onChange={e=>setCourse(e.target.value)} aria-label="المقرر"><option value="">اختر المقرر</option>{data.courses.map(c=><option key={c.id} value={c.id}>{c.title_ar} — {c.grade_name} — {c.section_name}</option>)}</select><select className={input} required value={teacher} onChange={e=>setTeacher(e.target.value)} aria-label="المعلم"><option value="">اختر المعلم</option>{data.teachers.filter(t=>t.account_status==='active').map(t=><option key={t.id} value={t.id}>{t.full_name_ar}</option>)}</select><button disabled={busy||!course||!teacher} className="teds-primary-button">حفظ الإسناد</button></form>
 </div>}
 <input className={input} value={search} onChange={e=>setSearch(e.target.value)} placeholder="البحث في السجل الحالي" aria-label="البحث"/>
 <div className="overflow-x-auto"><table className="w-full text-right text-sm"><thead className="bg-[#0B2D5B] text-white"><tr>{(tab==='teachers'?['المعلم','الرقم الوظيفي','التخصص','الحالة']:tab==='students'?['الطالب','الرقم المدرسي','الصف والشعبة','حالة القيد']:['المقرر','الصف','الشعبة','المعلمون']).map(l=><th className="p-3" key={l}>{l}</th>)}</tr></thead><tbody>
 {tab==='teachers'?data.teachers.filter(t=>match(t.full_name_ar+' '+t.employee_number)).map(t=><tr key={t.id} className="border-b"><td className="p-3">{t.full_name_ar}</td><td className="p-3">{t.employee_number}</td><td className="p-3">{t.specialization}</td><td className="p-3">{labels[t.account_status]||t.account_status}</td></tr>):tab==='students'?data.students.filter(s=>match(s.full_name_ar+' '+s.student_number)).map(s=><tr key={s.id} className="border-b"><td className="p-3">{s.full_name_ar}</td><td className="p-3">{s.student_number}</td><td className="p-3">{s.grade_name||'—'} / {s.section_name||'—'}</td><td className="p-3">{labels[s.enrollment_status]||s.enrollment_status}</td></tr>):data.courses.filter(c=>match(c.title_ar+' '+c.grade_name+' '+c.teacher_names)).map(c=><tr key={c.id} className="border-b"><td className="p-3">{c.title_ar}</td><td className="p-3">{c.grade_name}</td><td className="p-3">{c.section_name}</td><td className="p-3">{c.teacher_names}</td></tr>)}
 </tbody></table></div><p className="text-xs text-slate-500">سجلات الطلاب والمعلمين المعروضة هي السجلات الموجودة فعلياً، ولا تنشئ هذه الشاشة حسابات جديدة تلقائياً.</p>
 </>}
 </section>;
}
