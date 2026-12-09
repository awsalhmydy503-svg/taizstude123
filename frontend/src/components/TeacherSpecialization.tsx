'use client';
import {useEffect,useState} from 'react';
import {apiFetch} from '@/lib/api';
type Grade={id:string;name_ar:string;stage:string;allows_all:boolean};
type Subject={id:string;grade_id:string;name_ar:string};
type Choice={grade_id:string;subject_id:string|null;all_subjects:boolean};
type Data={grades:Grade[];subjects:Subject[];choices:Choice[];needs_setup:boolean};
export default function TeacherSpecialization(){
 const [data,setData]=useState<Data|null>(null),[selection,setSelection]=useState<Record<string,string[]>>({}),[all,setAll]=useState<string[]>([]),[open,setOpen]=useState(false),[busy,setBusy]=useState(false),[message,setMessage]=useState('');
 async function load(){
  setBusy(true);setMessage('');
  try{const d=await apiFetch<Data>('/teacher-specializations/me',{cache:'no-store'});
   if(!Array.isArray(d.grades)||!Array.isArray(d.subjects)||!Array.isArray(d.choices))throw new Error();
   const s:Record<string,string[]>={},a:string[]=[];
   for(const c of d.choices){if(c.all_subjects)a.push(c.grade_id);else if(c.subject_id)(s[c.grade_id]??=[]).push(c.subject_id);}
   setData(d);setSelection(s);setAll(a);setOpen(d.needs_setup);
  }catch{setMessage('لم يتم تحميل قائمة التخصصات. أعد المحاولة.');}
  finally{setBusy(false);}
 }
 useEffect(()=>{void load();},[]);
 async function save(){
  if(!data||busy)return;
  const choices=data.grades.filter(g=>all.includes(g.id)||(selection[g.id]?.length??0)>0).map(g=>({gradeId:g.id,allSubjects:all.includes(g.id),subjectIds:all.includes(g.id)?[]:selection[g.id]??[]}));
  if(!choices.length){setMessage('اختر صفاً ومقرراً واحداً على الأقل');return;}
  setBusy(true);setMessage('');
  try{const result=await apiFetch<{saved:boolean;message_ar:string}>('/teacher-specializations/me',{method:'POST',body:JSON.stringify({choices})});if(!result.saved)throw new Error();setMessage(result.message_ar);setOpen(false);}
  catch{setMessage('لم يؤكد الخادم حفظ التخصصات.');}
  finally{setBusy(false);}
 }
 return <section className="teds-panel p-5 space-y-3">
 <button className="font-bold text-[#0B2D5B]" type="button" onClick={()=>setOpen(v=>!v)}>اختيار التخصص والمقررات {open?'−':'+'}</button>
 {message&&<p role="status" className="text-sm">{message}</p>}
 {!data&&!busy&&<button type="button" onClick={()=>void load()}>إعادة التحميل</button>}
 {busy&&<p>جارٍ التحقق من الخادم…</p>}
 {open&&data&&<><p className="text-sm">اختر الصفوف والمواد التي تستطيع تدريسها. اعتماد الشعب والإسناد من إدارة المدرسة.</p>
 {data.grades.map(g=><details key={g.id} className="border rounded-lg p-3"><summary className="font-bold cursor-pointer">{g.name_ar} — {g.stage==='primary'?'الأساسية':g.stage==='middle'?'الإعدادية':'الثانوية'}</summary>
 {g.allows_all&&<label className="flex gap-2 py-2"><input type="checkbox" disabled={busy} checked={all.includes(g.id)} onChange={e=>{setAll(v=>e.target.checked?[...v,g.id]:v.filter(x=>x!==g.id));if(e.target.checked)setSelection(v=>({...v,[g.id]:[]}));}}/>الجميع — جميع المقررات</label>}
 <div className="grid sm:grid-cols-2 gap-2">{data.subjects.filter(s=>s.grade_id===g.id).map(s=><label key={s.id} className="flex gap-2"><input type="checkbox" disabled={busy||all.includes(g.id)} checked={all.includes(g.id)||(selection[g.id]??[]).includes(s.id)} onChange={e=>setSelection(v=>({...v,[g.id]:e.target.checked?[...(v[g.id]??[]),s.id]:(v[g.id]??[]).filter(x=>x!==s.id)}))}/>{s.name_ar}</label>)}</div></details>)}
 <button type="button" disabled={busy} className="bg-[#0B2D5B] text-white rounded-lg p-3 font-bold" onClick={()=>void save()}>حفظ التخصصات</button></>}
 </section>
}
