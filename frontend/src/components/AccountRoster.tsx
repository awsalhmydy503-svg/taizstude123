'use client';
import {useEffect,useRef,useState} from 'react';
import {apiFetch,apiResponse} from '@/lib/api';
import AccountApplications from '@/components/AccountApplications';

type Scope={id:string;name_ar:string;district_name?:string};
type Role={code:string;scope_type:'school'|'district'|'governorate'};
type Options={roles:Role[];schools:Scope[];districts:Scope[];tenant_id:string};
type Row={id:string;username:string;full_name_ar:string;account_name:string|null;account_status:string|null;match_status:string;reviewed_at:string|null};
type Batch={id:string;imported_at:string;row_count:number;inserted_count:number;duplicate_count:number};
type EnrollmentMatch={id:string;full_name_ar:string;requested_grade_code:string;name_matches:number};
type Preview={preview:true;count:number;sample:{username:string;full_name_ar:string}[]};
const roleLabels:Record<string,string>={student:'الطلاب',lecturer:'المعلمون',guardian:'أولياء الأمور',school_principal:'مديرو المدارس',district_director:'مديرو المديريات',supervisor:'الموجهون التربويون',governorate_admin:'الإدارة العليا',central_ops:'موظفو إدارة المنصة',exam_committee:'لجنة الاختبارات',noc_soc_engineer:'التشغيل والدعم الفني'};
const matchLabels:Record<string,string>={unlinked:'لا يوجد حساب في النطاق',name_conflict:'اختلاف الاسم',matched_pending:'مطابق — قيد التحقق',matched_other:'مطابق — حالة أخرى',reviewed:'مطابقة موثقة إدارياً'};
const field='w-full border rounded-xl p-3 bg-white text-sm';
const errorMessage=(e:unknown)=>e instanceof Error?e.message:'تعذر إتمام العملية';
export default function AccountRoster(){
 const [options,setOptions]=useState<Options|null>(null),[role,setRole]=useState(''),[scope,setScope]=useState('');
 const [file,setFile]=useState<File|null>(null),[preview,setPreview]=useState<Preview|null>(null);
 const [rows,setRows]=useState<Row[]|null>(null),[page,setPage]=useState(0),[more,setMore]=useState(false),[search,setSearch]=useState('');
 const [history,setHistory]=useState<Batch[]|null>(null),[historyPage,setHistoryPage]=useState(0),[historyMore,setHistoryMore]=useState(false);
 const [enrollment,setEnrollment]=useState<EnrollmentMatch[]|null>(null),[enrollmentPage,setEnrollmentPage]=useState(0),[enrollmentMore,setEnrollmentMore]=useState(false);
 const [busy,setBusy]=useState(false),[loading,setLoading]=useState(true),[error,setError]=useState(''),[notice,setNotice]=useState('');
 const [review,setReview]=useState<Row|null>(null),[note,setNote]=useState(''),[verified,setVerified]=useState(false);
 const lock=useRef(false),version=useRef(0),fileRef=useRef<HTMLInputElement>(null);
 useEffect(()=>{let active=true;apiFetch<Options>('/account-rosters/options',{cache:'no-store'}).then(o=>{if(active)setOptions(o);}).catch(e=>{if(active)setError(errorMessage(e));}).finally(()=>{if(active)setLoading(false);});return()=>{active=false;version.current++;};},[]);
 const selected=options?.roles.find(r=>r.code===role);
 const scopes:Scope[]=selected?.scope_type==='school'?options?.schools||[]:selected?.scope_type==='district'?options?.districts||[]:options?[{id:options.tenant_id,name_ar:'مكتب التربية والتعليم بالمحافظة'}]:[];
 const query=()=>new URLSearchParams({role,scopeId:scope}).toString();
 function reset(){version.current++;setHistory(null);setHistoryPage(0);setHistoryMore(false);setEnrollment(null);setEnrollmentPage(0);setEnrollmentMore(false);setRows(null);setPreview(null);setFile(null);setReview(null);setNote('');setVerified(false);setPage(0);setMore(false);setError('');setNotice('');if(fileRef.current)fileRef.current.value='';}
 async function load(nextPage=0){
  if(lock.current||!role||!scope)return;
  lock.current=true;setBusy(true);setError('');setRows(null);setReview(null);
  const current=++version.current;
  try{const result=await apiFetch<{rows:Row[];has_more:boolean}>('/account-rosters?'+query()+'&'+new URLSearchParams({page:String(nextPage),search:search.trim()}),{cache:'no-store'});if(current===version.current){setRows(result.rows);setPage(nextPage);setMore(result.has_more);}}
  catch(e){if(current===version.current)setError(errorMessage(e));}finally{lock.current=false;setBusy(false);}
 }
 async function loadHistory(nextPage=0){
  if(lock.current||!role||!scope)return;
  lock.current=true;setBusy(true);setError('');setHistory(null);
  const current=++version.current;
  try{const r=await apiFetch<{rows:Batch[];has_more:boolean}>('/account-rosters/import-history?'+query()+'&page='+nextPage,{cache:'no-store'});if(current===version.current){setHistory(r.rows);setHistoryPage(nextPage);setHistoryMore(r.has_more);}}
  catch(e){if(current===version.current)setError(errorMessage(e));}finally{lock.current=false;setBusy(false);}
 }
 async function loadEnrollment(nextPage=0){
  if(lock.current||role!=='student'||!scope)return;
  lock.current=true;setBusy(true);setError('');setEnrollment(null);
  const current=++version.current;
  try{const result=await apiFetch<{rows:EnrollmentMatch[];has_more:boolean}>('/account-rosters/enrollment-matches?'+new URLSearchParams({scopeId:scope,page:String(nextPage)}),{cache:'no-store'});if(current===version.current){setEnrollment(result.rows);setEnrollmentPage(nextPage);setEnrollmentMore(result.has_more);}}
  catch(e){if(current===version.current)setError(errorMessage(e));}finally{lock.current=false;setBusy(false);}
 }
 async function template(){
  if(lock.current)return;lock.current=true;setBusy(true);setError('');
  try{const blob=await (await apiResponse('/account-rosters/template')).blob();const url=URL.createObjectURL(blob);const a=document.createElement('a');a.href=url;a.download='taiz-account-roster.xlsx';document.body.appendChild(a);a.click();a.remove();window.setTimeout(()=>URL.revokeObjectURL(url),1000);}
  catch(e){setError(errorMessage(e));}finally{lock.current=false;setBusy(false);}
 }
 async function upload(save:boolean){
  if(lock.current||!file||!role||!scope||(save&&!preview))return;
  if(save&&!window.confirm('حفظ الكشف المرجعي دون تغيير الحسابات أو الصلاحيات؟'))return;
  lock.current=true;setBusy(true);setError('');setNotice('');
  if(!save)setPreview(null);
  try{const form=new FormData();form.append('file',file);
   if(save){const result=await apiFetch<{inserted:number;duplicates:number}>('/account-rosters/import?'+query()+'&preview=false',{method:'POST',body:form});setNotice('تم حفظ '+result.inserted+' سجل؛ '+result.duplicates+' سجل موجود مسبقاً لم يُعدّل. حدّث قائمة المطابقة.');setPreview(null);setFile(null);setRows(null);setEnrollment(null);setHistory(null);setReview(null);if(fileRef.current)fileRef.current.value='';}
   else setPreview(await apiFetch<Preview>('/account-rosters/import?'+query()+'&preview=true',{method:'POST',body:form}));
  }catch(e){setError(errorMessage(e));}finally{lock.current=false;setBusy(false);}
 }
 async function approve(){
  if(lock.current||!review||!verified||!note.trim())return;
  if(!window.confirm('توثيق المطابقة الإدارية بعد التحقق المستقل من الهوية؟ لا يؤدي ذلك إلى تفعيل الحساب.'))return;
  lock.current=true;setBusy(true);setError('');setNotice('');
  try{const result=await apiFetch<{message_ar:string}>('/account-rosters/review?'+query(),{method:'POST',body:JSON.stringify({entryId:review.id,note:note.trim(),identityVerified:verified})});setNotice(result.message_ar);setReview(null);setRows(null);setVerified(false);setNote('');}
  catch(e){setError(errorMessage(e));}finally{lock.current=false;setBusy(false);}
 }
 return <section id="account-rosters" className="teds-panel p-5 space-y-4" aria-labelledby="account-rosters-title">
 <div className="flex flex-wrap justify-between gap-3"><div><span className="portal-section-kicker">الهوية الرقمية • الاعتماد الإداري</span><h3 id="account-rosters-title" className="text-2xl font-extrabold text-[#0B2D5B]">الكشوفات المرجعية ومطابقة الحسابات</h3><p className="text-sm text-slate-600">رفع Excel، مطابقة الاسم ومعرّف الحساب والصفة والنطاق، ثم توثيق مراجعة الهوية.</p></div><button type="button" disabled={busy||!options} onClick={template} className="teds-primary-button">تحميل نموذج Excel</button></div>
 {loading&&<p role="status">جارٍ تحميل الصلاحيات...</p>}{error&&<p role="alert" className="bg-red-50 text-red-800 rounded-xl p-3">{error}</p>}{notice&&<p role="status" className="bg-emerald-50 text-emerald-800 rounded-xl p-3">{notice}</p>}
 {options&&<><div className="grid sm:grid-cols-2 gap-3"><label className="text-sm font-bold">الصفة<select className={field} disabled={busy} value={role} onChange={e=>{reset();setRole(e.target.value);setScope('');}}><option value="">اختر الصفة</option>{options.roles.map(r=><option key={r.code} value={r.code}>{roleLabels[r.code]||r.code}</option>)}</select></label><label className="text-sm font-bold">الجهة<select className={field} disabled={busy||!selected} value={scope} onChange={e=>{reset();setScope(e.target.value);}}><option value="">اختر المدرسة أو الجهة</option>{scopes.map(s=><option key={s.id} value={s.id}>{s.name_ar}{s.district_name?' — '+s.district_name:''}</option>)}</select></label></div>
 <div className="border rounded-xl p-4 space-y-3"><h4 className="font-extrabold text-[#0B2D5B]">١. استيراد الكشف</h4><p className="text-sm text-slate-600">ملف XLSX بورقة واحدة، حتى 500 سجل و1 ميجابايت. استخدم اسم المستخدم والاسم الكامل كنص، ولا تضع كلمات المرور أو بيانات الهوية الحساسة. التكرارات لا تستبدل السجلات السابقة.</p>
 <label className="block text-sm font-bold">ملف الكشف<input ref={fileRef} type="file" accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" disabled={busy||!scope} onChange={e=>{setPreview(null);setError('');setFile(null);const f=e.target.files?.[0];if(f&&(!f.name.toLowerCase().endsWith('.xlsx')||f.size>1048576)){setError('اختر ملف XLSX لا يتجاوز 1 ميجابايت');e.target.value='';return;}setFile(f||null);}} className={field}/></label>
 <button type="button" disabled={busy||!scope||!file} onClick={()=>void upload(false)} className="teds-primary-button">معاينة وفحص الكشف</button>
 {preview&&<div className="space-y-2"><p role="status">عدد السجلات الصالحة بنيوياً: {preview.count} (عينة أول عشرة سجلات)</p><div className="overflow-x-auto"><table className="w-full text-sm"><thead><tr><th>اسم المستخدم</th><th>الاسم الكامل</th></tr></thead><tbody>{preview.sample.map(r=><tr key={r.username}><td className="p-2">{r.username}</td><td className="p-2">{r.full_name_ar}</td></tr>)}</tbody></table></div><button type="button" disabled={busy} onClick={()=>void upload(true)} className="teds-gold-button">تأكيد حفظ الكشف</button></div>}</div>
 <div className="border rounded-xl p-4 space-y-3"><h4 className="font-extrabold text-[#0B2D5B]">٢. مطابقة الحسابات ومراجعتها</h4><p className="text-sm text-slate-600">تظهر الحسابات المنشأة مسبقاً ضمن الصفة والجهة المختارتين. المطابقة لا تثبت هوية صاحب الحساب، ولا تنشئ حساباً من طلب الالتحاق وحده.</p>
 <form className="flex flex-wrap gap-2 items-end" onSubmit={e=>{e.preventDefault();void load(0);}}><label className="flex-1 text-sm font-bold">بحث بالاسم أو اسم المستخدم<input disabled={busy} value={search} maxLength={128} onChange={e=>setSearch(e.target.value)} className={field}/></label><button type="submit" disabled={busy||!scope} className="teds-primary-button">عرض / تحديث المطابقات</button></form>
 {rows&&<><div className="overflow-x-auto"><table className="w-full text-sm text-right"><thead className="bg-[#0B2D5B] text-white"><tr>{['اسم المستخدم','الاسم في الكشف','الاسم في الحساب','المطابقة','الإجراء'].map(t=><th key={t} className="p-3">{t}</th>)}</tr></thead><tbody>{rows.map(r=><tr key={r.id} className="border-b"><td className="p-3">{r.username}</td><td className="p-3">{r.full_name_ar}</td><td className="p-3">{r.account_name||'—'}</td><td className="p-3">{matchLabels[r.match_status]||r.match_status}</td><td className="p-3">{r.match_status==='matched_pending'?<button type="button" disabled={busy} className="teds-shortcut" onClick={()=>{setReview(r);setNote('');setVerified(false);}}>مراجعة المطابقة</button>:'—'}</td></tr>)}</tbody></table></div>{!rows.length&&<p>لا توجد سجلات مطابقة للبحث.</p>}<div className="flex gap-2 items-center"><button type="button" disabled={busy||page===0} className="teds-view-control" onClick={()=>void load(page-1)}>السابق</button><span>صفحة {page+1}</span><button type="button" disabled={busy||!more} className="teds-view-control" onClick={()=>void load(page+1)}>التالي</button></div></>}
 {review&&<div className="border rounded-xl p-4 space-y-3"><h5 className="font-bold">توثيق مطابقة: {review.full_name_ar}</h5><label className="flex gap-2 items-start text-sm"><input type="checkbox" checked={verified} disabled={busy} onChange={e=>setVerified(e.target.checked)}/>تحققت من الهوية بمستند أو سجل رسمي مستقل عن الاسم والكشف.</label><label className="block text-sm font-bold">مرجع المراجعة الإداري (دون أرقام هوية أو صور وثائق)<textarea value={note} disabled={busy} maxLength={1000} onChange={e=>setNote(e.target.value)} className={field}/></label><div className="flex gap-2"><button type="button" disabled={busy||!verified||!note.trim()} onClick={approve} className="teds-primary-button">اعتماد المطابقة إدارياً</button><button type="button" disabled={busy} onClick={()=>setReview(null)} className="teds-view-control">إلغاء</button></div></div>}
 <p className="text-xs text-slate-600">لا يغيّر اعتماد المطابقة حالة الحساب أو دوره أو المصادقة الثنائية؛ التفعيل وإصدار بيانات الدخول إجراء منفصل.</p></div>
 {role&&scope&&<section className="border rounded-xl p-4 space-y-3"><span className="portal-section-kicker">سجل الاستيراد</span><h4 className="font-extrabold text-[#0B2D5B]">أرشيف دفعات الكشوفات</h4><p className="text-sm text-slate-600">سجل الدفعات الجديدة وعدد الصفوف المحفوظة والمكررة. لا تُحتفظ بنسخة ملف Excel الأصلية، ولا تُستبدل الأسماء السابقة.</p><button type="button" disabled={busy} className="teds-primary-button" onClick={()=>void loadHistory(0)}>عرض أرشيف الدفعات</button>
 {history&&<><div className="overflow-x-auto"><table className="w-full text-sm text-right"><thead className="bg-[#0B2D5B] text-white"><tr>{['تاريخ الاستيراد','عدد الصفوف','جديدة','مكررة'].map(t=><th key={t} className="p-3">{t}</th>)}</tr></thead><tbody>{history.map(b=><tr key={b.id} className="border-b"><td className="p-3">{new Date(b.imported_at).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})}</td><td className="p-3">{b.row_count}</td><td className="p-3">{b.inserted_count}</td><td className="p-3">{b.duplicate_count}</td></tr>)}</tbody></table></div>{!history.length&&<p>لا توجد دفعات مؤرشفة بعد.</p>}<div className="flex gap-2 items-center"><button type="button" disabled={busy||historyPage===0} className="teds-view-control" onClick={()=>void loadHistory(historyPage-1)}>السابق</button><span>صفحة {historyPage+1}</span><button type="button" disabled={busy||!historyMore} className="teds-view-control" onClick={()=>void loadHistory(historyPage+1)}>التالي</button></div></>}
 </section>}
 {role&&scope&&<AccountApplications key={role+':'+scope} role={role} scope={scope}/>}
 {role==='student'&&scope&&<div className="border rounded-xl p-4 space-y-3"><h4 className="font-extrabold text-[#0B2D5B]">٣. مطابقة أسماء طلبات الالتحاق</h4><p className="text-sm text-slate-600">اقتراحات حسب الاسم فقط، للمساعدة في المراجعة وليس إثبات الهوية. الاعتماد من قائمة طلبات الالتحاق بعد التحقق المستقل.</p><button type="button" className="teds-primary-button" disabled={busy} onClick={()=>void loadEnrollment(0)}>عرض طلبات الالتحاق المعلقة</button>
 {enrollment&&<><div className="overflow-x-auto"><table className="w-full text-sm"><thead className="bg-[#0B2D5B] text-white"><tr><th className="p-3">اسم مقدم الطلب</th><th className="p-3">الصف</th><th className="p-3">نتيجة المطابقة</th></tr></thead><tbody>{enrollment.map(r=><tr key={r.id} className="border-b"><td className="p-3">{r.full_name_ar}</td><td className="p-3">{r.requested_grade_code}</td><td className="p-3">{r.name_matches===0?'لا يوجد اسم مطابق':r.name_matches===1?'اسم واحد مطابق — يحتاج تحقق':'أسماء متكررة ('+r.name_matches+') — يحتاج تحقق'}</td></tr>)}</tbody></table></div>{!enrollment.length&&<p>لا توجد طلبات معلقة في هذه الصفحة.</p>}<div className="flex gap-2 items-center"><button type="button" className="teds-view-control" disabled={busy||enrollmentPage===0} onClick={()=>void loadEnrollment(enrollmentPage-1)}>السابق</button><span>صفحة {enrollmentPage+1}</span><button type="button" className="teds-view-control" disabled={busy||!enrollmentMore} onClick={()=>void loadEnrollment(enrollmentPage+1)}>التالي</button></div></>}
 </div>}</>}
 </section>;
}
