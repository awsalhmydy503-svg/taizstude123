'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import MinisterialHeader from '@/components/MinisterialHeader';
import { apiFetch } from '@/lib/api';
import SchoolLibrary from '@/components/SchoolLibrary';
import { SchoolWorkspace } from '@/components/PlatformRegistry';

interface EnrollmentReq {
  id: string;
  fullNameAr: string;
  phone: string;
  requestedGradeCode: string;
  guardianNameAr: string;
  requestStatus: string;
}

interface AcademicOverview {
  school: { id: string; ministry_code: string; name_ar: string; district_name_ar: string };
  sections: { id: string; grade_code: string; grade_name_ar: string; section_name: string }[];
  courses: { id: string; title_ar: string; section_name: string; teacher_name_ar: string; teacher_id: string }[];
  timetable: {
    id: string;
    day_of_week: string;
    period_number: number;
    start_time: string;
    end_time: string;
    course_title_ar: string;
    section_name: string;
    teacher_name_ar: string;
  }[];
}

interface AttendanceItem {
  id: string;
  student_number: string;
  student_name_ar: string;
  lesson_title_ar: string;
  status: string;
  recorded_at: string;
}

export default function SchoolPortalPage() {
  const [requests, setRequests] = useState<EnrollmentReq[]>([]);
  const [overview, setOverview] = useState<AcademicOverview | null>(null);
  const [attendance, setAttendance] = useState<AttendanceItem[]>([]);
  const [msg, setMsg] = useState<string | null>(null);
  const [newGradeCode, setNewGradeCode] = useState('G09');
  const [newSectionName, setNewSectionName] = useState('شعبة (ج)');

  async function loadAll() {
    try {
      const [reqs, ov, att] = await Promise.all([
        apiFetch<EnrollmentReq[]>('/enrollment-requests'),
        apiFetch<AcademicOverview>('/schools/me/overview'),
        apiFetch<AttendanceItem[]>('/attendance/register'),
      ]);
      setRequests(reqs);
      setOverview(ov);
      setAttendance(att);
    } catch (err: unknown) {
      setMsg(err instanceof Error ? err.message : 'يرجى تسجيل الدخول كمدير مدرسة أولاً');
    }
  }

  useEffect(() => {
    loadAll();
  }, []);

  async function handleDecision(id: string, decision: 'approved' | 'returned_for_correction') {
    try {
      const res = await apiFetch<{ message_ar: string }>(`/enrollment-requests/${id}/approve`, {
        method: 'POST',
        body: JSON.stringify({
          decision,
          notes: decision === 'approved' ? 'تمت المراجعة والاعتماد' : 'يرجى استكمال البيانات',
        }),
      });
      setMsg(res.message_ar);
      loadAll();
    } catch (err: unknown) {
      setMsg(err instanceof Error ? err.message : 'فشل تنفيذ الإجراء');
    }
  }

  async function handleCreateSection(e: React.FormEvent) {
    e.preventDefault();
    try {
      const res = await apiFetch<{ message_ar: string }>('/schools/me/sections', {
        method: 'POST',
        body: JSON.stringify({ gradeCode: newGradeCode, sectionName: newSectionName }),
      });
      setMsg(res.message_ar);
      loadAll();
    } catch (err: unknown) {
      setMsg(err instanceof Error ? err.message : 'تعذر إنشاء الشعبة');
    }
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main className="max-w-7xl w-full mx-auto px-4 py-8 space-y-6">
        <div className="bg-[#0B2D5B] text-white rounded-2xl p-6 border-2 border-[#D4AF37] flex flex-wrap justify-between items-center gap-4">
          <div>
            <span className="text-xs font-bold text-[#E8C95A]">
              بوابة المدرسة المستقلة • {overview?.school.ministry_code || '—'} • مديرية {overview?.school.district_name_ar || '—'}
            </span>
            <h2 className="text-2xl font-extrabold mt-1">
              {overview?.school.name_ar || 'المدرسة المرتبطة بحسابك'} — الإدارة المدرسية والجدول
            </h2>
          </div>
          <div className="flex gap-2">
            <Link
              href="/dashboard/studio"
              className="px-4 py-2 rounded-lg bg-[#D4AF37] text-[#071E3D] font-extrabold text-sm"
            >
              🎥 قاعات البث المباشر للمدرسة
            </Link>
            <button
              onClick={loadAll}
              className="px-4 py-2 rounded-lg bg-white/15 border border-white/30 text-white font-bold text-sm"
            >
              تحديث البيانات
            </button>
          </div>
        </div>

        {msg && (
          <div className="p-3 rounded-lg bg-amber-50 border border-amber-300 text-amber-900 text-sm font-bold">
            {msg}
          </div>
        )}

        <SchoolWorkspace />

        {/* School Sections & Daily Bell Schedule */}
        <section className="grid md:grid-cols-2 gap-6">
          <div className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
            <h3 className="text-lg font-extrabold text-[#0B2D5B] border-b pb-2">
              الشُعب الدراسية في المدرسة ({overview?.sections.length || 0})
            </h3>
            <form onSubmit={handleCreateSection} className="flex gap-2">
              <select
                value={newGradeCode}
                onChange={(e) => setNewGradeCode(e.target.value)}
                className="border rounded-lg px-3 py-2 text-sm"
              >
                <option value="G07">السابع الأساسي</option>
                <option value="G08">الثامن الأساسي</option>
                <option value="G09">التاسع الأساسي</option>
                <option value="G10">الأول الثانوي</option>
                <option value="G12">الثالث الثانوي</option>
              </select>
              <input
                type="text"
                value={newSectionName}
                onChange={(e) => setNewSectionName(e.target.value)}
                placeholder="اسم الشعبة"
                className="flex-1 border rounded-lg px-3 py-2 text-sm"
              />
              <button type="submit" className="px-4 py-2 rounded-lg bg-[#0B2D5B] text-white text-xs font-bold">
                + إضافة شعبة
              </button>
            </form>

            <div className="space-y-2">
              {overview?.sections.map((s) => (
                <div key={s.id} className="p-3 rounded-lg bg-slate-50 border flex justify-between items-center text-sm">
                  <span className="font-bold text-[#0B2D5B]">{s.grade_name_ar}</span>
                  <span className="px-2.5 py-0.5 rounded-full bg-[#D4AF37]/25 text-amber-900 font-bold text-xs">
                    {s.section_name}
                  </span>
                </div>
              ))}
            </div>
          </div>

          <div className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
            <h3 className="text-lg font-extrabold text-[#0B2D5B] border-b pb-2">
              الجدول الدراسي اليومي للحصص المباشرة
            </h3>
            <div className="overflow-x-auto border rounded-lg">
              <table className="w-full text-xs text-right">
                <thead className="bg-[#0B2D5B] text-white">
                  <tr>
                    <th className="p-2.5">الحصة</th>
                    <th className="p-2.5">التوقيت</th>
                    <th className="p-2.5">المادة والشعبة</th>
                    <th className="p-2.5">معلم المدرسة</th>
                  </tr>
                </thead>
                <tbody>
                  {overview?.timetable.map((slot) => (
                    <tr key={slot.id} className="border-b even:bg-slate-50">
                      <td className="p-2.5 font-extrabold">الحصة {slot.period_number}</td>
                      <td className="p-2.5 font-mono">{slot.start_time} - {slot.end_time}</td>
                      <td className="p-2.5 font-bold text-[#0B2D5B]">{slot.course_title_ar}</td>
                      <td className="p-2.5">{slot.teacher_name_ar}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </section>

        {/* Live School Attendance Register */}
        <section className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-3">
          <div className="flex justify-between items-center border-b pb-2">
            <h3 className="text-lg font-extrabold text-[#0B2D5B]">
              سجل الحضور الآلي لطلاب المدرسة في القاعات المباشرة ({attendance.length})
            </h3>
            <span className="text-xs font-bold px-2.5 py-1 rounded-full bg-[#168578]/15 text-[#168578]">
              يُحدّث تلقائياً عند دخول الطالب لحصته
            </span>
          </div>
          <div className="overflow-x-auto border rounded-lg">
            <table className="w-full text-sm text-right">
              <thead className="bg-[#0B2D5B] text-white">
                <tr>
                  <th className="p-2.5">الرقم المدرسي</th>
                  <th className="p-2.5">اسم الطالب</th>
                  <th className="p-2.5">الحصة المباشرة</th>
                  <th className="p-2.5">الحالة</th>
                </tr>
              </thead>
              <tbody>
                {attendance.map((a) => (
                  <tr key={a.id} className="border-b even:bg-slate-50">
                    <td className="p-2.5 font-mono text-xs">{a.student_number}</td>
                    <td className="p-2.5 font-bold">{a.student_name_ar}</td>
                    <td className="p-2.5">{a.lesson_title_ar}</td>
                    <td className="p-2.5">
                      <span className="px-2.5 py-0.5 rounded-full text-xs font-bold bg-[#168578]/15 text-[#168578]">
                        {a.status === 'present' ? 'حاضر' : a.status === 'late' ? 'متأخر' : a.status === 'absent' ? 'غائب' : a.status === 'excused' ? 'بعذر' : a.status}
                      </span>
                    </td>
                  </tr>
                ))}
                {attendance.length === 0 && (
                  <tr>
                    <td colSpan={4} className="p-4 text-center text-slate-500 text-xs">
                      لا توجد سجلات حضور معروضة.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </section>

        {/* Enrollment Requests Queue */}
        <div className="bg-white rounded-xl border border-slate-200 shadow-sm overflow-x-auto">
          <div className="p-4 border-b">
            <h3 className="text-lg font-extrabold text-[#0B2D5B]">طابور اعتماد تسجيل الطلاب الجدد وربط أولياء الأمور</h3>
          </div>
          <table className="w-full text-sm text-right">
            <thead className="bg-[#0B2D5B] text-white">
              <tr>
                <th className="p-3">اسم الطالب</th>
                <th className="p-3">الصف المطلوب</th>
                <th className="p-3">الهاتف</th>
                <th className="p-3">ولي الأمر</th>
                <th className="p-3">الحالة</th>
                <th className="p-3">إجراء الاعتماد</th>
              </tr>
            </thead>
            <tbody>
              {requests.map((r) => (
                <tr key={r.id} className="border-b even:bg-slate-50">
                  <td className="p-3 font-bold">{r.fullNameAr}</td>
                  <td className="p-3">{r.requestedGradeCode}</td>
                  <td className="p-3">{r.phone}</td>
                  <td className="p-3">{r.guardianNameAr || '—'}</td>
                  <td className="p-3">
                    <span className="px-2.5 py-1 rounded-full text-xs font-bold bg-slate-100 text-slate-800">
                      {r.requestStatus}
                    </span>
                  </td>
                  <td className="p-3 flex gap-2">
                    <button
                      onClick={() => handleDecision(r.id, 'approved')}
                      className="px-3 py-1.5 rounded-lg bg-[#168578] text-white text-xs font-bold"
                    >
                      اعتماد وتفعيل
                    </button>
                    <button
                      onClick={() => handleDecision(r.id, 'returned_for_correction')}
                      className="px-3 py-1.5 rounded-lg border border-slate-300 text-xs font-bold"
                    >
                      إرجاع للتصحيح
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <SchoolLibrary manage />
      </main>
    </div>
  );
}
