'use client';

import { useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import {WorkspaceScreen,ServiceLink,openService} from '@/components/ServiceScreen';
import MinisterialHeader from '@/components/MinisterialHeader';
import { apiFetch, publicDirectoryFetch } from '@/lib/api';

interface District {
  id: string;
  code: string;
  nameAr: string;
}

interface School {
  id: string;
  districtId: string;
  ministryCode: string;
  nameAr: string;
  educationStage: string;
  status: string;
}

const portalRoles = [
  {title:'الطالب',label:'رحلتي التعليمية',detail:'جدول الحصص، الواجبات، التدريبات، المكتبة والاختبارات.',icon:'M2 7 12 3l10 4-10 4-10-4ZM5 9v7c4 3 10 3 14 0V9M22 7v8'},
  {title:'المعلم',label:'استوديو التعليم',detail:'إدارة الدروس، الواجبات، بنك الأسئلة وأرشيف المحتوى.',icon:'M3 4h18v13H3z M8 21h8 M12 17v4 M7 9h10 M7 13h6'},
  {title:'ولي الأمر',label:'المتابعة الأسرية',detail:'متابعة الأبناء المرتبطين بالحساب وطلب الربط المدرسي.',icon:'M9 10a3 3 0 1 0 0-6 3 3 0 0 0 0 6 M3 20v-3a6 6 0 0 1 12 0v3 M16 5a3 3 0 0 1 0 6 M21 20v-3a5 5 0 0 0-4-5'},
  {title:'مدير المدرسة',label:'الإدارة المدرسية',detail:'الشعب والجدول وطلبات الالتحاق والتقارير المدرسية.',icon:'M3 10l9-7 9 7 M5 9v12h14V9 M10 21v-7h4v7'},
  {title:'الموجّه التربوي',label:'الإشراف والتقييم',detail:'بطاقات التقييم والزيارات ومؤشرات التعليم.',icon:'M6 4h12v17H6z M9 8h6 M9 12l2 2 4-4 M9 17h6'},
  {title:'إدارة المكتب',label:'القيادة والتشغيل',detail:'إدارة المدارس والمديريات والمؤشرات ضمن الصلاحية.',icon:'M3 9l9-6 9 6H3z M5 11v7 M10 11v7 M14 11v7 M19 11v7 M3 21h18'},
] as const;

function validRegistration(school:School|undefined,grade:string,name:string,phone:string,guardian:string){
 if(!school||school.status!=='active'||!/^G(0[1-9]|1[0-2])$/.test(grade))return false;
 const n=Number(grade.slice(1));
 if(!(school.educationStage==='combined'||(school.educationStage==='basic'&&n<=9)||(school.educationStage==='secondary'&&n>=10)))return false;
 return name.trim().length>0&&name.trim().length<=250&&phone.trim().length>0&&phone.trim().length<=30&&guardian.trim().length<=250;
}
export default function HomePage() {
  const [districts, setDistricts] = useState<District[]>([]);
  const [schools, setSchools] = useState<School[]>([]);
  const [search,setSearch]=useState('');
  const [selectedDistrict, setSelectedDistrict] = useState<string>('');
  const [fullNameAr, setFullNameAr] = useState('');
  const [schoolId, setSchoolId] = useState('');
  const [phone, setPhone] = useState('');
  const [gradeCode, setGradeCode] = useState('');
  const [guardianName, setGuardianName] = useState('');
  const [feedback, setFeedback] = useState<string | null>(null);
  const [directoryState, setDirectoryState] = useState<'loading' | 'ready' | 'error'>('loading');
  const [submitting, setSubmitting] = useState(false);

  const loadLock=useRef(false),submitLock=useRef(false),version=useRef(0);
  const [feedbackError,setFeedbackError]=useState(false);
  async function loadDirectory(){
    const current=++version.current;
    loadLock.current=true;setDirectoryState('loading');setDistricts([]);setSchools([]);
    try{
      const [d,s]=await Promise.all([publicDirectoryFetch<District[]>('/districts'),publicDirectoryFetch<School[]>('/schools')]);
      if(current!==version.current)return;
      setDistricts(d);setSchools(s);setSchoolId('');setGradeCode('');
      setSelectedDistrict(prev=>d.some(x=>x.id===prev)?prev:'');
      setDirectoryState('ready');
    }catch{if(current===version.current){setSchoolId('');setGradeCode('');setDirectoryState('error');}}
    finally{if(current===version.current)loadLock.current=false;}
  }
  useEffect(()=>{void loadDirectory();return()=>{version.current++;loadLock.current=false;};},[]);

  const availableSchools=schools.filter(s=>s.status==='active'&&(!selectedDistrict||s.districtId===selectedDistrict));
  const filteredSchools=availableSchools.filter(s=>!search.trim()||s.nameAr.includes(search.trim())||s.ministryCode.toLowerCase().includes(search.trim().toLowerCase()));
  const chosenSchool=availableSchools.find(s=>s.id===schoolId);
  const grades=Array.from({length:12},(_,i)=>i+1).filter(n=>!chosenSchool||chosenSchool.educationStage==='combined'||(chosenSchool.educationStage==='basic'&&n<=9)||(chosenSchool.educationStage==='secondary'&&n>=10));

  async function handleRegister(e: React.FormEvent) {
    e.preventDefault();
    if(submitLock.current||loadLock.current||submitting||directoryState!=='ready')return;
    setFeedback(null);setFeedbackError(false);
    if(!validRegistration(chosenSchool,gradeCode,fullNameAr,phone,guardianName)){setFeedbackError(true);setFeedback('تحقق من المدرسة والصف وبيانات التسجيل المطلوبة.');return;}
    submitLock.current=true;setSubmitting(true);
    try {
      const res = await apiFetch<{ message_ar: string }>('/enrollment-requests', {
        method: 'POST',
        body: JSON.stringify({
          schoolId,
          fullNameAr:fullNameAr.trim(),
          phone:phone.trim(),
          requestedGradeCode: gradeCode,
          guardianNameAr: guardianName.trim(),
        }),
      });
      setFeedback(res.message_ar);
      setFullNameAr('');
      setPhone('');
      setGuardianName('');
    } catch (err: unknown) {
      setFeedbackError(true);setFeedback((err instanceof Error?err.message:'تعذر تأكيد إرسال الطلب')+' — تحقق مع المدرسة من حالة الطلب قبل إعادة إرساله.');
    } finally {
      submitLock.current=false;setSubmitting(false);
    }
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />

      <main id="main-content" className="teds-public-content portal-home space-y-8">
        <nav className="teds-public-jump" aria-label="أقسام الصفحة الرئيسية"><ServiceLink className="teds-shortcut" service="workspace-overview">الرئيسية</ServiceLink><ServiceLink className="teds-shortcut" service="student-registration">الالتحاق المدرسي</ServiceLink><ServiceLink className="teds-shortcut"  service="role-guide">دليل المستخدمين</ServiceLink><ServiceLink className="teds-shortcut"  service="project-vision">رؤية المشروع</ServiceLink><ServiceLink className="teds-shortcut"  service="main-portals">البوابات التعليمية</ServiceLink><ServiceLink className="teds-shortcut"  service="operational-data">بيانات التشغيل</ServiceLink><ServiceLink className="teds-shortcut"  service="schools-directory">دليل المدارس والتسجيل</ServiceLink></nav>
<WorkspaceScreen id="workspace-overview">        <section className="teds-hero portal-cover">
          <div className="space-y-5 relative z-10">
            <p className="portal-hero-kicker"><span className="portal-diamond" aria-hidden="true"/>مكتب التربية والتعليم • محافظة تعز</p>
            <h2 className="text-3xl md:text-5xl font-extrabold leading-tight">رؤية تعز<br /><span className="text-[#F3D778]">للتعليم عن بُعد</span></h2>
            <p className="text-blue-50 max-w-xl leading-8">ادخل إلى حسابك لمتابعة يومك الدراسي، أو ابحث عن مدرستك وقدّم طلب التحاق.</p>
            <div className="flex flex-wrap gap-3"><Link href="/login" className="teds-gold-button">الدخول الموحد إلى حسابك</Link><ServiceLink  service="schools-directory" className="teds-hero-secondary">ابحث عن مدرستك</ServiceLink></div>
          </div>
          <div className="teds-hero-art" aria-hidden="true">
            <div className="teds-brand-hero"><div className="portal-seal"><div className="portal-seal-inner"><img src="/images/taiz-digital-mark.svg" alt="" className="w-32 lg:w-40 h-auto"/></div></div><p className="portal-seal-caption">رؤية تعز للتعليم عن بُعد</p><p className="text-xs tracking-widest text-[#F3D778]" dir="ltr">TAIZ DIGITAL EDUCATION</p></div>
          </div>
        </section></WorkspaceScreen>

<WorkspaceScreen id="about" title="عن المنصة">        <section id="about" aria-labelledby="about-title" className="portal-about">
          <h2 id="about-title">عن المنصة</h2>
          <p>تربط رؤية تعز الطالب بمدرسته عندما يتعذّر الحضور إلى الفصل. يجد الطالب جدول حصصه وواجباته، ويشارك المعلم دروسه ويتابع أعمال طلابه، ويطّلع ولي الأمر على نتائج أبنائه بعد ربط حسابه بهم.</p>
          <p>تراجع المدرسة طلبات الالتحاق، ويتابع الموجّه ومكتب التربية سير التعليم في المدارس التابعة لهما.</p>
        </section></WorkspaceScreen>
<WorkspaceScreen id="role-guide" title="دليل المستخدمين">        <section id="role-guide" className="portal-role-guide" aria-labelledby="role-guide-title">
          <div className="portal-section-title"><span className="portal-section-kicker">لكل مستخدم مساحة عمل</span><h2 id="role-guide-title">تعرّف على بوابتك</h2><p>تظهر لك الخدمات المرتبطة بصلاحيات حسابك بعد تسجيل الدخول الموحد.</p></div>
          <div className="portal-role-grid">
            {portalRoles.map(role=><article className="portal-role-card" key={role.title}>
              <span className="portal-role-icon" aria-hidden="true"><svg viewBox="0 0 24 24" width="27" height="27" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round"><path d={role.icon}/></svg></span>
              <div><span className="portal-role-type">{role.title}</span><h3>{role.label}</h3><p>{role.detail}</p></div>
            </article>)}
          </div>
          <div className="portal-role-action"><Link href="/login" className="teds-primary-button">الدخول إلى حسابك</Link><p>يحدد النظام بوابتك وفق الدور المعتمد، دون الحاجة لاختيار صلاحية يدوياً.</p></div>
        </section></WorkspaceScreen>
<WorkspaceScreen id="project-vision" title="رؤية المشروع">        <section id="project-vision" aria-label="رؤية المشروع" className="teds-strategy"><div className="md:col-span-4"><p className="text-xs font-bold text-[#087568]">نطاق المشروع المستهدف</p><h3 className="text-2xl font-extrabold text-[#0B2D5B]">التعليم الأساسي والثانوي في تعز</h3></div>{[['1,142,000','طالب وطالبة'],['16,000','معلم ومعلمة'],['750+','مدرسة'],['12','مستوى دراسياً']].map(([n,label])=><article key={label} className="teds-stat"><strong>{n}</strong><span>{label}</span></article>)}</section></WorkspaceScreen>
<WorkspaceScreen id="main-portals" title="البوابات التعليمية">        <section id="main-portals" aria-label="البوابات الرئيسية" className="grid md:grid-cols-2 gap-5">
          <article className="teds-panel portal-gate portal-gate-primary p-6 md:p-8 space-y-4">
            <p className="text-sm font-bold text-[#087568]">البوابة الأولى • إدارة وتشغيل</p>
            <h3 className="text-2xl font-extrabold text-[#0B2D5B]">إدارة وتحكم منصات المدارس</h3>
            <p className="text-slate-600 leading-7">المركز الرئيسي لإدارة المدارس والمديريات ومتابعة العملية التعليمية، مع تطوير منصات مدرسية مستقلة ضمن المنظومة المركزية.</p>
            <Link href="/login" className="teds-primary-button">الدخول إلى المنظومة</Link>
            <ServiceLink  service="schools-directory" className="block text-sm font-bold text-[#0B2D5B] underline underline-offset-4">دليل المدارس والتسجيل</ServiceLink>
          </article>
          <article className="teds-panel portal-gate portal-gate-future p-6 md:p-8 space-y-4">
            <p className="text-sm font-bold text-slate-600">البوابة الثانية • مرحلة مستقبلية</p>
            <h3 className="text-2xl font-extrabold text-[#0B2D5B]">منصة التعليم الإلكتروني الشاملة</h3>
            <p className="text-slate-600 leading-7">مساحة مخصصة للمنصة التعليمية الشاملة لجميع المراحل. لم يتم تفعيلها بعد، وفق خطة التطوير المرحلية.</p>
            <p className="text-sm text-slate-600 border border-slate-200 rounded-xl p-3">غير متاحة حالياً — قيد التخطيط</p>
          </article>
        </section></WorkspaceScreen>

<WorkspaceScreen id="operational-data" title="بيانات التشغيل">        <section id="operational-data" aria-label="البيانات التشغيلية" className="grid grid-cols-2 gap-4">
          <div className="teds-panel p-5"><p className="text-sm text-slate-600">المديريات المسجلة</p><p className="text-3xl font-extrabold text-[#0B2D5B] mt-2">{directoryState === 'ready' ? districts.length : '—'}</p></div>
          <div className="teds-panel p-5"><p className="text-sm text-slate-600">المدارس المسجلة</p><p className="text-3xl font-extrabold text-[#0B2D5B] mt-2">{directoryState === 'ready' ? schools.length : '—'}</p></div>
          {directoryState === 'error' && <p role="alert" className="col-span-2 rounded-xl border border-amber-300 bg-amber-50 p-4 text-amber-900">تعذر الاتصال بخدمات دليل المدارس. لا يمكن عرض بيانات تشغيلية أو تسجيل طلب جديد حتى عودة الاتصال. <button type="button" className="teds-shortcut mt-2" onClick={()=>{if(!loadLock.current&&!submitLock.current)void loadDirectory();}}>إعادة المحاولة</button></p>}
          {directoryState === 'loading' && <p role="status" className="col-span-2 text-slate-600 text-sm">جارٍ تحميل دليل المدارس...</p>}
        </section></WorkspaceScreen>

<div className="space-y-4">
<WorkspaceScreen id="schools-directory" title="دليل المدارس">          <div className="teds-directory-panel teds-panel p-6 space-y-4">
            <div className="teds-directory-heading flex items-center justify-between border-b pb-3">
              <h3 className="text-lg font-extrabold text-[#0B2D5B]">دليل المديريات والمدارس المفعّلة</h3>
              <span className="text-xs font-bold px-2.5 py-1 rounded-full bg-[#0B2D5B]/10 text-[#0B2D5B]">
                {directoryState === 'ready' ? 'متصل بالدليل' : 'البيانات غير متاحة بعد'}
              </span>
            </div>

            <select
              aria-label="تصفية المدارس حسب المديرية"
              disabled={directoryState!=='ready'||submitting}
              value={selectedDistrict}
              onChange={(e) => {
                const district = e.target.value;
                setSelectedDistrict(district);
                setSchoolId('');setGradeCode('');
              }}
              className="w-full border border-slate-300 rounded-lg px-3 py-2.5 text-sm font-semibold"
            >
              <option value="">جميع المديريات</option>
              {districts.map((d) => (
                <option key={d.id} value={d.id}>
                  مديرية {d.nameAr} ({d.code})
                </option>
              ))}
            </select>

            <label className="block text-sm font-bold">ابحث باسم المدرسة أو رمزها<input disabled={directoryState!=='ready'||submitting} value={search} onChange={e=>setSearch(e.target.value)} className="w-full border rounded-lg px-3 py-2 mt-1" placeholder="اسم المدرسة أو الرمز الوزاري"/></label>
            <p className="text-xs text-slate-600">{directoryState==="ready"?filteredSchools.length+" مدرسة نشطة مطابقة":"—"}</p>
            {directoryState==='ready'&&filteredSchools.length===0&&<p role="status" className="text-sm text-slate-600">لا توجد مدارس مطابقة للبحث.</p>}
            <div className="overflow-x-auto border rounded-lg max-h-72">
              <table className="w-full text-sm text-right">
                <thead className="bg-[#0B2D5B] text-white">
                  <tr>
                    <th className="p-2.5">الرمز</th>
                    <th className="p-2.5">المدرسة</th>
                    <th className="p-2.5">الحالة</th><th className="p-2.5">التسجيل</th>
                  </tr>
                </thead>
                <tbody>
                  {filteredSchools.map((s) => (
                    <tr key={s.id} className="border-b even:bg-slate-50">
                      <td className="p-2.5 font-mono text-xs">{s.ministryCode}</td>
                      <td className="p-2.5 font-bold">{s.nameAr}</td>
                      <td className="p-2.5">
                        <span className="px-2 py-0.5 rounded-full text-xs font-bold bg-[#168578]/15 text-[#168578]">
                          {s.status === "active" ? "نشطة" : s.status}
                        </span>
                      </td><td className="p-2.5"><button type="button" disabled={submitting||directoryState!=='ready'} className="teds-shortcut" aria-label={'اختيار '+s.nameAr+' للتسجيل'} onClick={()=>{if(!submitLock.current&&!loadLock.current){setSchoolId(s.id);setGradeCode('');setFeedback(null);openService('student-registration');}}}>اختيار</button></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div></WorkspaceScreen>

<WorkspaceScreen id="student-registration" title="الالتحاق المدرسي">          <div id="student-registration" className="teds-directory-panel teds-panel p-6 space-y-4">
            <div className="teds-directory-heading flex items-center justify-between border-b pb-3">
              <h3 className="text-lg font-extrabold text-[#0B2D5B]">التسجيل الذاتي للطلاب</h3>
              <span className="text-xs font-bold px-2.5 py-1 rounded-full bg-amber-100 text-amber-800">
                يُحال لاعتماد المدرسة
              </span>
            </div>

            {feedback && (
              <div role={feedbackError?'alert':'status'} className={'p-3 rounded-lg border text-sm font-bold '+(feedbackError?'bg-red-50 border-red-300 text-red-800':'bg-emerald-50 border-emerald-300 text-emerald-800')}>
                {feedback}
              </div>
            )}

            <form onSubmit={handleRegister} className="space-y-3">
              <fieldset disabled={submitting||directoryState!=='ready'} className="space-y-3 min-w-0">
              <input
                type="text"
                required
                value={fullNameAr}
                onChange={(e) => setFullNameAr(e.target.value)}
                aria-label="اسم الطالب الرباعي الكامل"
                maxLength={250}
                placeholder="اسم الطالب الرباعي الكامل"
                className="w-full border border-slate-300 rounded-lg px-3 py-2.5 text-sm"
              />
              <select
                required
                aria-label="مدرسة التسجيل"
                value={schoolId}
                onChange={(e) => {setSchoolId(e.target.value);setGradeCode('');}}
                className="w-full border border-slate-300 rounded-lg px-3 py-2.5 text-sm"
              >
                <option value="">اختر المدرسة</option>
                {availableSchools.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.nameAr} ({s.ministryCode})
                  </option>
                ))}
              </select>
              <div className="teds-registration-fields grid grid-cols-2 gap-3">
                <select
                  aria-label="الصف الدراسي" required disabled={!chosenSchool}
                  value={gradeCode}
                  onChange={(e) => setGradeCode(e.target.value)}
                  className="border border-slate-300 rounded-lg px-3 py-2.5 text-sm"
                >
                  <option value="">اختر الصف</option>
                  {grades.map(n=><option key={n} value={'G'+String(n).padStart(2,'0')}>{n<=9?'الصف '+n+' الأساسي':'الصف '+(n-9)+' الثانوي'}</option>)}
                </select>
                <input
                  type="tel"
                  required
                  value={phone}
                  onChange={(e) => setPhone(e.target.value)}
                  aria-label="رقم الهاتف" dir="ltr" autoComplete="tel"
                  maxLength={30}
                  placeholder="رقم الهاتف (77xxxxxxx)"
                  className="border border-slate-300 rounded-lg px-3 py-2.5 text-sm"
                />
              </div>
              <input
                type="text"
                value={guardianName}
                onChange={(e) => setGuardianName(e.target.value)}
                aria-label="اسم ولي الأمر"
                maxLength={250}
                placeholder="اسم ولي الأمر (لربط الحساب الأسري بعد التحقق)"
                className="w-full border border-slate-300 rounded-lg px-3 py-2.5 text-sm"
              />
              </fieldset>
              <button
                type="submit"
                disabled={directoryState!=='ready'||submitting||!validRegistration(chosenSchool,gradeCode,fullNameAr,phone,guardianName)}
                className="teds-primary-button w-full"
              >
                {submitting ? 'جارٍ الإرسال...' : 'إرسال طلب التسجيل للمدرسة'}
              </button>
            </form>
          </div></WorkspaceScreen>
</div>
<WorkspaceScreen id="portal-help" title="المساعدة">      <section id="portal-help" className="portal-help" aria-labelledby="portal-help-title">
          <div className="portal-section-title"><span className="portal-section-kicker">مساعدة المستخدم</span><h2 id="portal-help-title">كيف أبدأ؟</h2></div>
          <details><summary>كيف أسجل طالباً جديداً؟</summary><p>ابحث عن المدرسة النشطة، ثم اختر المدرسة والصف وأرسل طلب الالتحاق. يُحال الطلب إلى إدارة المدرسة للمراجعة.</p><ServiceLink  service="student-registration" className="portal-help-link">فتح استمارة الالتحاق</ServiceLink></details>
          <details><summary>كيف أدخل إلى بوابتي؟</summary><p>استخدم بيانات حسابك المعتمد ورمز المصادقة الثنائية عند طلبه. يوجّهك النظام إلى بوابة دورك.</p><Link href="/login" className="portal-help-link">فتح تسجيل الدخول</Link></details>
          <details><summary>ماذا أفعل إذا لم تظهر المدارس؟</summary><p>تحقق من الاتصال وأعد تحميل الدليل من رسالة الحالة. إذا استمر التعذر، تواصل مع إدارة مدرستك قبل إعادة تقديم أي طلب.</p><ServiceLink  service="schools-directory" className="portal-help-link">دليل المدارس</ServiceLink></details>
        </section></WorkspaceScreen>
      </main>
      <footer className="bg-[#0B2D5B] text-white text-center p-6 border-t-4 border-[#D4AF37]">
        <a href="#main-content" className="font-bold underline underline-offset-4">العودة إلى أعلى الصفحة</a>
        <p className="text-sm text-blue-100 mt-2">مكتب التربية والتعليم بمحافظة تعز — الإدارة العامة للمنصة الإلكترونية</p>
      </footer>
    </div>
  );
}
