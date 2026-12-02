'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import MinisterialHeader from '@/components/MinisterialHeader';
import { apiFetch } from '@/lib/api';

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

export default function HomePage() {
  const [districts, setDistricts] = useState<District[]>([]);
  const [schools, setSchools] = useState<School[]>([]);
  const [selectedDistrict, setSelectedDistrict] = useState<string>('');
  const [fullNameAr, setFullNameAr] = useState('');
  const [schoolId, setSchoolId] = useState('');
  const [phone, setPhone] = useState('');
  const [gradeCode, setGradeCode] = useState('G09');
  const [guardianName, setGuardianName] = useState('');
  const [feedback, setFeedback] = useState<string | null>(null);
  const [directoryState, setDirectoryState] = useState<'loading' | 'ready' | 'error'>('loading');
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    let active = true;
    Promise.all([apiFetch<District[]>('/districts'), apiFetch<School[]>('/schools')])
      .then(([d, s]) => {
        if (!active) return;
        setDistricts(d);
        setSchools(s);
        setSchoolId(s[0]?.id || '');
        setDirectoryState('ready');
      }).catch(() => { if (active) setDirectoryState('error'); });
    return () => { active = false; };
  }, []);

  const filteredSchools = selectedDistrict
    ? schools.filter((s) => s.districtId === selectedDistrict)
    : schools;

  async function handleRegister(e: React.FormEvent) {
    e.preventDefault();
    setFeedback(null);
    if (!schoolId || submitting) return;
    setSubmitting(true);
    try {
      const res = await apiFetch<{ message_ar: string }>('/enrollment-requests', {
        method: 'POST',
        body: JSON.stringify({
          schoolId,
          fullNameAr,
          phone,
          requestedGradeCode: gradeCode,
          guardianNameAr: guardianName,
        }),
      });
      setFeedback(res.message_ar);
      setFullNameAr('');
      setPhone('');
      setGuardianName('');
    } catch (err: unknown) {
      setFeedback(err instanceof Error ? err.message : 'تعذر إرسال الطلب');
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />

      <main className="max-w-7xl w-full mx-auto px-4 py-8 space-y-8">
        <section className="teds-hero">
          <div className="space-y-5 relative z-10">
            <p className="text-sm font-bold text-[#F3D778]">مكتب التربية والتعليم • محافظة تعز</p>
            <h2 className="text-3xl md:text-5xl font-extrabold leading-tight">تعليم رقمي<br /><span className="text-[#F3D778]">لمستقبل أفضل</span></h2>
            <p className="text-blue-50 max-w-xl leading-8">الإدارة العامة للمنصة الإلكترونية — منظومة موحدة لإدارة المدارس الرقمية، ودعم استمرارية التعليم والتعلم في جميع المراحل.</p>
            <Link href="/login" className="teds-gold-button">الدخول الموحد إلى حسابك</Link>
          </div>
          <div className="teds-hero-art" aria-hidden="true">
            <svg viewBox="0 0 300 240" fill="none" className="w-full max-w-xs mx-auto">
              <circle cx="150" cy="120" r="104" stroke="#D4AF37" strokeOpacity=".5" strokeWidth="1"/>
              <circle cx="150" cy="120" r="87" fill="white" fillOpacity=".06"/>
              <path d="M150 168C120 140 83 138 48 145V74C87 65 121 76 150 100C179 76 213 65 252 74V145C217 138 180 140 150 168Z" fill="#F8FAFC" stroke="#D4AF37" strokeWidth="4" strokeLinejoin="round"/>
              <path d="M150 100V168M67 94C91 91 117 100 133 112M67 113C91 110 117 119 133 131M167 112C184 100 209 91 233 94M167 131C184 119 209 110 233 113" stroke="#0B2D5B" strokeWidth="3" strokeLinecap="round"/>
              <path d="M48 160C89 152 122 157 150 181C178 157 211 152 252 160" stroke="#D4AF37" strokeWidth="5" strokeLinecap="round"/>
              <path d="M150 30L157 47L175 50L162 62L165 80L150 71L135 80L138 62L125 50L143 47Z" fill="#D4AF37"/>
            </svg>
          </div>
        </section>

        <section aria-label="البوابات الرئيسية" className="grid md:grid-cols-2 gap-5">
          <article className="teds-panel p-6 md:p-8 space-y-4 border-t-4 border-t-[#16A085]">
            <p className="text-sm font-bold text-[#087568]">البوابة الأولى • إدارة وتشغيل</p>
            <h3 className="text-2xl font-extrabold text-[#0B2D5B]">إدارة وتحكم منصات المدارس</h3>
            <p className="text-slate-600 leading-7">المركز الرئيسي لإدارة المدارس والمديريات ومتابعة العملية التعليمية، مع تطوير منصات مدرسية مستقلة ضمن المنظومة المركزية.</p>
            <Link href="/login" className="teds-primary-button">الدخول إلى المنظومة</Link>
            <a href="#schools-directory" className="block text-sm font-bold text-[#0B2D5B] underline underline-offset-4">دليل المدارس والتسجيل</a>
          </article>
          <article className="teds-panel p-6 md:p-8 space-y-4 border-t-4 border-t-[#D4AF37]">
            <p className="text-sm font-bold text-slate-600">البوابة الثانية • مرحلة مستقبلية</p>
            <h3 className="text-2xl font-extrabold text-[#0B2D5B]">منصة التعليم الإلكتروني الشاملة</h3>
            <p className="text-slate-600 leading-7">مساحة مخصصة للمنصة التعليمية الشاملة لجميع المراحل. لم يتم تفعيلها بعد، وفق خطة التطوير المرحلية.</p>
            <p className="text-sm text-slate-600 border border-slate-200 rounded-xl p-3">غير متاحة حالياً — قيد التخطيط</p>
          </article>
        </section>

        <section aria-label="البيانات التشغيلية" className="grid grid-cols-2 gap-4">
          <div className="teds-panel p-5"><p className="text-sm text-slate-600">المديريات المسجلة</p><p className="text-3xl font-extrabold text-[#0B2D5B] mt-2">{directoryState === 'ready' ? districts.length : '—'}</p></div>
          <div className="teds-panel p-5"><p className="text-sm text-slate-600">المدارس المسجلة</p><p className="text-3xl font-extrabold text-[#0B2D5B] mt-2">{directoryState === 'ready' ? schools.length : '—'}</p></div>
          {directoryState === 'error' && <p role="alert" className="col-span-2 rounded-xl border border-amber-300 bg-amber-50 p-4 text-amber-900">تعذر الاتصال بخدمات دليل المدارس. لا يمكن عرض بيانات تشغيلية أو تسجيل طلب جديد حتى عودة الاتصال.</p>}
          {directoryState === 'loading' && <p role="status" className="col-span-2 text-slate-600 text-sm">جارٍ تحميل دليل المدارس...</p>}
        </section>

        <section id="schools-directory" className="grid md:grid-cols-2 gap-6 scroll-mt-40">
          <div className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
            <div className="flex items-center justify-between border-b pb-3">
              <h3 className="text-lg font-extrabold text-[#0B2D5B]">دليل المديريات والمدارس المفعّلة</h3>
              <span className="text-xs font-bold px-2.5 py-1 rounded-full bg-[#0B2D5B]/10 text-[#0B2D5B]">
                {directoryState === 'ready' ? 'متصل بالدليل' : 'البيانات غير متاحة بعد'}
              </span>
            </div>

            <select
              value={selectedDistrict}
              onChange={(e) => {
                const district = e.target.value;
                setSelectedDistrict(district);
                setSchoolId(schools.find(s => !district || s.districtId === district)?.id || '');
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

            <div className="overflow-x-auto border rounded-lg max-h-72">
              <table className="w-full text-sm text-right">
                <thead className="bg-[#0B2D5B] text-white">
                  <tr>
                    <th className="p-2.5">الرمز</th>
                    <th className="p-2.5">المدرسة</th>
                    <th className="p-2.5">الحالة</th>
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
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          <div className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
            <div className="flex items-center justify-between border-b pb-3">
              <h3 className="text-lg font-extrabold text-[#0B2D5B]">التسجيل الذاتي للطلاب</h3>
              <span className="text-xs font-bold px-2.5 py-1 rounded-full bg-amber-100 text-amber-800">
                يُحال لاعتماد المدرسة
              </span>
            </div>

            {feedback && (
              <div className="p-3 rounded-lg bg-[#168578]/15 border border-[#168578] text-[#168578] text-sm font-bold">
                {feedback}
              </div>
            )}

            <form onSubmit={handleRegister} className="space-y-3">
              <input
                type="text"
                required
                value={fullNameAr}
                onChange={(e) => setFullNameAr(e.target.value)}
                placeholder="اسم الطالب الرباعي الكامل"
                className="w-full border border-slate-300 rounded-lg px-3 py-2.5 text-sm"
              />
              <select
                required
                value={schoolId}
                onChange={(e) => setSchoolId(e.target.value)}
                className="w-full border border-slate-300 rounded-lg px-3 py-2.5 text-sm"
              >
                {filteredSchools.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.nameAr} ({s.ministryCode})
                  </option>
                ))}
              </select>
              <div className="grid grid-cols-2 gap-3">
                <select
                  value={gradeCode}
                  onChange={(e) => setGradeCode(e.target.value)}
                  className="border border-slate-300 rounded-lg px-3 py-2.5 text-sm"
                >
                  {Array.from({ length: 6 }, (_, i) => (
                    <option key={i + 1} value={`G0${i + 1}`}>الصف {i + 1} الأساسي</option>
                  ))}
                  <option value="G07">الصف السابع الأساسي</option>
                  <option value="G08">الصف الثامن الأساسي</option>
                  <option value="G09">الصف التاسع الأساسي</option>
                  <option value="G10">الصف الأول الثانوي</option>
                  <option value="G11">الصف الثاني الثانوي</option>
                  <option value="G12">الصف الثالث الثانوي</option>
                </select>
                <input
                  type="tel"
                  required
                  value={phone}
                  onChange={(e) => setPhone(e.target.value)}
                  placeholder="رقم الهاتف (77xxxxxxx)"
                  className="border border-slate-300 rounded-lg px-3 py-2.5 text-sm"
                />
              </div>
              <input
                type="text"
                value={guardianName}
                onChange={(e) => setGuardianName(e.target.value)}
                placeholder="اسم ولي الأمر (لربط الحساب الأسري بعد التحقق)"
                className="w-full border border-slate-300 rounded-lg px-3 py-2.5 text-sm"
              />
              <button
                type="submit"
                disabled={directoryState !== 'ready' || !schoolId || submitting}
                className="w-full py-2.5 rounded-lg bg-[#0B2D5B] text-white font-extrabold text-sm hover:bg-[#071E3D] transition"
              >
                {submitting ? 'جارٍ الإرسال...' : 'إرسال طلب التسجيل للمدرسة'}
              </button>
            </form>
          </div>
        </section>
      </main>
      <footer className="bg-[#0B2D5B] text-white text-center p-6 border-t-4 border-[#D4AF37]">
        <p className="font-bold">معاً .. نبني جيلاً متعلماً ومبدعاً</p>
        <p className="text-sm text-blue-100 mt-2">مكتب التربية والتعليم بمحافظة تعز — الإدارة العامة للمنصة الإلكترونية</p>
      </footer>
    </div>
  );
}
