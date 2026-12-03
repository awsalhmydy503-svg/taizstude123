'use client';
import {useEffect,useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';
type Lesson={session_id:string;title_ar:string;grade_code:string;grade_name:string;section_name:string;subject_ar:string;teacher_name:string;scheduled_start:string;youtube_video_id:string|null;review_status:string};
const labels:Record<string,string>={pending:'قيد المراجعة',published:'معتمد للطلاب',withdrawn:'مسحوب من المنصة',not_submitted:'لم يضف التسجيل'};
function videoId(raw:string){
 const v=raw.trim();if(/^[A-Za-z0-9_-]{11}$/.test(v))return v;
 try{const u=new URL(v);if(u.protocol!=='https:')return '';const h=u.hostname.toLowerCase();const id=h==='youtu.be'?u.pathname.split('/')[1]:['www.youtube.com','youtube.com','m.youtube.com'].includes(h)?(u.pathname==='/watch'?u.searchParams.get('v'):u.pathname.split('/')[1]==='live'?u.pathname.split('/')[2]:null):null;return id&&/^[A-Za-z0-9_-]{11}$/.test(id)?id:'';}catch{return '';}
}
function reviewPayload(lesson:Lesson,decision:'published'|'withdrawn',reviewedId:string|undefined){
 const id=lesson.youtube_video_id;
 if(!id||!/^[A-Za-z0-9_-]{11}$/.test(id))return null;
 if(decision==='published'&&lesson.review_status==='pending'&&reviewedId===id)return {decision,privacyReviewed:true,expectedVideoId:id};
 if(decision==='withdrawn'&&lesson.review_status==='published')return {decision,privacyReviewed:false,expectedVideoId:id};
 return null;
}
export default function LessonVideos({mode='student'}:{mode?:'student'|'teacher'|'principal'}){
 const [items,setItems]=useState<Lesson[]>([]),[search,setSearch]=useState(''),[grade,setGrade]=useState(''),[subject,setSubject]=useState(''),[error,setError]=useState(''),[notice,setNotice]=useState(''),[busy,setBusy]=useState(false),[loading,setLoading]=useState(true),[draft,setDraft]=useState<Record<string,string>>({}),[reviewed,setReviewed]=useState<Record<string,string>>({});
 const actionLock=useRef(false),loadLock=useRef(false),version=useRef(0);
 async function refresh(){
  const current=++version.current;loadLock.current=true;setLoading(true);setError('');setItems([]);setReviewed({});
  try{const data=await apiFetch<Lesson[]>('/lesson-videos',{cache:'no-store'});if(current===version.current)setItems(data);}
  catch(e){if(current===version.current){setItems([]);setError(e instanceof Error?e.message:'تعذر تحميل التسجيلات');}}
  finally{if(current===version.current){loadLock.current=false;setLoading(false);}}
 }
 useEffect(()=>{void refresh();return()=>{version.current++;loadLock.current=false;};},[mode]);
 async function action(path:string,body:object){
  if(actionLock.current||loadLock.current)return;
  actionLock.current=true;setBusy(true);setError('');setNotice('');
  try{const res=await apiFetch<{message_ar:string}>('/lesson-videos/'+path,{method:'POST',body:JSON.stringify(body)});setNotice(res.message_ar);await refresh();}
  catch(e){await refresh();setError((e instanceof Error?e.message:'تعذر حفظ الإجراء')+' — راجع حالة التسجيل قبل إعادة المحاولة.');}
  finally{actionLock.current=false;setBusy(false);}
 }
 function decide(lesson:Lesson,decision:'published'|'withdrawn'){
  if(actionLock.current||loadLock.current||mode!=='principal')return;
  const payload=reviewPayload(lesson,decision,reviewed[lesson.session_id]);
  if(!payload)return;
  if(!window.confirm(decision==='published'?'اعتماد الفيديو الذي راجعته للطلاب؟':'إخفاء الرابط من المنصة؟ لن يحذف الفيديو من يوتيوب.'))return;
  void action(lesson.session_id+'/review',payload);
 }
 const visible=items.filter(l=>(!grade||grade===l.grade_code)&&(!subject||subject===l.subject_ar)&&(!search||(l.title_ar+' '+l.subject_ar+' '+l.teacher_name).includes(search.trim())));
 const field='w-full border rounded-xl p-2.5 bg-white text-sm';
 return <section className="teds-panel p-5 md:p-7 space-y-4" id="lesson-videos">
 <div className="flex flex-wrap justify-between gap-3"><div><h3 className="text-2xl font-extrabold text-[#0B2D5B]">أرشيف الدروس المسجلة على يوتيوب</h3><p className="text-sm text-slate-600">التعليم غير المتزامن • راجع دروسك في أي وقت</p></div><button className="teds-primary-button" disabled={loading||busy} onClick={()=>{if(!actionLock.current&&!loadLock.current){setNotice('');void refresh();}}}>تحديث الأرشيف</button></div>
 {mode==='teacher'&&<div className="rounded-xl border p-4 bg-slate-50 text-sm space-y-2"><p>سجّل شرح المعلم فقط، سواء كان على السبورة العادية أو الدفتر أو عبر مشاركة الشاشة، ثم ارفع التسجيل إلى قناة المدرسة المعتمدة عبر YouTube Studio. بعد اكتمال المعالجة، أرسل الرابط للمراجعة. لا ترفع أسماء الطلاب أو أصواتهم أو صورهم دون الإجراءات النظامية اللازمة.</p><a href="https://studio.youtube.com/" target="_blank" rel="noopener noreferrer" className="underline font-bold text-[#0B2D5B]">فتح YouTube Studio لرفع التسجيل</a></div>}
 {mode==='principal'&&<p className="text-sm text-slate-600">تحقق من ملكية القناة، محتوى التسجيل، الخصوصية وإمكانية المشاهدة قبل اعتماد الرابط. الاعتماد هنا لا يغيّر إعدادات يوتيوب.</p>}
 <div className="grid sm:grid-cols-3 gap-2"><input className={field} aria-label="بحث الدروس" value={search} onChange={e=>setSearch(e.target.value)} placeholder="بحث بالدرس أو المعلم"/><select className={field} aria-label="الصف" value={grade} onChange={e=>setGrade(e.target.value)}><option value="">كل الصفوف</option>{Array.from(new Map(items.map(l=>[l.grade_code,l.grade_name]))).map(([v,n])=><option key={v} value={v}>{n}</option>)}</select><select className={field} aria-label="المادة" value={subject} onChange={e=>setSubject(e.target.value)}><option value="">كل المواد</option>{Array.from(new Set(items.map(l=>l.subject_ar))).map(v=><option key={v}>{v}</option>)}</select></div>
 {error&&<p role="alert" className="bg-red-50 text-red-800 p-3 rounded-xl">{error}</p>}{notice&&<p role="status" className="bg-emerald-50 text-emerald-800 p-3 rounded-xl">{notice}</p>}
 {loading?<p role="status">جارٍ تحميل الأرشيف...</p>:!error&&!visible.length?<p>لا توجد تسجيلات مطابقة حالياً.</p>:null}
 <div className="grid md:grid-cols-2 lg:grid-cols-3 gap-3">{visible.map(l=><article key={l.session_id} className="border rounded-xl p-4 space-y-3"><div className="rounded-lg bg-[#0B2D5B] text-white p-4 border-b-4 border-[#D4AF37]"><p className="text-xs text-blue-100">{l.grade_name} • {l.subject_ar}</p><h4 className="font-extrabold mt-2">{l.title_ar}</h4></div><p className="text-sm">{l.teacher_name} — {l.section_name}</p><p className="text-xs text-slate-600">{new Date(l.scheduled_start).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})}</p>{mode!=='student'&&<p className="text-sm font-bold">{labels[l.review_status]||l.review_status}</p>}
 {l.youtube_video_id&&/^[A-Za-z0-9_-]{11}$/.test(l.youtube_video_id)&&(mode!=='student'||l.review_status==='published')&&<a className="inline-block bg-red-700 text-white rounded-lg px-4 py-2 text-sm font-bold" href={'https://www.youtube.com/watch?v='+encodeURIComponent(l.youtube_video_id)} target="_blank" rel="noopener noreferrer">مشاهدة الدرس على يوتيوب</a>}
 {mode==='teacher'&&['not_submitted','pending','withdrawn'].includes(l.review_status)&&<form className="space-y-2" onSubmit={e=>{e.preventDefault();if(actionLock.current||loadLock.current)return;const id=videoId(draft[l.session_id]||'');if(!id){setError('أدخل رابط فيديو يوتيوب صالحاً');return;}void action(l.session_id,{videoId:id});}}><input className={field} dir="ltr" required disabled={busy||loading} aria-label="رابط فيديو يوتيوب" placeholder="https://youtu.be/..." value={draft[l.session_id]||''} onChange={e=>setDraft(d=>({...d,[l.session_id]:e.target.value}))}/><button className="teds-primary-button" disabled={busy||loading||!videoId(draft[l.session_id]||'')}>إرسال للمراجعة</button></form>}
 {mode==='principal'&&l.review_status==='pending'&&<div className="space-y-2"><label className="flex items-start gap-2 text-xs"><input type="checkbox" disabled={busy||loading||!l.youtube_video_id} checked={!!l.youtube_video_id&&reviewed[l.session_id]===l.youtube_video_id} onChange={e=>setReviewed(d=>({...d,[l.session_id]:e.target.checked?(l.youtube_video_id||''):''}))}/>راجعت القناة والمحتوى والخصوصية وحقوق النشر</label><button className="teds-primary-button" disabled={busy||loading||!reviewPayload(l,'published',reviewed[l.session_id])} onClick={()=>decide(l,'published')}>اعتماد للطلاب</button></div>}
 {mode==='principal'&&l.review_status==='published'&&<button className="text-red-800 underline text-sm" disabled={busy||loading||!reviewPayload(l,'withdrawn',undefined)} onClick={()=>decide(l,'withdrawn')}>سحب الاعتماد</button>}
 </article>)}</div></section>;
}
