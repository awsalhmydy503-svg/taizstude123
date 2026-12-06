'use client';

import { useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import {registrationRoles} from '@/components/FirstRegistration';
import MinisterialHeader from '@/components/MinisterialHeader';
import InspectionFollowups from '@/components/InspectionFollowups';
import WorkspaceNav from '@/components/WorkspaceNav';
import AccountRoster from '@/components/AccountRoster';
import AttendanceReport from '@/components/AttendanceReport';
import LearningReports from '@/components/LearningReports';
import AccountReadiness from '@/components/AccountReadiness';
import OfficialExamAdmin from '@/components/OfficialExamAdmin';
import { apiFetch } from '@/lib/api';
import SchoolLibrary from '@/components/SchoolLibrary';
import LessonVideos from '@/components/LessonVideos';
import SchoolManagement from '@/components/SchoolManagement';
import GuardianLinkReview from '@/components/GuardianLinkReview';
import SchoolTimetable from '@/components/SchoolTimetable';
import { SchoolWorkspace } from '@/components/PlatformRegistry';

interface EnrollmentReq {
  id: string;
  fullNameAr: string;
  phone: string;
  requestedGradeCode: string; requestedRole?:string; accountProvisionable?:boolean;
  guardianNameAr: string;
  requestStatus: string;
}

interface AcademicOverview {
  school: { id: string; ministry_code: string; name_ar: string; district_name_ar: string };
  sections: { id: string; grade_code: string; grade_name_ar: string; section_name: string }[];
  courses: { id: string; title_ar: string; section_name: string; teacher_name_ar: string; teacher_id: string; class_section_id:string }[];
  timetable: {
    id: string;
    day_of_week: string;
    period_number: number;
    start_time: string;
    end_time: string;
    course_title_ar: string;
    section_name: string;
    teacher_name_ar: string;
    class_section_id:string;
    teacher_id:string;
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

function canReview(requests:EnrollmentReq[],id:string,decision:string){
  return requests.some(r=>r.id===id&&r.requestStatus==='pending')&&['approved','returned_for_correction'].includes(decision);
}
function validSection(overview:AcademicOverview|null,grade:string,name:string){
  const trimmed=name.trim();
  return !!overview&&/^G(0[1-9]|1[0-2])$/.test(grade)&&trimmed.length>0&&trimmed.length<=50&&!overview.sections.some(s=>s.grade_code===grade&&s.section_name.trim()===trimmed);
}
export default function SchoolPortalPage() {
  const [requests, setRequests] = useState<EnrollmentReq[]>([]);
  const [overview, setOverview] = useState<AcademicOverview | null>(null);
  const [managementRevision,setManagementRevision]=useState(0);
  const [attendance, setAttendance] = useState<AttendanceItem[]>([]);
  const [msg, setMsg] = useState<string | null>(null);
  const [error,setError]=useState<string|null>(null);
  const [loading,setLoading]=useState(true),[busy,setBusy]=useState(false);
  const actionLock=useRef(false),loadLock=useRef(false),loadVersion=useRef(0);
  const [selectedSections,setSelectedSections]=useState<Record<string,string>>({});
  const [newGradeCode, setNewGradeCode] = useState('G09');
  const [newSectionName, setNewSectionName] = useState('شعبة (ج)');

  async function loadAll() {
    const version=++loadVersion.current;
    loadLock.current=true;setLoading(true);setError(null);
    setRequests([]);setAttendance([]);
    try {
      const [reqs, ov, att] = await Promise.all([
        apiFetch<EnrollmentReq[]>('/enrollment-requests',{cache:'no-store'}),
        apiFetch<AcademicOverview>('/schools/me/overview',{cache:'no-store'}),
        apiFetch<AttendanceItem[]>('/attendance/register',{cache:'no-store'}),
      ]);
      if(version!==loadVersion.current)return false;
      setRequests(reqs);
      setOverview(ov);
      setAttendance(att);return true;
    } catch (err: unknown) {
      if(version===loadVersion.current){setOverview(null);setError(err instanceof Error ? err.message : 'تعذر تحميل بيانات المدرسة');}
      return false;
    } finally {
      if(version===loadVersion.current){loadLock.current=false;setLoading(false);}
    }
  }

  useEffect(() => {
    void loadAll();
    return ()=>{loadVersion.current++;loadLock.current=false;};
  }, []);

  async function handleDecision(id: string, decision: 'approved' | 'returned_for_correction') {
    if(actionLock.current||loadLock.current||!overview||!canReview(requests,id,decision))return;
    const req=requests.find(r=>r.id===id);
    const needsSection=decision==='approved'&&req?.accountProvisionable===true&&(req.requestedRole||'student')==='student';
    const section=needsSection?selectedSections[id]:undefined;
    if(needsSection&&!overview.sections.some(s=>s.id===section&&s.grade_code===req?.requestedGradeCode)){setError('اختر شعبة مناسبة للطالب قبل الاعتماد');return;}
    if(!window.confirm(decision==='approved'?'هل تحققت من هوية مقدم الطلب وترغب في اعتماده؟':'إرجاع الطلب لاستكمال البيانات؟'))return;
    actionLock.current=true;setBusy(true);setError(null);setMsg(null);
    try {
      const res = await apiFetch<{ message_ar: string }>(`/enrollment-requests/${id}/approve`, {
        method: 'POST',
        body: JSON.stringify({
          decision,
          ...(section?{classSectionId:section}:{}),
          notes: decision === 'approved' ? 'تمت المراجعة والاعتماد' : 'يرجى استكمال البيانات',
        }),
      });
      setMsg(res.message_ar);
      setManagementRevision(v=>v+1);await loadAll();
    } catch (err: unknown) {
      await loadAll();
      setError((err instanceof Error ? err.message : 'فشل تنفيذ الإجراء')+' — تحقق من حالة الطلب قبل إعادة المحاولة.');
    } finally {actionLock.current=false;setBusy(false);}
  }

  async function handleCreateSection(e: React.FormEvent) {
    e.preventDefault();
    if(actionLock.current||loadLock.current||!validSection(overview,newGradeCode,newSectionName))return;
    actionLock.current=true;setBusy(true);setError(null);setMsg(null);
    try {
      const res = await apiFetch<{ message_ar: string }>('/schools/me/sections', {
        method: 'POST',
        body: JSON.stringify({ gradeCode: newGradeCode, sectionName: newSectionName.trim() }),
      });
      setMsg(res.message_ar);
      setManagementRevision(v=>v+1);await loadAll();
    } catch (err: unknown) {
      await loadAll();
      setError((err instanceof Error ? err.message : 'تعذر إنشاء الشعبة')+' — تحقق من القائمة قبل إعادة المحاولة.');
    } finally {actionLock.current=false;setBusy(false);}
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main id="main-content" className="teds-dashboard">
        <WorkspaceNav title="إدارة المدرسة الرقمية" items={[["#account-rosters","الكشوفات ومطابقة الحسابات"],["#workspace-overview","نظرة عامة"],["#school-management","الإدارة الأكاديمية"],["#school-sections","الشعب الدراسية"],["#school-timetable","الجدول الدراسي"],["#attendance-report","كشف الحضور"],["#school-attendance","آخر سجلات الحضور"],["#school-enrollment","طلبات التسجيل"],["#guardian-review","أولياء الأمور"],["#account-readiness","جاهزية الحسابات"],["#learning-reports","التقارير"],["#inspection-followups","التوجيه"],["#official-exam-admin","الاختبارات"],["#school-videos","أرشيف الدروس"],["#school-library","المكتبة"]]}/><div id="workspace-overview" className="teds-dashboard-content space-y-6">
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
              disabled={busy||loading}
              onClick={()=>{if(!actionLock.current&&!loadLock.current){setMsg(null);void loadAll();}}}
              className="px-4 py-2 rounded-lg bg-white/15 border border-white/30 text-white font-bold text-sm"
            >
              تحديث البيانات
            </button>
          </div>
        </div>

        {loading&&<p role="status" className="text-sm text-slate-600">جارٍ تحديث بيانات المدرسة...</p>}
        {busy&&<p role="status" className="text-sm text-slate-600">جارٍ حفظ الإجراء الإداري...</p>}
        {error&&<p role="alert" className="rounded-lg bg-red-50 p-3 text-red-800">{error}</p>}
        {msg && (
          <div role="status" className="p-3 rounded-lg bg-emerald-50 border border-emerald-300 text-emerald-900 text-sm font-bold">
            {msg}
          </div>
        )}

        <SchoolWorkspace />
        <SchoolManagement revision={managementRevision} onChanged={()=>{if(!actionLock.current&&!loadLock.current)void loadAll();}} />

        {/* School Sections & Daily Bell Schedule */}
        <section id="school-sections" className="grid gap-6">
          <div className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-4">
            <h3 className="text-lg font-extrabold text-[#0B2D5B] border-b pb-2">
              الشُعب الدراسية في المدرسة ({overview?.sections.length ?? '—'})
            </h3>
            <form onSubmit={handleCreateSection} className="flex flex-wrap gap-2">
              <select
                disabled={busy||loading||!overview}
                aria-label="الصف الدراسي"
                value={newGradeCode}
                onChange={(e) => setNewGradeCode(e.target.value)}
                className="border rounded-lg px-3 py-2 text-sm"
              >
                {Array.from({length:12},(_,i)=><option key={i} value={'G'+String(i+1).padStart(2,'0')}>الصف {i+1}</option>)}
              </select>
              <input
                type="text"
                required
                maxLength={50}
                disabled={busy||loading||!overview}
                aria-label="اسم الشعبة"
                value={newSectionName}
                onChange={(e) => setNewSectionName(e.target.value)}
                placeholder="اسم الشعبة"
                className="flex-1 border rounded-lg px-3 py-2 text-sm"
              />
              <button type="submit" disabled={busy||loading||!validSection(overview,newGradeCode,newSectionName)} className="disabled:opacity-50 px-4 py-2 rounded-lg bg-[#0B2D5B] text-white text-xs font-bold">
                + إضافة شعبة
              </button>
            </form>
            {overview&&overview.sections.some(s=>s.grade_code===newGradeCode&&s.section_name.trim()===newSectionName.trim())&&<p role="status" className="text-xs text-amber-800">اسم الشعبة موجود في هذا الصف بالفعل.</p>}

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

        </section>

        <div>{overview?<SchoolTimetable refreshing={busy||loading} sections={overview.sections} assignments={overview.courses} slots={overview.timetable} onChanged={()=>{if(!actionLock.current&&!loadLock.current)void loadAll();}} />:<p id="school-timetable" className="teds-panel p-4">الجدول الدراسي غير متاح حتى تحميل بيانات المدرسة.</p>}</div>

        <AttendanceReport staff />
        {/* Live School Attendance Register */}
        <section id="school-attendance" className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-3">
          <div className="flex justify-between items-center border-b pb-2">
            <h3 className="text-lg font-extrabold text-[#0B2D5B]">
              أحدث سجلات الحضور المعروضة ({overview?attendance.length:'—'})
            </h3>
            <span className="text-xs font-bold px-2.5 py-1 rounded-full bg-[#168578]/15 text-[#168578]">
              سجل دخول الحصص — حدّث البيانات لعرض الأحدث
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
                {overview && attendance.length === 0 && (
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
        <div id="school-enrollment" className="bg-white rounded-xl border border-slate-200 shadow-sm overflow-x-auto">
          <div className="p-4 border-b">
            <h3 className="text-lg font-extrabold text-[#0B2D5B]">طلبات التسجيل والقبول وإصدار الحسابات</h3>
          </div>
          <table className="w-full text-sm text-right">
            <thead className="bg-[#0B2D5B] text-white">
              <tr>
                <th className="p-3">اسم الطالب</th>
                <th className="p-3">الصف المطلوب</th>
                <th className="p-3">الهاتف</th>
                <th className="p-3">ولي الأمر</th>
                <th className="p-3">الحالة</th>
                <th className="p-3">الشعبة وإجراء الاعتماد</th>
              </tr>
            </thead>
            <tbody>
              {overview&&requests.length===0&&<tr><td colSpan={6} className="p-4 text-center text-slate-600">لا توجد طلبات تسجيل معروضة.</td></tr>}
              {requests.map((r) => (
                <tr key={r.id} className="border-b even:bg-slate-50">
                  <td className="p-3 font-bold">{r.fullNameAr}</td>
                  <td className="p-3">{registrationRoles[r.requestedRole||'student']} {r.requestedGradeCode}</td>
                  <td className="p-3">{r.phone}</td>
                  <td className="p-3">{r.guardianNameAr || '—'}</td>
                  <td className="p-3">
                    <span className="px-2.5 py-1 rounded-full text-xs font-bold bg-slate-100 text-slate-800">
                      {({pending:'قيد المراجعة',approved:'معتمد إدارياً',rejected:'مرفوض',returned_for_correction:'معاد للتصحيح'} as Record<string,string>)[r.requestStatus]||'حالة غير معروفة'}
                    </span>
                  </td>
                  <td className="p-3"><div className="flex flex-wrap gap-2">
                    {r.requestStatus==='pending'?<>
                    {r.accountProvisionable===true&&(r.requestedRole||'student')==='student'&&<label className="block w-full text-xs font-bold">شعبة الطالب
                      <select aria-label="شعبة الطالب" className="block w-full border rounded-lg p-2 mt-1" disabled={busy||loading||!overview} value={selectedSections[r.id]||''} onChange={e=>setSelectedSections(prev=>({...prev,[r.id]:e.target.value}))}>
                        <option value="">اختر الشعبة</option>
                        {overview?.sections.filter(s=>s.grade_code===r.requestedGradeCode).map(s=><option key={s.id} value={s.id}>{s.section_name}</option>)}
                      </select>
                      {!overview?.sections.some(s=>s.grade_code===r.requestedGradeCode)&&<span className="text-red-800">أضف شعبة للصف أولاً.</span>}
                    </label>}
                    {r.accountProvisionable===false&&<p className="text-xs text-slate-600 w-full">طلب قديم: اعتماد إداري دون إصدار حساب.</p>}
                    <button
                      disabled={busy||loading||!overview||(r.accountProvisionable===true&&(r.requestedRole||'student')==='student'&&!overview.sections.some(s=>s.id===selectedSections[r.id]&&s.grade_code===r.requestedGradeCode))}
                      onClick={() => handleDecision(r.id, 'approved')}
                      className="px-3 py-1.5 rounded-lg bg-[#168578] text-white text-xs font-bold"
                    >
                      اعتماد الطلب
                    </button>
                    <button
                      disabled={busy||loading||!overview}
                      onClick={() => handleDecision(r.id, 'returned_for_correction')}
                      className="px-3 py-1.5 rounded-lg border border-slate-300 text-xs font-bold"
                    >
                      إرجاع للتصحيح
                    </button></>:<span className="text-xs text-slate-600">لا يوجد إجراء متاح</span>}</div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div id="guardian-review"><GuardianLinkReview /></div>
        <div id="account-readiness"><AccountReadiness /></div>
        <AccountRoster />
        <LearningReports />
        <InspectionFollowups mode="school"/>
        <OfficialExamAdmin />
        <div id="school-videos"><LessonVideos mode="principal" /></div>
        <div id="school-library"><SchoolLibrary manage /></div>
      </div></main>
    </div>
  );
}
