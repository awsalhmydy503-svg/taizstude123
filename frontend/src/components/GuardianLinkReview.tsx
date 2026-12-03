'use client';
import {useEffect,useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';

type LinkRow={id:string;relationship_type:string;verification_status:string;student_name:string;student_number:string;guardian_name:string;grade_name:string};
type Decision='verified'|'rejected'|'revoked';

function validDecision(row:LinkRow|undefined,decision:Decision,reason:string,evidence:boolean){
 return !!row&&reason.trim().length>0&&reason.trim().length<=500&&((row.verification_status==='pending'&&(decision==='rejected'||(decision==='verified'&&evidence)))||(row.verification_status==='verified'&&decision==='revoked'));
}

export default function GuardianLinkReview(){
 const [rows,setRows]=useState<LinkRow[]|null>(null);
 const [reason,setReason]=useState<Record<string,string>>({});
 const [checked,setChecked]=useState<Record<string,boolean>>({});
 const [busy,setBusy]=useState(false),[loading,setLoading]=useState(true);
 const [error,setError]=useState(''),[notice,setNotice]=useState('');
 const actionLock=useRef(false),loadLock=useRef(false);

 async function load(){
  if(loadLock.current)return;
  loadLock.current=true;setLoading(true);setRows(null);setReason({});setChecked({});setError('');
  try{setRows(await apiFetch<LinkRow[]>('/guardians/school-links',{cache:'no-store'}));}
  catch(e){setRows(null);setError(e instanceof Error?e.message:'تعذر تحميل الطلبات');}
  finally{loadLock.current=false;setLoading(false);}
 }
 useEffect(()=>{void load();},[]);

 async function review(id:string,decision:Decision){
  const row=rows?.find(r=>r.id===id);
  const note=(reason[id]||'').trim(),evidence=!!checked[id];
  if(actionLock.current||loadLock.current||loading||!validDecision(row,decision,note,evidence))return;
  if(!window.confirm('تأكيد قرار الربط؟'))return;
  actionLock.current=true;setBusy(true);setError('');setNotice('');
  try{
   const r=await apiFetch<{message_ar:string}>('/guardians/school-links/'+id+'/review',{method:'POST',body:JSON.stringify({decision,evidenceChecked:evidence,reason:note})});
   setNotice(r.message_ar);await load();
  }catch(e){
   setError((e instanceof Error?e.message:'تعذر حفظ القرار')+' — حدّث القائمة وتحقق من حالة الطلب قبل إعادة المحاولة.');
   setRows(null);setReason({});setChecked({});
  }finally{actionLock.current=false;setBusy(false);}
 }
 const disabled=busy||loading;
 return <section className="teds-panel p-5 space-y-3">
  <h3 className="text-xl font-extrabold text-[#0B2D5B]">توثيق ارتباط أولياء الأمور</h3>
  <p className="text-sm text-slate-600">تحقق من الهوية وصلة ولي الأمر بالطالب وفق إجراءات المدرسة قبل اعتماد الطلب. لا تكتب أرقام الهوية أو صور الوثائق في خانة السبب.</p>
  <button type="button" className="teds-primary-button" disabled={disabled} onClick={()=>{if(!actionLock.current)void load();}}>تحديث الطلبات</button>
  {loading&&<p role="status" className="text-sm text-slate-600">جارٍ تحميل الطلبات...</p>}
  {busy&&<p role="status" className="text-sm text-slate-600">جارٍ حفظ القرار...</p>}
  {error&&<p role="alert" className="rounded-lg bg-red-50 p-3 text-red-800">{error}</p>}
  {notice&&<p role="status" className="rounded-lg bg-emerald-50 p-3 text-emerald-800">{notice}</p>}
  {rows?.map(r=><article key={r.id} className="border rounded-xl p-3 space-y-2">
   <strong>{r.student_name} — {r.grade_name}</strong>
   <p className="text-sm">{r.student_number} • {r.guardian_name} • {({father:'أب',mother:'أم',legal_guardian:'ولي أمر شرعي'} as Record<string,string>)[r.relationship_type]||'صلة غير معروفة'}</p>
   <p className="text-xs">{r.verification_status==='pending'?'قيد المراجعة':r.verification_status==='verified'?'ارتباط موثق':'حالة غير معروفة'}</p>
   {(r.verification_status==='pending'||r.verification_status==='verified')&&<fieldset disabled={disabled} className="space-y-2 min-w-0">
    <label className="block text-sm">سبب القرار<textarea className="w-full border rounded-lg p-2" maxLength={500} value={reason[r.id]||''} onChange={e=>setReason(v=>({...v,[r.id]:e.target.value}))}/></label>
    {r.verification_status==='pending'?<>
     <label className="flex gap-2 text-sm"><input type="checkbox" checked={!!checked[r.id]} onChange={e=>setChecked(v=>({...v,[r.id]:e.target.checked}))}/>تحققت من الهوية ووثائق الصلة بالطالب خارج المنصة</label>
     <div className="flex flex-wrap gap-3">
      <button type="button" disabled={disabled||!validDecision(r,'verified',reason[r.id]||'',!!checked[r.id])} className="teds-primary-button" onClick={()=>review(r.id,'verified')}>اعتماد الربط</button>
      <button type="button" disabled={disabled||!validDecision(r,'rejected',reason[r.id]||'',!!checked[r.id])} className="text-red-800 underline" onClick={()=>review(r.id,'rejected')}>رفض الطلب</button>
     </div>
    </>:<button type="button" disabled={disabled||!validDecision(r,'revoked',reason[r.id]||'',!!checked[r.id])} className="text-red-800 underline" onClick={()=>review(r.id,'revoked')}>إلغاء الارتباط</button>}
   </fieldset>}
  </article>)}
  {rows?.length===0&&!loading&&<p role="status">لا توجد طلبات أو ارتباطات معروضة.</p>}
 </section>;
}
