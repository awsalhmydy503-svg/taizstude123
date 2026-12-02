'use client';
import {useEffect,useRef,useState} from 'react';
import {apiFetch,apiResponse} from '@/lib/api';
type Change={revision:number;previous_score:number;new_score:number;reason:string;changed_at:string};
export default function HomeworkEvidence({homeworkId,submissionId,count,revision}:{homeworkId:string;submissionId:string;count:number;revision:number}){
 const [images,setImages]=useState<string[]>([]),[history,setHistory]=useState<Change[]|null>(null),[error,setError]=useState(''),[busy,setBusy]=useState(false);
 const urls=useRef<string[]>([]),alive=useRef(true);
 const base='/homework/'+homeworkId+'/submissions/'+submissionId;
 useEffect(()=>{alive.current=true;return()=>{alive.current=false;urls.current.forEach(URL.revokeObjectURL);urls.current=[];}},[]);
 async function show(){
  if(busy)return;setBusy(true);setError('');
  const next:string[]=[];
  try{for(let i=1;i<=count;i++){const response=await apiResponse(base+'/images/'+i);next.push(URL.createObjectURL(await response.blob()));}
   if(!alive.current){next.forEach(URL.revokeObjectURL);return;}
   urls.current.forEach(URL.revokeObjectURL);urls.current=next;setImages(next);
  }catch(e){next.forEach(URL.revokeObjectURL);if(alive.current)setError(e instanceof Error?e.message:'تعذر عرض الصور');}
  finally{if(alive.current)setBusy(false);}
 }
 async function changes(){try{setHistory(await apiFetch<Change[]>(base+'/history'));}catch(e){setError(e instanceof Error?e.message:'تعذر عرض السجل');}}
 return <div className="space-y-2">
 {count>0&&<button type="button" disabled={busy} className="text-[#0B2D5B] underline text-sm font-bold" onClick={show}>عرض صور الدفتر ({count})</button>}
 {images.map((url,i)=><a key={url} href={url} target="_blank" rel="noopener noreferrer" className="block"><img src={url} alt={'صفحة الواجب '+(i+1)} className="max-h-[650px] w-auto max-w-full border rounded-lg bg-white"/></a>)}
 {revision>1&&<button type="button" onClick={changes} className="block text-sm underline text-[#0B2D5B]">سجل تعديلات الدرجة</button>}
 {history&&<div className="space-y-2">{history.map(h=><div key={h.revision} className="border rounded-lg bg-white p-2 text-sm"><p>الدرجة السابقة: {h.previous_score} — الجديدة: {h.new_score}</p><p>السبب: {h.reason}</p><p className="text-xs">{new Date(h.changed_at).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})}</p></div>)}</div>}
 {error&&<p role="alert" className="text-red-800 text-sm">{error}</p>}
 </div>;
}
