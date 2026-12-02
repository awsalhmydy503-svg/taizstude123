'use client';

import { useEffect, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import { apiFetch } from '@/lib/api';
import PlatformRegistry from '@/components/PlatformRegistry';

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
  schoolType: string;
  educationStage: string;
  status: string;
}

interface AuditLog {
  id: string;
  actor_username: string;
  action_code: string;
  target_table: string;
  details: string;
  created_at: string;
}

export default function CentralDashboardPage() {
  const [districts, setDistricts] = useState<District[]>([]);
  const [schools, setSchools] = useState<School[]>([]);
  const [logs, setLogs] = useState<AuditLog[]>([]);
  const [districtId, setDistrictId] = useState('');
  const [ministryCode, setMinistryCode] = useState('');
  const [nameAr, setNameAr] = useState('');
  const [schoolType, setSchoolType] = useState('public');
  const [educationStage, setEducationStage] = useState('combined');
  const [msg, setMsg] = useState<string | null>(null);

  async function loadAll() {
    try {
      const [dList, sList] = await Promise.all([
        apiFetch<District[]>('/districts'),
        apiFetch<School[]>('/schools'),
      ]);
      setDistricts(dList);
      if (dList.length > 0 && !districtId) setDistrictId(dList[0].id);
      setSchools(sList);
      const aList = await apiFetch<AuditLog[]>('/audit-logs').catch(() => []);
      setLogs(aList);
    } catch (err: unknown) {
      setMsg(err instanceof Error ? err.message : 'تعذر تحميل بيانات الإدارة المركزية');
    }
  }

  useEffect(() => {
    loadAll();
  }, []);

  async function handleAddSchool(e: React.FormEvent) {
    e.preventDefault();
    setMsg(null);
    try {
      await apiFetch('/schools', {
        method: 'POST',
        body: JSON.stringify({
          districtId,
          ministryCode,
          nameAr,
          schoolType,
          educationStage,
        }),
      });
      setMsg('تم تسجيل المدرسة وتهيئة مساحاتها؛ حدّث سجل المنصات لعرضها');
      setMinistryCode('');
      setNameAr('');
      loadAll();
    } catch (err: unknown) {
      setMsg(err instanceof Error ? err.message : 'يرجى تسجيل الدخول بحساب الإدارة العليا أو مدير المديرية');
    }
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main className="max-w-7xl w-full mx-auto px-4 py-8 space-y-6">
        <div className="bg-gradient-to-l from-[#071E3D] to-[#0B2D5B] text-white rounded-2xl p-6 border-2 border-[#D4AF37] flex flex-wrap justify-between items-center gap-4">
          <div>
            <span className="text-xs font-bold text-[#E8C95A]">الإدارة العامة للمنصة الإلكترونية • البوابة الأولى</span>
            <h2 className="text-2xl font-extrabold mt-1">مركز القيادة والتحكم بمنصات المدارس</h2>
          </div>
          <div className="flex gap-3 text-center">
            <div className="bg-white/10 px-4 py-2 rounded-xl border border-[#D4AF37]/50">
              <div className="text-xl font-extrabold text-[#E8C95A]">{districts.length}</div>
              <div className="text-[11px] text-slate-200">مديرية</div>
            </div>
            <div className="bg-white/10 px-4 py-2 rounded-xl border border-emerald-400/50">
              <div className="text-xl font-extrabold text-emerald-300">{schools.length}</div>
              <div className="text-[11px] text-slate-200">مدرسة</div>
            </div>
          </div>
        </div>

        {msg && (
          <div className="p-3 rounded-lg bg-emerald-50 border border-emerald-400 text-emerald-900 text-sm font-bold">
            {msg}
          </div>
        )}

        {/* Register New School Form */}
        <section className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
          <h3 className="text-base font-extrabold text-[#0B2D5B] border-b pb-2">
            + إضافة واعتماد مدرسة جديدة ضمن نطاق الصلاحية
          </h3>
          <form onSubmit={handleAddSchool} className="grid md:grid-cols-3 gap-3">
            <select
              value={districtId}
              onChange={(e) => setDistrictId(e.target.value)}
              className="border rounded-lg px-3 py-2 text-sm font-bold"
            >
              {districts.map((d) => (
                <option key={d.id} value={d.id}>
                  مديرية {d.nameAr} ({d.code})
                </option>
              ))}
            </select>
            <input
              type="text"
              required
              value={ministryCode}
              onChange={(e) => setMinistryCode(e.target.value)}
              placeholder="الرمز الوزاري (مثال: SCH-TZ01-010)"
              className="border rounded-lg px-3 py-2 text-sm font-mono"
            />
            <input
              type="text"
              required
              value={nameAr}
              onChange={(e) => setNameAr(e.target.value)}
              placeholder="الاسم الرسمي للمدرسة"
              className="border rounded-lg px-3 py-2 text-sm"
            />
            <select
              value={schoolType}
              onChange={(e) => setSchoolType(e.target.value)}
              className="border rounded-lg px-3 py-2 text-sm"
            >
              <option value="public">حكومية (public)</option>
              <option value="model">نموذجية (model)</option>
              <option value="private">أهلية (private)</option>
            </select>
            <select
              value={educationStage}
              onChange={(e) => setEducationStage(e.target.value)}
              className="border rounded-lg px-3 py-2 text-sm"
            >
              <option value="combined">أساسي وثانوي (combined)</option>
              <option value="basic">أساسي فقط (basic)</option>
              <option value="secondary">ثانوي فقط (secondary)</option>
            </select>
            <button
              type="submit"
              className="py-2 rounded-lg bg-[#0B2D5B] text-white font-extrabold text-sm hover:bg-[#071E3D]"
            >
              اعتماد وإضافة المدرسة
            </button>
          </form>
        </section>

        <PlatformRegistry />

        {/* Schools Table */}
        <section className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
          <h3 className="text-lg font-extrabold text-[#0B2D5B]">المدارس المسجلة ضمن نطاق الصلاحية ({schools.length})</h3>
          <div className="overflow-x-auto border rounded-lg">
            <table className="w-full text-sm text-right">
              <thead className="bg-[#0B2D5B] text-white">
                <tr>
                  <th className="p-3">الرمز الوزاري</th>
                  <th className="p-3">اسم المدرسة</th>
                  <th className="p-3">النوع</th>
                  <th className="p-3">المرحلة</th>
                  <th className="p-3">الحالة</th>
                </tr>
              </thead>
              <tbody>
                {schools.map((s) => (
                  <tr key={s.id} className="border-b even:bg-slate-50">
                    <td className="p-3 font-mono text-xs">{s.ministryCode}</td>
                    <td className="p-3 font-bold">{s.nameAr}</td>
                    <td className="p-3">{s.schoolType}</td>
                    <td className="p-3">{s.educationStage}</td>
                    <td className="p-3">
                      <span className="px-2.5 py-0.5 rounded-full text-xs font-bold bg-[#168578]/15 text-[#168578]">
                        {s.status}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>

        {/* Security Audit Logs */}
        <section className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-3">
          <h3 className="text-base font-extrabold text-[#0B2D5B] border-b pb-2">
            🔐 سجل التدقيق الأمني والعمليات الحساسة (Immutable Audit Logs)
          </h3>
          <div className="overflow-x-auto border rounded-lg max-h-64">
            <table className="w-full text-xs text-right">
              <thead className="bg-slate-800 text-white">
                <tr>
                  <th className="p-2.5">المنفّذ</th>
                  <th className="p-2.5">العملية</th>
                  <th className="p-2.5">الجدول</th>
                  <th className="p-2.5">التفاصيل</th>
                </tr>
              </thead>
              <tbody>
                {logs.map((l) => (
                  <tr key={l.id} className="border-b even:bg-slate-50">
                    <td className="p-2.5 font-mono font-bold text-[#0B2D5B]">{l.actor_username}</td>
                    <td className="p-2.5 font-bold text-[#168578]">{l.action_code}</td>
                    <td className="p-2.5 font-mono">{l.target_table}</td>
                    <td className="p-2.5 font-mono text-slate-600">{l.details}</td>
                  </tr>
                ))}
                {logs.length === 0 && (
                  <tr>
                    <td colSpan={4} className="p-4 text-center text-slate-500">
                      لا توجد سجلات متاحة للعرض، أو أن الحساب لا يمتلك صلاحية الاطلاع.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </section>
      </main>
    </div>
  );
}
