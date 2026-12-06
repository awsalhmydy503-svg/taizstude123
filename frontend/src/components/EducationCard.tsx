'use client';
import {useRef,useState} from 'react';
import {apiFetch} from '@/lib/api';
type Card={available:boolean;message_ar?:string;role?:string;full_name_ar?:string;education_number?:string;school_name?:string;grade_name?:string;section_name?:string;academic_year?:string;specialization?:string};
export default function EducationCard(){
 const [card,setCard]=useState<Card|null>(null),[busy,setBusy]=useState(false),[error,setError]=useState('');
 const lock=useRef(false);
 async function load(){if(lock.current)return;lock.current=true;setBusy(true);setCard(null);setError('');try{setCard(await apiFetch<Card>('/users/me/education-card',{cache:'no-store'}));}catch(e){setError(e instanceof Error?e.message:'تعذر تحميل البطاقة');}finally{lock.current=false;setBusy(false);}}
 return <section id="education-card" className="teds-panel p-5 space-y-4"><div className="flex flex-wrap gap-3 justify-between items-center"><div><span className="portal-section-kicker">هويتك في المنظومة</span><h3 className="text-2xl font-extrabold text-[#0B2D5B]">بطاقتي التعليمية</h3><p className="text-sm text-slate-600">عرض البيانات الموجودة في سجلك المعتمد فقط.</p></div><button type="button" className="teds-primary-button" disabled={busy} onClick={load}>{busy?'جارٍ التحقق...':'عرض البطاقة'}</button></div>
 {error&&<p role="alert" className="bg-red-50 text-red-800 p-3 rounded-xl">{error}</p>}
 {card&&!card.available&&<p role="status">{card.message_ar}</p>}
 {card?.available&&<div className="max-w-xl mx-auto rounded-2xl p-6 space-y-4 bg-[#0c2542] text-white border-2 border-[#B88B39]"><div className="flex flex-wrap gap-3 items-center border-b border-[#B88B39] pb-3"><img src="/images/taiz-digital-mark.svg" alt="" width="52" height="52"/><div><p className="text-xs text-[#F1D692]">مكتب التربية والتعليم بمحافظة تعز</p><strong>رؤية تعز للتعليم عن بُعد</strong></div></div><h4 className="text-xl font-extrabold break-words">{card.full_name_ar}</h4><p>{card.school_name} • {card.role==='student'?'طالب / طالبة':'معلم / معلمة'}</p><div className="border border-[#B88B39] p-3 rounded-xl"><p className="text-xs text-[#F1D692]">{card.role==='student'?'الرقم التعليمي المسجل':'رقم الموظف المسجل'}</p><strong className="text-lg break-all" dir="ltr">{card.education_number}</strong></div>
 {card.grade_name&&<p>{card.grade_name} • {card.section_name} • {card.academic_year}</p>}{card.specialization&&<p>التخصص: {card.specialization}</p>}<p className="text-xs text-slate-200">عرض شخصي للسجل الحالي، لا يُعد وثيقة رسمية أو بطاقة قابلة للتحقق خارج المنصة.</p></div>}
 </section>;
}
