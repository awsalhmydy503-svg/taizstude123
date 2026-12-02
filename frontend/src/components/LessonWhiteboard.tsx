'use client';
import {useEffect,useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';
type Point={x:number;y:number};
type Stroke={color:string;width:number;points:Point[]};
type Board={revision:number;strokes:Stroke[]};
const palette=[['#0B2D5B','كحلي'],['#111827','أسود'],['#B91C1C','أحمر'],['#087568','أخضر'],['#1D4ED8','أزرق']];
export default function LessonWhiteboard({sessionId,editable=false}:{sessionId:string;editable?:boolean}){
 const [board,setBoard]=useState<Board|null>(null),[draft,setDraft]=useState<Stroke|null>(null);
 const [color,setColor]=useState('#0B2D5B'),[width,setWidth]=useState(3),[error,setError]=useState(''),[busy,setBusy]=useState(false);
 const drawing=useRef<Stroke|null>(null),pending=useRef(false),version=useRef(0),alive=useRef(true);
 const endpoint='/live-sessions/'+encodeURIComponent(sessionId)+'/whiteboard';
 useEffect(()=>{
   let disposed=false,inFlight=false;
   alive.current=true;
   async function refresh(){
     if(inFlight||pending.current||drawing.current)return;inFlight=true;
     try{const next=await apiFetch<Board>(endpoint);if(!disposed&&!pending.current&&!drawing.current&&next.revision>=version.current){version.current=next.revision;setBoard(next);setError('');}}
     catch(e){if(!disposed)setError(e instanceof Error?e.message:'تعذر الاتصال بالسبورة');}finally{inFlight=false;}
   }
   void refresh();const timer=window.setInterval(refresh,5000);
   return()=>{disposed=true;alive.current=false;window.clearInterval(timer);};
 },[endpoint]);
 async function save(strokes:Stroke[]){
   if(!board||pending.current)return;
   pending.current=true;setBusy(true);setError('');
   try{
      const next=await apiFetch<Board>(endpoint,{method:'PUT',body:JSON.stringify({revision:board.revision,strokes})});
      if(alive.current){version.current=next.revision;setBoard(next);}
   }catch(e){if(alive.current){setError(e instanceof Error?e.message:'لم يحفظ الرسم');try{const next=await apiFetch<Board>(endpoint);if(alive.current){version.current=next.revision;setBoard(next);}}catch{}}}
   finally{pending.current=false;if(alive.current)setBusy(false);}
 }
 function point(e:React.PointerEvent<SVGSVGElement>):Point{
   const r=e.currentTarget.getBoundingClientRect();
   return {x:Math.round(Math.min(1000,Math.max(0,(e.clientX-r.left)/r.width*1000))),y:Math.round(Math.min(600,Math.max(0,(e.clientY-r.top)/r.height*600)))};
 }
 function begin(e:React.PointerEvent<SVGSVGElement>){
   if(!editable||!board||pending.current||drawing.current||e.button!==0)return;
   if(board.strokes.length>=300||board.strokes.reduce((n,s)=>n+s.points.length,0)>=3000){setError('بلغت السبورة حد الرسم؛ امسحها للمتابعة');return;}
   e.currentTarget.setPointerCapture(e.pointerId);
   const s={color,width,points:[point(e)]};drawing.current=s;setDraft(s);
 }
 function move(e:React.PointerEvent<SVGSVGElement>){
   const s=drawing.current;if(!s||!e.currentTarget.hasPointerCapture(e.pointerId))return;
   const p=point(e),last=s.points[s.points.length-1],remaining=3000-(board?.strokes.reduce((n,v)=>n+v.points.length,0)||0);
   if(s.points.length>=Math.min(1000,remaining)||Math.abs(p.x-last.x)+Math.abs(p.y-last.y)<3)return;
   const next={...s,points:[...s.points,p]};drawing.current=next;setDraft(next);
 }
 function finish(e:React.PointerEvent<SVGSVGElement>){
   if(!drawing.current||!board||!e.currentTarget.hasPointerCapture(e.pointerId))return;
   const s=drawing.current;drawing.current=null;setDraft(null);e.currentTarget.releasePointerCapture(e.pointerId);void save([...board.strokes,s]);
 }
 function cancel(){drawing.current=null;setDraft(null);}
 const all=[...(board?.strokes||[]),...(draft?[draft]:[])];
 return <section className="teds-panel p-5 space-y-3" aria-label="السبورة التعليمية">
 <div><h3 className="text-xl font-extrabold text-[#0B2D5B]">السبورة التعليمية المشتركة</h3><p className="text-sm text-slate-600">{editable?'ارسم واشرح لطلابك؛ يُحفظ الرسم بعد رفع القلم.':'تابع شرح المعلم؛ يتم التحديث كل خمس ثوانٍ تقريباً.'}</p></div>
 {editable&&<div className="flex flex-wrap gap-3 items-center"><label className="text-sm font-bold">اللون <select className="border rounded-lg p-2" value={color} onChange={e=>setColor(e.target.value)}>{palette.map(([v,l])=><option key={v} value={v}>{l}</option>)}</select></label><label className="text-sm font-bold">سماكة القلم <select className="border rounded-lg p-2" value={width} onChange={e=>setWidth(Number(e.target.value))}>{[2,3,5,8,12].map(v=><option key={v}>{v}</option>)}</select></label><button disabled={busy||!board||!board.strokes.length} onClick={()=>{if(board)void save(board.strokes.slice(0,-1));}} className="border rounded-lg px-3 py-2">تراجع</button><button disabled={busy||!board} onClick={()=>{if(window.confirm('مسح جميع الرسومات من السبورة؟'))void save([]);}} className="border rounded-lg px-3 py-2 text-red-800">مسح الكل</button></div>}
 <svg viewBox="0 0 1000 600" preserveAspectRatio="none" role="img" aria-label="مساحة الرسم التعليمية" className={'w-full aspect-[5/3] border-2 border-[#D4AF37] rounded-xl bg-white '+(editable?'touch-none cursor-crosshair':'')} onPointerDown={begin} onPointerMove={move} onPointerUp={finish} onPointerCancel={cancel} onLostPointerCapture={cancel}>
 {all.map((s,i)=>s.points.length===1?<circle key={i} cx={s.points[0].x} cy={s.points[0].y} r={s.width/2} fill={s.color}/>:<polyline key={i} points={s.points.map(p=>p.x+','+p.y).join(' ')} stroke={s.color} strokeWidth={s.width} fill="none" strokeLinecap="round" strokeLinejoin="round"/>)}
 </svg>
 {error&&<p role="alert" className="text-red-800 bg-red-50 p-3 rounded-lg">{error}</p>}<p role="status" className="text-xs text-slate-600">{busy?'جارٍ حفظ الرسم...':board?'آخر نسخة محفوظة: '+board.revision:'بانتظار اتصال السبورة'}</p>
 </section>;
}
