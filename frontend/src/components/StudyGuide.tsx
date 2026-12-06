'use client';
import {useState} from 'react';
import {apiFetch} from '@/lib/api';
type Topic={course_id:string;course_title:string;topic:string;answered:number;correct:number};
type Review={quiz_id:string;course_id:string;course_title:string;topic:string;prompt:string;explanation:string;correct_answer:string;selected_answer:string};
type Guide={blocked:boolean;topics:Topic[];reviews:Review[];message_ar:string};
export default function StudyGuide(){
 const [guide,setGuide]=useState<Guide|null>(null),[busy,setBusy]=useState(false),[error,setError]=useState(''),[course,setCourse]=useState('');
 async function load(){if(busy)return;setBusy(true);setGuide(null);setError('');try{setGuide(await apiFetch<Guide>('/study-guide',{cache:'no-store'}));}catch(e){setError(e instanceof Error?e.message:'تعذر إعداد دليل المراجعة');}finally{setBusy(false);}}
 const topics=guide?.topics.filter(t=>!course||t.course_id===course)||[];
 const reviews=guide?.reviews.filter(r=>!course||r.course_id===course)||[];
 const courses=Array.from(new Map((guide?.topics||[]).map(t=>[t.course_id,t.course_title])));
 return <section id="study-guide" className="teds-panel p-5 space-y-4">
 <div className="flex flex-wrap gap-3 justify-between"><div><span className="portal-section-kicker">مساعد المراجعة القائم على سجلاتك</span><h3 className="text-2xl font-extrabold text-[#0B2D5B]">دليل المراجعة الشخصية</h3><p className="text-sm text-slate-600">توصيات من تدريباتك وشروحات معلميك — دون إرسال بياناتك إلى خدمة خارجية.</p></div><button disabled={busy} onClick={load} className="teds-primary-button">{busy?'جارٍ التحليل...':'إعداد خطة المراجعة'}</button></div>
 <p className="text-xs text-slate-500">إصدار أولي يعتمد على قواعد حسابية، وليس معلماً توليدياً أو محرك ذكاء اصطناعي متصلاً.</p>
 {error&&<p role="alert" className="text-red-800 bg-red-50 rounded-xl p-3">{error}</p>}
 {guide&&<><p className="text-sm">{guide.message_ar}</p>{!guide.blocked&&<>
 <label className="block text-sm font-bold">المقرر<select className="block w-full border rounded-lg p-2" value={course} onChange={e=>setCourse(e.target.value)}><option value="">جميع المقررات</option>{courses.map(([id,title])=><option key={id} value={id}>{title}</option>)}</select></label>
 <div className="teds-metric-grid" aria-label="ملخص التدريبات المطابقة"><article className="teds-metric-card"><p>موضوعات في السجل</p><strong>{topics.length}</strong></article><article className="teds-metric-card"><p>إجابات مسجلة</p><strong>{topics.reduce((n,t)=>n+Number(t.answered||0),0)}</strong></article><article className="teds-metric-card"><p>إجابات صحيحة</p><strong>{topics.reduce((n,t)=>n+Number(t.correct||0),0)}</strong></article></div>
 <div className="grid md:grid-cols-2 gap-3">{topics.map(t=>{const errors=Number(t.answered)-Number(t.correct);const percent=Math.round(Number(t.correct)*100/Math.max(1,Number(t.answered)));return <article key={t.course_id+':'+t.topic} className="border rounded-xl p-3 space-y-2"><strong className="text-[#0B2D5B]">{t.topic}</strong><p className="text-xs">{t.course_title}</p><p className="text-sm">{t.correct} إجابة صحيحة من {t.answered} إجابة تدريبية</p><div className="h-2 bg-slate-200 rounded-full overflow-hidden"><div className="h-full bg-[#087568]" style={{width:percent+'%'}}/></div><p className="text-sm">{errors>0?'راجع شرح المعلم وأعد حل أمثلة مشابهة.':'استمر في التدريب لتثبيت الفهم.'}</p>{t.answered<3&&<p className="text-xs text-slate-500">عينة محدودة؛ لا تكفي لتقييم إتقان الموضوع.</p>}</article>})}</div>
 {reviews.length>0&&<><h4 className="font-bold text-[#0B2D5B]">مراجعة الأخطاء في التدريبات المسلّمة</h4>{reviews.map((r,i)=><article key={r.quiz_id+':'+i} className="border rounded-lg p-3 text-sm space-y-1"><strong>{r.topic} — {r.prompt}</strong><p>إجابتك السابقة: {r.selected_answer}</p><p className="text-[#087568] font-bold">الإجابة الصحيحة: {r.correct_answer}</p><p>{r.explanation?'شرح المعلم: '+r.explanation:'لم يضف المعلم شرحاً لهذا السؤال؛ راجع الدرس أو اطلب توضيحاً من المعلم.'}</p></article>)}</>}
 <div className="flex flex-wrap gap-3 text-sm"><a className="underline text-[#0B2D5B]" href="#practice-learning">انتقل إلى التدريبات</a><a className="underline text-[#0B2D5B]" href="#lesson-videos">راجع الدروس المسجلة</a></div>
 <p className="text-xs text-slate-500">النتائج مبنية على الإجابات المسجلة في التدريبات المكتملة، وقد يتكرر السؤال بين التدريبات. لا تمثل درجة رسمية أو نسبة إتقان للمنهج.</p></>}</>}
 </section>;
}
