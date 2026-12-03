'use client';
import { useEffect, useState } from 'react';
import { apiFetch, apiResponse } from '@/lib/api';
type Book={id:string;title_ar:string;subject_ar:string;grade_code:string;semester:number;size_bytes:number};
const grades=Array.from({length:12},(_,i)=>'G'+String(i+1).padStart(2,'0'));
export default function SchoolLibrary({manage=false}:{manage?:boolean}) {
  const [books,setBooks]=useState<Book[]>([]);
  const [loading,setLoading]=useState(true);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState('');
  const [notice,setNotice]=useState('');
  const [filter,setFilter]=useState('');
  const [search,setSearch]=useState('');
  async function refresh(){
    setLoading(true);setError('');
    try{setBooks(await apiFetch<Book[]>('/school-library/books'));}
    catch(e){setBooks([]);setError(e instanceof Error?e.message:'تعذر تحميل المكتبة');}
    finally{setLoading(false);}
  }
  useEffect(()=>{void refresh();},[]);
  async function upload(e:React.FormEvent<HTMLFormElement>){
    e.preventDefault();if(busy)return;
    const form=e.currentTarget;const data=new FormData(form);setBusy(true);setError('');setNotice('');
    try{
      const res=await apiResponse('/school-library/books',{method:'POST',body:data});
      const result=await res.json();setNotice(result.message_ar);form.reset();await refresh();
    }catch(e){setError(e instanceof Error?e.message:'تعذر حفظ الكتاب');}finally{setBusy(false);}
  }
  async function download(book:Book){
    if(busy)return;setBusy(true);setError('');
    try{
      const res=await apiResponse('/school-library/books/'+encodeURIComponent(book.id)+'/download');
      const url=URL.createObjectURL(await res.blob());
      const a=document.createElement('a');a.href=url;a.download=book.title_ar.replace(/[\\/:*?"<>|]/g,'_')+'.pdf';a.click();setTimeout(()=>URL.revokeObjectURL(url),30000);
    }catch(e){setError(e instanceof Error?e.message:'تعذر تنزيل الكتاب');}finally{setBusy(false);}
  }
  async function remove(book:Book){
    if(busy||!window.confirm('هل تريد حذف الكتاب من مكتبة المدرسة؟'))return;
    setBusy(true);setError('');setNotice('');
    try{const res=await apiFetch<{message_ar:string}>('/school-library/books/'+encodeURIComponent(book.id),{method:'DELETE'});setNotice(res.message_ar);await refresh();}
    catch(e){setError(e instanceof Error?e.message:'تعذر حذف الكتاب');}finally{setBusy(false);}
  }
  const visible=books.filter(b=>(!filter||filter===b.grade_code)&&(!search||(b.title_ar+' '+b.subject_ar).includes(search.trim())));
  return <section className="teds-panel p-5 md:p-7 space-y-5" id="school-library">
    <div className="flex flex-wrap justify-between gap-3 items-center">
      <div><p className="text-sm font-bold text-[#087568]">الموارد التعليمية • مدرستك</p><h3 className="text-2xl font-extrabold text-[#0B2D5B]">المكتبة الإلكترونية</h3><p className="text-sm text-slate-600 mt-2">الكتب والمناهج المصنفة بحسب الصف والمادة والفصل الدراسي.</p></div>
      <button type="button" className="teds-primary-button" disabled={busy||loading} onClick={refresh}>تحديث المكتبة</button>
    </div>
    {manage&&<form onSubmit={upload} className="bg-slate-50 border rounded-xl p-4 space-y-3">
      <h4 className="font-bold text-[#0B2D5B]">إضافة كتاب PDF</h4>
      <div className="grid md:grid-cols-2 gap-3">
        <label className="text-sm font-bold">عنوان الكتاب<input className="block w-full border rounded-lg p-2 mt-1" name="title" required maxLength={250}/></label>
        <label className="text-sm font-bold">المادة<input className="block w-full border rounded-lg p-2 mt-1" name="subject" required maxLength={150}/></label>
        <label className="text-sm font-bold">الصف<select name="grade" required className="block w-full border rounded-lg p-2 mt-1">{grades.map((g,i)=><option key={g} value={g}>الصف {i+1}</option>)}</select></label>
        <label className="text-sm font-bold">الفصل الدراسي<select name="semester" className="block w-full border rounded-lg p-2 mt-1"><option value="1">الأول</option><option value="2">الثاني</option></select></label>
      </div>
      <label className="block text-sm font-bold">ملف الكتاب<input type="file" name="file" accept="application/pdf,.pdf" required className="block w-full mt-2 text-sm"/></label>
      <p className="text-xs text-slate-600">حد التجربة: 5 ميجابايت للملف و100 ميجابايت للمكتبة. ارفع مواد مرخصة للتوزيع فقط.</p>
      <button type="submit" disabled={busy} className="teds-primary-button">حفظ الكتاب</button>
    </form>}
    <div className="grid md:grid-cols-2 gap-3">
      <label className="text-sm font-bold">البحث<input value={search} onChange={e=>setSearch(e.target.value)} className="block w-full border rounded-xl p-3 mt-1" placeholder="اسم الكتاب أو المادة"/></label>
      <label className="text-sm font-bold">تصفية الصف<select value={filter} onChange={e=>setFilter(e.target.value)} className="block w-full border rounded-xl p-3 mt-1"><option value="">جميع الصفوف</option>{grades.map((g,i)=><option key={g} value={g}>الصف {i+1}</option>)}</select></label>
    </div>
    {error&&<p role="alert" className="bg-red-50 text-red-800 rounded-xl p-3">{error}</p>}
    {notice&&<p role="status" className="bg-emerald-50 text-emerald-800 rounded-xl p-3">{notice}</p>}
    {loading?<p role="status">جارٍ تحميل الكتب...</p>:!error&&visible.length===0?<p className="text-slate-600">لا توجد كتب مطابقة.</p>:null}
    <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-3">{visible.map(b=><article key={b.id} className="border rounded-xl overflow-hidden">
      <div className="bg-[#0B2D5B] text-white p-4 border-b-4 border-[#D4AF37]"><p className="text-xs text-blue-100">PDF • الصف {Number(b.grade_code.slice(1))} • الفصل {b.semester}</p><h4 className="text-lg font-bold mt-2 break-words">{b.title_ar}</h4></div>
      <div className="p-4 space-y-3"><p className="text-sm text-slate-700">{b.subject_ar} · {(b.size_bytes/1024/1024).toFixed(2)} MB</p><div className="flex gap-2 flex-wrap"><button type="button" disabled={busy} onClick={()=>download(b)} className="teds-primary-button">تنزيل PDF</button>{manage&&<button type="button" disabled={busy} onClick={()=>remove(b)} className="border rounded-xl px-3 text-sm text-red-700">حذف</button>}</div></div>
    </article>)}</div>
  </section>;
}
