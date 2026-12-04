'use client';
import {useEffect,useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';
import HomeworkEvidence from '@/components/HomeworkEvidence';
type Homework={id:string;title:string;instructions:string;max_score:number;due_at:string;course_title:string;section_name:string;submission_id?:string;answer?:string;score?:number|null;feedback?:string;image_count:number;grade_revision:number|null};
type Course={id:string;title_ar:string;section_name:string};
type Submission={id:string;student_name:string;answer:string;score:number|null;feedback:string|null;image_count:number;grade_revision:number};
type HomeworkStatus='open'|'submitted'|'graded'|'overdue';
const statusLabel:Record<HomeworkStatus,string>={open:'متاح للتسليم',submitted:'بانتظار التصحيح',graded:'تم التصحيح',overdue:'انتهى الموعد دون تسليم'};
function homeworkStatus(h:Homework,now:number):HomeworkStatus{
 if(h.submission_id)return h.score==null?'submitted':'graded';
 return new Date(h.due_at).getTime()<=now?'overdue':'open';
}
const field='w-full border rounded-xl p-3 bg-white text-sm';
function validScore(value:string|undefined,max:number){
 return value!==undefined&&value.trim()!==''&&Number.isInteger(Number(value))&&Number(value)>=0&&Number(value)<=max;
}
export default function SchoolHomework({teacher=false}:{teacher?:boolean}){
 const [items,setItems]=useState<Homework[]|null>(null),[courses,setCourses]=useState<Course[]>([]),[course,setCourse]=useState(''),[title,setTitle]=useState(''),[instructions,setInstructions]=useState(''),[maxScore,setMaxScore]=useState(10),[due,setDue]=useState('');
 const [open,setOpen]=useState(''),[answers,setAnswers]=useState<Record<string,string>>({}),[submissions,setSubmissions]=useState<Submission[]>([]),[grades,setGrades]=useState<Record<string,string>>({}),[feedback,setFeedback]=useState<Record<string,string>>({}),[busy,setBusy]=useState(false),[error,setError]=useState(''),[notice,setNotice]=useState('');
 const [homeworkFilter,setHomeworkFilter]=useState<'all'|HomeworkStatus>('all');
 const [submissionFilter,setSubmissionFilter]=useState<'all'|'graded'|'pending'>('all');
 const [now,setNow]=useState(()=>Date.now());
 useEffect(()=>{const timer=setInterval(()=>setNow(Date.now()),30000);return()=>clearInterval(timer);},[]);
 const visibleItems=(items||[]).filter(h=>teacher||homeworkFilter==='all'||homeworkStatus(h,now)===homeworkFilter);
 const visibleSubmissions=submissions.filter(s=>submissionFilter==='all'||(submissionFilter==='graded'?s.score!==null:s.score===null));
 const [photos,setPhotos]=useState<Record<string,File[]>>({}),[revising,setRevising]=useState(''),[reasons,setReasons]=useState<Record<string,string>>({});
 const actionLock=useRef(false),submissionRequest=useRef(0),listRequest=useRef(0),refreshLock=useRef(false);
 const [loadingSubmissions,setLoadingSubmissions]=useState(false),[loadingList,setLoadingList]=useState(true),[submissionError,setSubmissionError]=useState('');
 function addPhotos(id:string,files:FileList|null){
   if(actionLock.current)return;
   const next=[...(photos[id]||[]),...Array.from(files||[])];
   if(next.length>3||next.some(f=>f.size>1572864||!['image/jpeg','image/png'].includes(f.type))){setError('اختر حتى ثلاث صور JPEG أو PNG؛ الحد لكل صورة 1.5 ميجابايت');return;}
   setError('');setPhotos(p=>({...p,[id]:next}));
 }
 async function submitAnswer(id:string){
   if(actionLock.current||refreshLock.current)return;
   const files=photos[id]||[];
   if(!files.length&&!answers[id]?.trim()){setError('أدخل إجابة أو أرفق صورة');return;}
   if(!files.length){await send('/'+id+'/submit',{answer:answers[id]||''});return;}
   const form=new FormData();form.append('answer',answers[id]||'');files.forEach(f=>form.append('images',f));
   await send('/'+id+'/submit-images',form,()=>setPhotos(p=>({...p,[id]:[]})));
 }
 function closeSubmissions(){
  submissionRequest.current++;setOpen('');setSubmissions([]);setLoadingSubmissions(false);setSubmissionError('');setRevising('');setGrades({});setFeedback({});setReasons({});
 }
 async function refresh(){
  const request=++listRequest.current;
  refreshLock.current=true;setLoadingList(true);setItems(null);setCourses([]);
  closeSubmissions();
  try{
   const [data,available]=await Promise.all([apiFetch<Homework[]>('/homework',{cache:'no-store'}),teacher?apiFetch<Course[]>('/homework/courses',{cache:'no-store'}):Promise.resolve([])]);
   if(request!==listRequest.current)return false;
   setItems(data);setCourses(available);setCourse(prev=>available.some(c=>c.id===prev)?prev:'');
   return true;
  }catch(e){if(request===listRequest.current){setItems(null);setCourses([]);setError(e instanceof Error?e.message:'تعذر تحميل الواجبات');}return false;}
  finally{if(request===listRequest.current){refreshLock.current=false;setLoadingList(false);}}
 }
 useEffect(()=>{void refresh();return()=>{listRequest.current++;submissionRequest.current++;refreshLock.current=false;};},[teacher]);
 async function loadSubmissions(id:string){
  const request=++submissionRequest.current;
  setOpen(id);setSubmissionFilter('all');setSubmissions([]);setSubmissionError('');setLoadingSubmissions(true);setRevising('');setGrades({});setFeedback({});setReasons({});
  try{const data=await apiFetch<Submission[]>('/homework/'+id+'/submissions',{cache:'no-store'});if(request===submissionRequest.current)setSubmissions(data);}
  catch(e){if(request===submissionRequest.current)setSubmissionError(e instanceof Error?e.message:'تعذر تحميل الإجابات');}
  finally{if(request===submissionRequest.current)setLoadingSubmissions(false);}
 }
 async function send(path:string,body:object,after?:()=>void){
  if(actionLock.current||refreshLock.current)return;
  actionLock.current=true;setBusy(true);setError('');setNotice('');
  const opened=open;
  try{
   const r=await apiFetch<{message_ar:string}>('/homework'+path,{method:'POST',body:body instanceof FormData?body:JSON.stringify(body)});
   setNotice(r.message_ar);after?.();
   const refreshed=await refresh();
   if(refreshed&&teacher&&opened)await loadSubmissions(opened);
  }catch(e){setError(e instanceof Error?e.message:'تعذر حفظ العملية');}
  finally{actionLock.current=false;setBusy(false);}
 }
 return <section className="teds-panel p-5 space-y-4" id="homework">
 <div className="flex flex-wrap justify-between gap-2"><div><h3 className="text-2xl font-extrabold text-[#0B2D5B]">الواجبات المنزلية</h3><p className="text-sm text-slate-600">{teacher?'أنشئ واجباً نصياً لطلاب المقرر وصحح الإجابات':'أجب عن واجبات معلمك وتابع درجاتك وملاحظاته'}</p></div><button className="teds-primary-button" disabled={busy||loadingList} onClick={()=>{if(!actionLock.current&&!refreshLock.current){setError('');void refresh();}}}>تحديث</button></div>
 {error&&<p role="alert" className="bg-red-50 text-red-800 p-3 rounded-lg">{error}</p>}{notice&&<p role="status" className="bg-emerald-50 text-emerald-800 p-3 rounded-lg">{notice}</p>}
 {teacher&&<form className="bg-slate-50 border rounded-xl p-4 space-y-3" onSubmit={e=>{e.preventDefault();if(due)void send('',{courseId:course,title,instructions,maxScore,dueAt:due+':00+03:00'},()=>{setTitle('');setInstructions('');});}}>
 <h4 className="font-bold text-[#0B2D5B]">واجب جديد</h4><label className="block text-sm font-bold">المقرر والشعبة<select className={field} required value={course} onChange={e=>setCourse(e.target.value)}><option value="">اختر المقرر</option>{courses.map(c=><option key={c.id} value={c.id}>{c.title_ar} — {c.section_name}</option>)}</select></label>
 <label className="block text-sm font-bold">عنوان الواجب<input className={field} required maxLength={200} value={title} onChange={e=>setTitle(e.target.value)}/></label>
 <label className="block text-sm font-bold">الأسئلة والتعليمات<textarea className={field} required maxLength={4000} rows={4} value={instructions} onChange={e=>setInstructions(e.target.value)}/></label>
 <div className="grid sm:grid-cols-2 gap-3"><label className="text-sm font-bold">الدرجة القصوى<input className={field} type="number" required min={1} max={100} value={maxScore} onChange={e=>setMaxScore(Number(e.target.value))}/></label><label className="text-sm font-bold">آخر موعد (توقيت اليمن)<input className={field} type="datetime-local" required value={due} onChange={e=>setDue(e.target.value)}/></label></div><button className="teds-primary-button" disabled={busy||loadingList||!course}>نشر الواجب للشعبة</button></form>}
 {loadingList&&<p role="status">جارٍ تحميل الواجبات...</p>}{items?.length===0&&<p>لا توجد واجبات حالياً.</p>}
 {!teacher&&items&&items.length>0&&<div className="grid grid-cols-2 lg:grid-cols-5 gap-2" aria-label="تصفية الواجبات">{(['all','open','submitted','graded','overdue'] as const).map(key=><button key={key} type="button" aria-pressed={homeworkFilter===key} onClick={()=>setHomeworkFilter(key)} className={'rounded-xl border p-3 text-sm font-bold text-right '+(homeworkFilter===key?'bg-[#0B2D5B] text-white':'bg-white text-[#0B2D5B]')}><span className="block text-xl">{key==='all'?items.length:items.filter(h=>homeworkStatus(h,now)===key).length}</span>{key==='all'?'كل الواجبات':statusLabel[key]}</button>)}</div>}
 {!teacher&&items&&items.length>0&&visibleItems.length===0&&<p className="text-sm text-slate-600">لا توجد واجبات بهذه الحالة.</p>}
 {visibleItems.map(h=><article key={h.id} className="border rounded-xl p-4 space-y-3"><div className="flex flex-wrap justify-between gap-2"><h4 className="font-extrabold text-[#0B2D5B]">{h.title}</h4><span className="text-sm">{h.max_score} درجة{!teacher&&' • '+statusLabel[homeworkStatus(h,now)]}</span></div><p className="text-xs text-slate-600">{h.course_title} • {h.section_name} • التسليم قبل {new Date(h.due_at).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})}</p><p className="whitespace-pre-wrap break-words text-sm">{h.instructions}</p>
 {teacher?<><button className="teds-primary-button" disabled={busy} onClick={()=>{if(actionLock.current||refreshLock.current)return;if(open===h.id)closeSubmissions();else void loadSubmissions(h.id);}}>{open===h.id?'إغلاق الإجابات':'عرض إجابات الطلاب وتصحيحها'}</button>{open===h.id&&<div className="space-y-2">{loadingSubmissions&&<p role="status">جارٍ تحميل إجابات هذا الواجب...</p>}{submissionError&&<p role="alert" className="text-red-800">{submissionError}</p>}{!loadingSubmissions&&!submissionError&&submissions.length>0&&<label className="block text-sm font-bold">تصفية الإجابات<select className={field} value={submissionFilter} onChange={e=>setSubmissionFilter(e.target.value as 'all'|'graded'|'pending')}><option value="all">الكل ({submissions.length})</option><option value="pending">بانتظار التصحيح ({submissions.filter(s=>s.score===null).length})</option><option value="graded">تم التصحيح ({submissions.filter(s=>s.score!==null).length})</option></select></label>}{visibleSubmissions.map(s=><div key={s.id} className="bg-slate-50 border p-3 rounded-lg space-y-2"><strong>{s.student_name}</strong><p className="whitespace-pre-wrap break-words text-sm">{s.answer}</p><HomeworkEvidence key={s.id+':'+s.grade_revision} homeworkId={h.id} submissionId={s.id} count={s.image_count} revision={s.grade_revision}/>
 {s.score!==null?<div className="space-y-2"><p>الدرجة: {s.score} / {h.max_score} — {s.feedback}</p><button type="button" className="underline font-bold text-[#0B2D5B]" disabled={busy} onClick={()=>{setRevising(revising===s.id?'':s.id);setGrades(v=>({...v,[s.id]:String(s.score)}));setFeedback(v=>({...v,[s.id]:s.feedback||''}));setReasons(v=>({...v,[s.id]:''}));}}> {revising===s.id?'إلغاء التعديل':'تعديل الدرجة المعتمدة'}</button>
 {revising===s.id&&<form className="space-y-2" onSubmit={e=>{e.preventDefault();if(!actionLock.current&&validScore(grades[s.id],h.max_score)&&reasons[s.id]?.trim()&&window.confirm('حفظ الدرجة الجديدة وتسجيل سبب التعديل؟'))void send('/'+h.id+'/submissions/'+s.id+'/revise',{score:Number(grades[s.id]),feedback:feedback[s.id]||'',reason:reasons[s.id],expectedRevision:s.grade_revision},()=>setRevising(''));}}><label className="block text-sm">الدرجة الجديدة<input className={field} required type="number" min={0} max={h.max_score} value={grades[s.id]??''} onChange={e=>setGrades(v=>({...v,[s.id]:e.target.value}))}/></label><label className="block text-sm">الملاحظات<textarea className={field} maxLength={2000} value={feedback[s.id]||''} onChange={e=>setFeedback(v=>({...v,[s.id]:e.target.value}))}/></label><label className="block text-sm">سبب التعديل (إلزامي)<textarea className={field} required maxLength={1000} value={reasons[s.id]||''} onChange={e=>setReasons(v=>({...v,[s.id]:e.target.value}))}/></label><button disabled={busy||!validScore(grades[s.id],h.max_score)||!reasons[s.id]?.trim()} className="teds-primary-button">حفظ التعديل</button></form>}</div>:<form onSubmit={e=>{e.preventDefault();if(!validScore(grades[s.id],h.max_score))return;void send('/'+h.id+'/submissions/'+s.id+'/grade',{score:Number(grades[s.id]),feedback:feedback[s.id]||''});}} className="space-y-2"><label className="block text-sm">الدرجة<input className={field} type="number" required min={0} max={h.max_score} value={grades[s.id]??''} onChange={e=>setGrades(v=>({...v,[s.id]:e.target.value}))}/></label><label className="block text-sm">ملاحظات المعلم<textarea className={field} maxLength={2000} value={feedback[s.id]||''} onChange={e=>setFeedback(v=>({...v,[s.id]:e.target.value}))}/></label><button disabled={busy||!validScore(grades[s.id],h.max_score)} className="teds-primary-button">حفظ الدرجة</button></form>}</div>)}{!loadingSubmissions&&!submissionError&&!visibleSubmissions.length&&<p className="text-sm">لا توجد إجابات مطابقة.</p>}</div>}</>:h.submission_id?<div className="bg-slate-50 p-3 rounded-lg"><p className="font-bold">{h.score==null?'تم التسليم — بانتظار التصحيح':'الدرجة: '+h.score+' / '+h.max_score}</p><p className="text-sm whitespace-pre-wrap">{h.answer}</p>{h.feedback&&<p className="text-sm">ملاحظات المعلم: {h.feedback}</p>}<HomeworkEvidence key={h.submission_id+':'+h.grade_revision} homeworkId={h.id} submissionId={h.submission_id} count={h.image_count} revision={h.grade_revision||0}/></div>:new Date(h.due_at).getTime()<=now?<p className="text-sm text-slate-600">انتهى موعد التسليم</p>:<form onSubmit={e=>{e.preventDefault();if(!actionLock.current&&!refreshLock.current&&window.confirm('تسليم الإجابة النهائية؟ لا يمكن تعديلها بعد التسليم.'))void submitAnswer(h.id);}} className="space-y-2"><label className="block font-bold text-sm">إجابتك (يمكن الاكتفاء بالصور)<textarea className={field} rows={4} disabled={busy} maxLength={8000} value={answers[h.id]||''} onChange={e=>setAnswers(v=>({...v,[h.id]:e.target.value}))}/></label><label className="block text-sm font-bold">تصوير صفحة الدفتر<input type="file" disabled={busy} accept="image/jpeg,image/png" capture="environment" className={field} onChange={e=>{addPhotos(h.id,e.target.files);e.target.value='';}}/></label><label className="block text-sm font-bold">اختيار صور من الهاتف<input type="file" disabled={busy} accept="image/jpeg,image/png" multiple className={field} onChange={e=>{addPhotos(h.id,e.target.files);e.target.value='';}}/></label>
 {(photos[h.id]||[]).map((f,i)=><div key={i} className="flex justify-between gap-2 text-sm"><span className="break-all">صفحة {i+1}: {f.name}</span><button type="button" disabled={busy} className="underline" onClick={()=>setPhotos(v=>({...v,[h.id]:(v[h.id]||[]).filter((_,j)=>i!==j)}))}>إزالة</button></div>)}<p className="text-xs text-slate-600">حتى ثلاث صور؛ 1.5 ميجابايت لكل صورة. تأكد من وضوح الكتابة.</p><button className="teds-primary-button" disabled={busy||(!answers[h.id]?.trim()&&!photos[h.id]?.length)}>تسليم الواجب</button></form>}
 </article>)}
 <p className="text-xs text-slate-500">الواجبات النصية والمصورة مستقلة عن الاختبارات الرسمية. التصحيح يدوي، وتعديل الدرجة موثق.</p>
 </section>;
}
