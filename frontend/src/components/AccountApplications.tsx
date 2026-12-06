'use client';
import {useState,useRef,useEffect} from 'react';
import {apiFetch} from '@/lib/api';
type Row={id:string;username:string;full_name_ar:string;created_at:string;request_status:string;match_status:string;invitation_issued:boolean;invitation_expired:boolean};
type Decision={requestId:string;decision:'approved'|'returned_for_correction'|'rejected';reference:string;identityVerified:boolean};
const states:Record<string,string>={pending:'قيد المراجعة',approved:'معتمد إدارياً',returned_for_correction:'معاد للتصحيح',rejected:'مرفوض'};
const matches:Record<string,string>={matched:'مطابق للكشف',unlinked:'غير موجود في الكشف',name_conflict:'اختلاف الاسم',already_claimed:'سبق اعتماد طلب لنفس السجل'};
export default function AccountApplications({role,scope}:{role:string;scope:string}){
 const [status,setStatus]=useState('pending'),[rows,setRows]=useState<Row[]|null>(null),[page,setPage]=useState(0),[more,setMore]=useState(false);
 const [choices,setChoices]=useState<Record<string,Decision>>({}),[busy,setBusy]=useState(false),[error,setError]=useState(''),[notice,setNotice]=useState('');
 const [canIssue,setCanIssue]=useState(false),[issueRow,setIssueRow]=useState<Row|null>(null),[sections,setSections]=useState<{id:string;section_name:string;grade_name:string;academic_year:string}[]>([]),[section,setSection]=useState(''),[number,setNumber]=useState(''),[verified,setVerified]=useState(false),[secret,setSecret]=useState('');
 const lock=useRef(false),alive=useRef(true);
 useEffect(()=>{alive.current=true;return()=>{alive.current=false;};},[]);
 const query=new URLSearchParams({role,scopeId:scope}).toString();
 const picked=Object.values(choices);
 async function load(nextPage:number,nextStatus=status){
  if(lock.current)return;lock.current=true;setBusy(true);setError('');setRows(null);setChoices({});
  try{const r=await apiFetch<{rows:Row[];has_more:boolean;can_issue:boolean}>('/account-registration/requests?'+query+'&'+new URLSearchParams({page:String(nextPage),status:nextStatus}),{cache:'no-store'});if(alive.current){setRows(r.rows);setCanIssue(r.can_issue);setPage(nextPage);setMore(r.has_more);}}
  catch(e){if(alive.current)setError(e instanceof Error?e.message:'تعذر تحميل الطلبات');}finally{lock.current=false;if(alive.current)setBusy(false);}
 }
 async function beginIssue(row:Row){
  if(lock.current||secret)return;setIssueRow(row);setSection('');setNumber('');setVerified(false);setSections([]);setError('');
  if(role==='student'&&!row.invitation_expired){lock.current=true;setBusy(true);try{const r=await apiFetch<{sections:{id:string;section_name:string;grade_name:string;academic_year:string}[]}>('/account-activation/sections?'+new URLSearchParams({scopeId:scope}),{cache:'no-store'});if(alive.current)setSections(r.sections);}catch(e){if(alive.current)setError(e instanceof Error?e.message:'تعذر تحميل الشعب');}finally{lock.current=false;if(alive.current)setBusy(false);}}
 }
 async function issue(){
  if(lock.current||!issueRow||!verified||(role==='student'&&!issueRow.invitation_expired&&(!section||!number.trim())))return;
  if(!window.confirm('إصدار أو تجديد رمز تفعيل يسلم حضورياً لصاحب الطلب؟'))return;
  lock.current=true;setBusy(true);setError('');
  try{const r=await apiFetch<{activation_code:string;message_ar:string}>('/account-activation/'+(issueRow.invitation_expired?'reissue':'issue')+'?'+query,{method:'POST',body:JSON.stringify(issueRow.invitation_expired?{requestId:issueRow.id,verified}:{requestId:issueRow.id,sectionId:role==='student'?section:null,studentNumber:role==='student'?number.trim():null,verified})});if(alive.current){setSecret(r.activation_code);setNotice(r.message_ar);setIssueRow(null);setRows(null);}}
  catch(e){if(alive.current)setError(e instanceof Error?e.message:'تعذر إصدار الرمز');}finally{lock.current=false;if(alive.current)setBusy(false);}
 }
 function select(row:Row,decision:Decision['decision']|''){
  setChoices(prev=>{const next={...prev};if(!decision)delete next[row.id];else if(next[row.id]||Object.keys(next).length<20)next[row.id]={requestId:row.id,decision,reference:'',identityVerified:false};return next;});
 }
 function edit(id:string,patch:Partial<Decision>){setChoices(p=>p[id]?({...p,[id]:{...p[id],...patch}}):p);}
 async function save(){
  if(lock.current||!picked.length||picked.some(d=>!d.reference.trim()||(d.decision==='approved'&&!d.identityVerified)))return;
  if(!window.confirm('تأكيد حفظ '+picked.length+' قرار إداري بعد مراجعتها؟ لا يؤدي ذلك إلى إنشاء الحسابات أو تفعيلها.'))return;
  lock.current=true;setBusy(true);setError('');setNotice('');
  try{const r=await apiFetch<{message_ar:string}>('/account-registration/review?'+query,{method:'POST',body:JSON.stringify({decisions:picked.map(d=>({...d,reference:d.reference.trim()}))})});if(alive.current){setNotice(r.message_ar);setChoices({});setRows(null);}}
  catch(e){if(alive.current){setError(e instanceof Error?e.message:'تعذر حفظ القرارات');setRows(null);setChoices({});}}finally{lock.current=false;if(alive.current)setBusy(false);}
 }
 return <section className="border rounded-xl p-4 space-y-3" aria-label="طلبات الحسابات الذاتية"><span className="portal-section-kicker">مراجعة جماعية آمنة</span><h4 className="text-xl font-extrabold text-[#0B2D5B]">طلبات الحسابات الذاتية</h4><p className="text-sm text-slate-600">راجع الطلبات المطابقة للكشف. يمكن توثيق حتى 20 قراراً معاً؛ يلزم التحقق من هوية كل مقدم طلب على حدة.</p>
 <label className="block text-sm font-bold">حالة الطلب<select className="w-full border rounded-xl p-2 bg-white" disabled={busy} value={status} onChange={e=>{setStatus(e.target.value);setIssueRow(null);setRows(null);setChoices({});setNotice('');setPage(0);}}>{Object.entries(states).map(([v,l])=><option key={v} value={v}>{l}</option>)}</select></label>
 <button type="button" className="teds-primary-button" disabled={busy} onClick={()=>void load(0)}>عرض الطلبات ومطابقتها</button>
 {error&&<p role="alert" className="text-red-800 bg-red-50 p-3 rounded-xl">{error}</p>}{notice&&<p role="status" className="text-emerald-800 bg-emerald-50 p-3 rounded-xl">{notice}</p>}
 {rows&&<><div className="space-y-2">{rows.map(row=><article key={row.id} className="border rounded-xl p-3 space-y-2"><div className="flex flex-wrap justify-between gap-2"><strong>{row.full_name_ar}</strong><span>{matches[row.match_status]||row.match_status}</span></div><p className="text-xs text-slate-600">{row.username} • {new Date(row.created_at).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})}</p>
 {status==='approved'&&canIssue&&<>{row.invitation_expired?<button type="button" disabled={busy||!!secret} className="teds-primary-button" onClick={()=>void beginIssue(row)}>تجديد رمز التفعيل المنتهي</button>:row.invitation_issued?<p className="text-sm">سبق إصدار رمز تفعيل لهذا الطلب.</p>:<button type="button" disabled={busy||!!secret} className="teds-primary-button" onClick={()=>void beginIssue(row)}>إصدار الحساب ورمز التفعيل</button>}</>}
 {status==='pending'&&<><label className="block text-sm">القرار<select className="block w-full border rounded-lg p-2" disabled={busy||(!choices[row.id]&&picked.length>=20)} value={choices[row.id]?.decision||''} onChange={e=>select(row,e.target.value as Decision['decision']|'')}><option value="">لم يحدد</option><option value="approved" disabled={row.match_status!=='matched'}>اعتماد إداري</option><option value="returned_for_correction">إعادة للتصحيح</option><option value="rejected">رفض</option></select></label>{choices[row.id]&&<><label className="block text-sm">مرجع المراجعة الإداري (دون معلومات حساسة)<textarea className="block w-full border rounded-lg p-2" maxLength={1000} disabled={busy} value={choices[row.id].reference} onChange={e=>edit(row.id,{reference:e.target.value})}/></label>{choices[row.id].decision==='approved'&&<label className="flex gap-2 text-sm"><input type="checkbox" disabled={busy} checked={choices[row.id].identityVerified} onChange={e=>edit(row.id,{identityVerified:e.target.checked})}/>تحققت من الهوية والسجل الرسمي مستقلاً عن الاسم.</label>}</>}</>}
 </article>)}</div>{!rows.length&&<p>لا توجد طلبات في هذا النطاق والحالة.</p>}
 <div className="flex gap-2 items-center"><button type="button" className="teds-view-control" disabled={busy||page===0} onClick={()=>void load(page-1)}>السابق</button><span>صفحة {page+1}</span><button type="button" className="teds-view-control" disabled={busy||!more} onClick={()=>void load(page+1)}>التالي</button></div>
 {status==='pending'&&<button type="button" className="teds-gold-button" disabled={busy||!picked.length||picked.some(d=>!d.reference.trim()||(d.decision==='approved'&&!d.identityVerified))} onClick={()=>void save()}>حفظ القرارات ({picked.length}/20)</button>}</>}
 {issueRow&&<div className="border rounded-xl p-4 space-y-3"><h5 className="font-bold">{issueRow.invitation_expired?'تجديد الرمز: ':'إصدار حساب: '}{issueRow.full_name_ar}</h5>{role==='student'&&!issueRow.invitation_expired&&<><label className="block text-sm">الشعبة الحالية<select className="block w-full border rounded-lg p-2" value={section} disabled={busy} onChange={e=>setSection(e.target.value)}><option value="">اختر الشعبة</option>{sections.map(s=><option key={s.id} value={s.id}>{s.grade_name} — {s.section_name} — {s.academic_year}</option>)}</select></label><label className="block text-sm">رقم الطالب الرسمي<input className="block w-full border rounded-lg p-2" maxLength={50} value={number} disabled={busy} onChange={e=>setNumber(e.target.value)}/></label></>}<label className="flex gap-2 text-sm"><input type="checkbox" disabled={busy} checked={verified} onChange={e=>setVerified(e.target.checked)}/>تحققت حضورياً من هوية مقدم الطلب ومن القيد الدراسي عند إصدار حساب طالب.</label><div className="flex gap-2"><button type="button" disabled={busy||!verified||(role==='student'&&(!section||!number.trim()))} className="teds-gold-button" onClick={()=>void issue()}>إصدار رمز خاص</button><button type="button" disabled={busy} className="teds-view-control" onClick={()=>setIssueRow(null)}>إلغاء</button></div></div>}
 {secret&&<div className="border rounded-xl p-4 space-y-2"><p className="font-bold">رمز التفعيل صالح 24 ساعة. سلّمه حضورياً لصاحب الطلب فقط؛ لا تحفظه في كشف أو رسالة عامة.</p><input readOnly dir="ltr" aria-label="رمز التفعيل الصادر" value={secret} onFocus={e=>e.target.select()} className="w-full border rounded-lg p-2"/><button type="button" className="teds-view-control" onClick={()=>{if(window.confirm('هل سلّمت الرمز لصاحب الطلب؟ لن يظهر مجدداً.'))setSecret('');}}>إخفاء الرمز نهائياً</button></div>}
 <p className="text-xs text-slate-600">الموافقة إدارية فقط. إنشاء حساب أو نقل أو تعديل الصلاحيات أو إصدار بطاقة رسمية يحتاج إجراءً منفصلاً.</p></section>;
}
