'use client';

import { useEffect, useState } from 'react';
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

  useEffect(() => {
    apiFetch<District[]>('/districts').then(setDistricts).catch(() => {});
    apiFetch<School[]>('/schools').then((data) => {
      setSchools(data);
      if (data.length > 0) setSchoolId(data[0].id);
    }).catch(() => {});
  }, []);

  const filteredSchools = selectedDistrict
    ? schools.filter((s) => s.districtId === selectedDistrict)
    : schools;

  async function handleRegister(e: React.FormEvent) {
    e.preventDefault();
    setFeedback(null);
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
    }
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />

      <main className="max-w-7xl w-full mx-auto px-4 py-8 space-y-8">
        <section className="rounded-2xl bg-gradient-to-l from-[#071E3D] via-[#0B2D5B] to-[#16447A] text-white p-8 border-2 border-[#D4AF37] shadow-xl grid md:grid-cols-3 gap-6 items-center">
          <div className="md:col-span-2 space-y-4">
            <span className="inline-block px-3 py-1 rounded-full bg-[#D4AF37]/20 border border-[#D4AF37] text-[#E8C95A] text-xs font-bold">
              محافظة تعز • المنظومة التعليمية الرقمية الموحدة
            </span>
            <h2 className="text-3xl md:text-4xl font-black leading-snug">
              تعليم رقمي .. <span className="text-[#E8C95A]">لمستقبل أفضل</span>
            </h2>
            <p className="text-slate-200 text-sm md:text-base max-w-2xl">
              منصة رسمية متكاملة تربط مكتب التربية والتعليم بالمحافظة والمديريات الـ 23 والمدارس والمعلمين والطلاب وأولياء الأمور في بيئة آمنة ومعزولة المؤسسات.
            </p>
          </div>
          <div className="bg-white/10 backdrop-blur border border-[#D4AF37]/50 rounded-xl p-4 grid grid-cols-2 gap-3 text-center">
            <div className="bg-[#071E3D]/70 p-3 rounded-lg">
              <div className="text-2xl font-extrabold text-[#E8C95A]">{districts.length || 23}</div>
              <div className="text-xs text-slate-300">مديرية تعليمية</div>
            </div>
            <div className="bg-[#071E3D]/70 p-3 rounded-lg">
              <div className="text-2xl font-extrabold text-[#E8C95A]">{schools.length || 5}</div>
              <div className="text-xs text-slate-300">مدرسة تجريبية مفعّلة</div>
            </div>
            <div className="bg-[#071E3D]/70 p-3 rounded-lg">
              <div className="text-2xl font-extrabold text-[#E8C95A]">700K</div>
              <div className="text-xs text-slate-300">طالب مستهدف</div>
            </div>
            <div className="bg-[#071E3D]/70 p-3 rounded-lg">
              <div className="text-2xl font-extrabold text-[#E8C95A]">1,000</div>
              <div className="text-xs text-slate-300">قاعة بث متزامنة</div>
            </div>
          </div>
        </section>

        <section className="grid md:grid-cols-2 gap-6">
          <div className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
            <div className="flex items-center justify-between border-b pb-3">
              <h3 className="text-lg font-extrabold text-[#0B2D5B]">دليل المديريات والمدارس المفعّلة</h3>
              <span className="text-xs font-bold px-2.5 py-1 rounded-full bg-[#0B2D5B]/10 text-[#0B2D5B]">
                بيانات حية من PostgreSQL
              </span>
            </div>

            <select
              value={selectedDistrict}
              onChange={(e) => setSelectedDistrict(e.target.value)}
              className="w-full border border-slate-300 rounded-lg px-3 py-2.5 text-sm font-semibold"
            >
              <option value="">جميع مديريات محافظة تعز (23 مديرية)</option>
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
                          معتمدة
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
                {schools.map((s) => (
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
                className="w-full py-2.5 rounded-lg bg-[#0B2D5B] text-white font-extrabold text-sm hover:bg-[#071E3D] transition"
              >
                إرسال طلب التسجيل للمدرسة
              </button>
            </form>
          </div>
        </section>
      </main>
    </div>
  );
}
