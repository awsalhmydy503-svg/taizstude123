'use client';
import {useEffect,useState,useRef} from 'react';
import {apiFetch} from '@/lib/api';
type Interaction={id:string;kind:'hand'|'question';question:string;status:string;reply:string|null;student_name?:string;created_at:string};
const statusLabels:Record<string,string>={pending:'بانتظار المعلم',answered:'تمت الإجابة أو المعالجة',dismissed:'أغلق المعلم الطلب',cancelled:'ملغى'};
export default function LessonInteractions({sessionId,teacher=false}:{sessionId:string;teacher?:boolean}){
 const [items,setItems]=useState<Interaction[]|null>(null),[question,setQuestion]=useState(''),[replies,setReplies]=useState<Record<string,string>>({}),[busy,setBusy]=useState(false),[error,setError]=useState(''),[notice,setNotice]=useState('');
 const actionRef=useRef(false),generation=useRef(0),mounted=useRef(true);
 const endpoint='/live-sessions/'+encodeURIComponent(sessionId)+'/interactions';
 async function refresh(){
   const v=++generation.current;
   try{const data=await apiFetch<Interaction[]>(endpoint);if(mounted.current&&v===generation.current)setItems(data);}
   catch(e){if(mounted.current&&v===generation.current){setItems(null);setError(e instanceof Error?e.message:'تعذر تحديث التفاعل');}}
 }
 useEffect(()=>{
   mounted.current=true;void refresh();
   let inFlight=false;
   const timer=window.setInterval(async()=>{if(inFlight||actionRef.current)return;inFlight=true;try{await refresh();}finally{inFlight=false;}},8000);
   return()=>{mounted.current=false;generation.current++;window.clearInterval(timer);};
 },[endpoint]);
 async function send(path:string,body?:object){
   if(actionRef.current)return;
   actionRef.current=true;setBusy(true);setError('');setNotice('');
   try{const r=await apiFetch<{message_ar:string}>(endpoint+path,{method:'POST',...(body?{body:JSON.stringify(body)}:{})});if(!mounted.current)return;setNotice(r.message_ar);if(path===''&&body&&'question' in body)setQuestion('');await refresh();}
   catch(e){if(mounted.current)setError(e instanceof Error?e.message:'تعذر تنفيذ الإجراء');}
   finally{actionRef.current=false;if(mounted.current)setBusy(false);}
 }
 const pending=items?.filter(x=>x.status==='pending')||[];
 const hand=pending.find(x=>x.kind==='hand');
 return <section className="teds-panel p-4 md:p-5 space-y-3" aria-label="التفاعل التعليمي">
  <div className="flex justify-between items-center gap-2"><h3 className="text-xl font-extrabold text-[#0B2D5B]">{teacher?'طلبات الطلاب وأسئلتهم':'اسأل معلمك'}</h3><button type="button" disabled={busy} className="text-sm underline font-bold text-[#0B2D5B]" onClick={()=>{setError('');void refresh();}}>تحديث</button></div>
  <p className="text-sm text-slate-600">{teacher?'يمكنك متابعة طلبات رفع اليد والأسئلة والإجابة عنها شفهيّاً أثناء الشرح أو كتابة رد خاص.':'يمكنك رفع يدك أو إرسال سؤال نصي خاص للمعلم دون تشغيل الكاميرا أو الميكروفون.'}</p>
  {error&&<p role="alert" className="bg-red-50 text-red-800 rounded-lg p-2">{error}</p>}{notice&&<p role="status" className="bg-emerald-50 text-emerald-800 rounded-lg p-2">{notice}</p>}
  {!teacher&&<><button type="button" className="teds-primary-button" disabled={busy||!items} onClick={()=>hand?send('/'+hand.id+'/cancel'):send('',{kind:'hand',question:''})}>{hand?'خفض اليد':'رفع اليد ✋'}</button>
  <form onSubmit={e=>{e.preventDefault();if(question.trim())void send('',{kind:'question',question:question.trim()});}} className="space-y-2"><label className="block font-bold text-sm">سؤالك للمعلم<textarea className="block w-full border rounded-xl p-3 mt-1" rows={2} maxLength={500} required value={question} onChange={e=>setQuestion(e.target.value)} placeholder="اكتب سؤالك هنا دون معلومات شخصية"/></label><button className="teds-primary-button" disabled={busy||!items||!question.trim()}>إرسال السؤال</button></form></>}
  {items&&<p className="text-sm font-bold text-[#0B2D5B]">الطلبات المعلقة المعروضة: {pending.length}</p>}
  <div className="max-h-80 overflow-y-auto space-y-2">{items?.map(i=><article key={i.id} className="rounded-xl border bg-slate-50 p-3 space-y-2 text-sm"><div className="flex flex-wrap justify-between gap-2"><strong>{teacher?i.student_name+' — ':''}{i.kind==='hand'?'رفع اليد ✋':'سؤال'}</strong><span className="text-xs text-slate-600">{statusLabels[i.status]||i.status}</span></div>{i.question&&<p className="break-words whitespace-pre-wrap">{i.question}</p>}{i.reply&&<p className="bg-white border rounded-lg p-2 break-words whitespace-pre-wrap">رد المعلم: {i.reply}</p>}
  {teacher&&i.status==='pending'&&<><input aria-label="رد خاص اختياري" maxLength={500} className="w-full border rounded-lg p-2" value={replies[i.id]||''} onChange={e=>setReplies(v=>({...v,[i.id]:e.target.value}))} placeholder="رد خاص اختياري"/><div className="flex flex-wrap gap-2"><button disabled={busy} onClick={()=>send('/'+i.id+'/resolve',{decision:'answered',reply:replies[i.id]||''})} className="teds-primary-button">تمت المعالجة</button><button disabled={busy} onClick={()=>send('/'+i.id+'/resolve',{decision:'dismissed',reply:''})} className="text-slate-700 underline">إغلاق الطلب</button></div></>}
  {!teacher&&i.status==='pending'&&i.kind==='question'&&<button disabled={busy} onClick={()=>send('/'+i.id+'/cancel')} className="text-slate-700 underline">إلغاء السؤال</button>}</article>)}</div>
  {items?.length===0&&<p className="text-sm text-slate-600">لا توجد طلبات حتى الآن.</p>}
  <p className="text-xs text-slate-500">تحديث دوري كل ثماني ثوانٍ تقريباً. رفع اليد لا يشغّل الميكروفون تلقائياً.</p>
 </section>;
}
