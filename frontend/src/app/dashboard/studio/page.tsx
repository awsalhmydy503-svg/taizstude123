'use client';

import { useEffect, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import { apiFetch } from '@/lib/api';
import SchoolLibrary from '@/components/SchoolLibrary';
import LessonVideos from '@/components/LessonVideos';
import LessonWhiteboard from '@/components/LessonWhiteboard';

interface ClassroomSession {
  session_id: string;
  classroom_id: string;
  room_code: string;
  room_scope: string;
  title_ar: string;
  session_status: string;
  scheduled_start: string;
  scheduled_end: string;
  school_name_ar: string;
  section_name: string;
  lecturer_name_ar: string;
  studio_stage?: string;
}

interface AttendanceItem {
  id: string;
  student_number: string;
  student_name_ar: string;
  lesson_title_ar: string;
  status: string;
}

function SharedClassRoom({
  session,
  lowBwMode,
  isLive,
  onStartLive,
}: {
  session: ClassroomSession | null;
  lowBwMode: boolean;
  isLive: boolean;
  onStartLive: () => Promise<boolean>;
}) {
  const [joined, setJoined] = useState(false);

  const rawRoomKey = session?.room_code || session?.session_id || 'default_class';
  const safeRoom = `taiz_edu_${rawRoomKey}`.replace(/[^a-zA-Z0-9_]/g, '_');
  const bitrate = lowBwMode ? 350 : 1500;

  const streamUrl = `https://vdo.ninja/?room=${safeRoom}&push=${safeRoom}_teacher&bitrate=${bitrate}`;

  const handleJoinRoom = async () => {
    if (!session || (!isLive && !(await onStartLive()))) return;
    setJoined(true);
  };

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
        <div className="flex items-center gap-2">
          <span className="font-bold text-[#E8C95A]">
            🎥 بث الفيديو المباشر لطلاب الشعبة
          </span>
          {session?.room_code && (
            <span className="px-2 py-0.5 rounded bg-black/35 text-slate-200 font-mono">
              {session.room_code}
            </span>
          )}
        </div>

        <div className="flex flex-wrap gap-2">
          {!joined ? (
            <button
              type="button"
              onClick={handleJoinRoom}
              disabled={!session || ['ended','cancelled'].includes(session.session_status)}
              className="px-3.5 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-bold"
            >
              ▶ دخول غرفة الفيديو وبث الكاميرا/الشاشة
            </button>
          ) : (
            <button
              type="button"
              onClick={() => setJoined(false)}
              className="px-3.5 py-1.5 rounded-lg bg-slate-700 hover:bg-slate-600 text-white font-bold"
            >
              إغلاق نافذة الفيديو
            </button>
          )}
          {joined && <a
            href={streamUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="px-3 py-1.5 rounded-lg bg-white/10 hover:bg-white/20 text-slate-200 font-bold"
          >
            فتح في نافذة مستقلة ↗
          </a>}
        </div>
      </div>

      <div className="relative w-full h-80 md:h-96 bg-black rounded-xl border-2 border-[#D4AF37] overflow-hidden flex items-center justify-center">
        {joined && isLive ? (
          <iframe
            src={streamUrl}
            title="غرفة البث المدرسي المباشر"
            className="w-full h-full border-0"
            allow="camera; microphone; fullscreen; display-capture; autoplay"
            allowFullScreen
          />
        ) : (
          <div className="text-center text-slate-300 px-6 space-y-2">
            <p className="text-sm font-extrabold text-[#E8C95A]">
              استوديو البث المرئي — الوصول إلى الجلسة من خلال حساب المنصة
            </p>
            <p className="text-xs text-slate-300">
              اضغط على «دخول غرفة الفيديو وبث الكاميرا/الشاشة»، ثم اختر داخل الشاشة إما بث الكاميرا (Share your Camera) أو مشاركة الشاشة (Share your Screen).
            </p>
            {lowBwMode && (
              <p className="text-xs text-amber-300">
                وضع الإنترنت الضعيف مفعّل (معدل بيانات مخفّض 350 kbps لتقليل استهلاك الإنترنت).
              </p>
            )}
          </div>
        )}
      </div>
    </div>
  );
}

export default function TeacherBroadcastStudioPage() {
  const [sessions, setSessions] = useState<ClassroomSession[]>([]);
  const [activeSession, setActiveSession] = useState<ClassroomSession | null>(null);
  const [attendance, setAttendance] = useState<AttendanceItem[]>([]);
  const [lowBwMode, setLowBwMode] = useState(false);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);
  const [stage, setStage] = useState("all");
  const visible = sessions.filter(s => stage === "all" || s.studio_stage === stage);

  async function loadSchedule() {
    try {
      const data = await apiFetch<ClassroomSession[]>('/classrooms/my-schedule');
      setSessions(data);
      if (data.length === 0) setActiveSession(null);
      if (data.length > 0) {
        setActiveSession((prev) => {
          if (!prev) return data[0];
          return data.find((item) => item.session_id === prev.session_id) || data[0];
        });
      }
      const att = await apiFetch<AttendanceItem[]>('/attendance/register');
      setAttendance(att);
    } catch (err: unknown) {
      setStatusMsg(
        err instanceof Error
          ? err.message
          : 'يرجى تسجيل الدخول بحساب معلم المدرسة (teacher.sabri)'
      );
    }
  }

  useEffect(() => {
    loadSchedule();
  }, []);

  async function handleStartBroadcast(session: ClassroomSession) {
    try {
      const res = await apiFetch<{ message_ar: string }>(
        `/live-sessions/${session.session_id}/start`,
        {
          method: 'POST',
        }
      );
      setActiveSession({ ...session, session_status: 'live' });
      setStatusMsg(res.message_ar);
      loadSchedule();
      return true;
    } catch (err: unknown) {
      setStatusMsg(err instanceof Error ? err.message : 'تعذر بدء البث');
      return false;
    }
  }

  async function handleEndBroadcast(session: ClassroomSession) {
    try {
      const res = await apiFetch<{ message_ar: string }>(
        `/live-sessions/${session.session_id}/end`,
        {
          method: 'POST',
        }
      );
      setActiveSession({ ...session, session_status: 'ended' });
      setStatusMsg(res.message_ar);
      loadSchedule();
    } catch (err: unknown) {
      setStatusMsg(err instanceof Error ? err.message : 'تعذر إنهاء الحصة');
    }
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main className="max-w-7xl w-full mx-auto px-4 py-8 space-y-6">
        <div className="rounded-2xl bg-gradient-to-l from-[#07172E] to-[#0D2447] text-white p-6 border-2 border-[#D4AF37] shadow-xl space-y-5">
          <div className="flex flex-wrap items-center justify-between gap-4 border-b border-white/15 pb-4">
            <div>
              <span className="inline-block px-3 py-1 rounded-full bg-red-500/20 border border-red-400 text-red-200 text-xs font-bold">
                ● استوديو البث المباشر المدرسي — خاص بطلاب المدرسة والشعبة
              </span>
              <h2 className="text-xl md:text-2xl font-extrabold mt-1">
                {activeSession ? activeSession.title_ar : 'قاعة البث المدرسي'}
              </h2>
              <p className="text-xs text-slate-300">
                {activeSession?.school_name_ar} • {activeSession?.section_name} • رمز القاعة:{' '}
                {activeSession?.room_code}
              </p>
            </div>

            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={() => setLowBwMode(!lowBwMode)}
                className="px-4 py-2 rounded-lg bg-[#D4AF37] text-[#071E3D] font-extrabold text-xs"
              >
                {lowBwMode
                  ? '📶 وضع الإنترنت الضعيف: مفعّل (350 kbps)'
                  : '📶 وضع الإنترنت الضعيف: متوقف (HD)'}
              </button>
              {activeSession && (
                <>
                  <button
                    type="button"
                    onClick={() => handleStartBroadcast(activeSession)}
                    className="px-4 py-2 rounded-lg bg-[#168578] text-white font-bold text-xs"
                  >
                    ▶ بدء البث المباشر للحصة
                  </button>
                  <button
                    type="button"
                    onClick={() => handleEndBroadcast(activeSession)}
                    className="px-4 py-2 rounded-lg bg-red-600 text-white font-bold text-xs"
                  >
                    ⏹ إنهاء الحصة وإصدار التقرير
                  </button>
                </>
              )}
            </div>
          </div>

          {statusMsg && (
            <div className="p-3 rounded-lg bg-amber-500/20 border border-amber-400 text-amber-100 text-sm font-bold">
              {statusMsg}
            </div>
          )}

          <div className="grid md:grid-cols-3 gap-6">
            {/* Live Video Broadcast Room (replaces Digital Whiteboard) */}
            <div className="md:col-span-2">
              <SharedClassRoom
                key={activeSession?.session_id || 'no-session'}
                session={activeSession}
                lowBwMode={lowBwMode}
                isLive={activeSession?.session_status === 'live'}
                onStartLive={() =>
                  activeSession ? handleStartBroadcast(activeSession) : Promise.resolve(false)
                }
              />
            </div>

            {/* Teacher's Daily School Periods & Live Attendance */}
            <div className="space-y-4">
              <div className="bg-white/10 rounded-xl p-4 border border-white/15 space-y-2">
                <h3 className="text-sm font-extrabold text-[#E8C95A]">
                  📅 حصصي المجدولة في المدرسة
                </h3>
                <label className="block text-xs">الاستوديو التعليمي
                  <select value={stage} onChange={e=>{const value=e.target.value;setStage(value);setActiveSession(sessions.find(s=>value==="all"||s.studio_stage===value)||null);}} className="block w-full rounded-lg bg-white text-[#0B2D5B] p-2 mt-1">
                    <option value="all">جميع المراحل</option><option value="primary">الأساسي</option><option value="middle">الإعدادي</option><option value="secondary">الثانوي</option><option value="shared">المشترك</option>
                  </select>
                </label>
                {visible.length===0&&<p>لا توجد حصص في هذا الاستوديو.</p>}
                {visible.map((s) => (
                  <div
                    key={s.session_id}
                    onClick={() => setActiveSession(s)}
                    className={`p-2.5 rounded-lg border cursor-pointer text-xs space-y-1 ${
                      activeSession?.session_id === s.session_id
                        ? 'bg-[#0B2D5B] border-[#D4AF37]'
                        : 'bg-black/25 border-white/10'
                    }`}
                  >
                    <div className="font-bold">{s.title_ar}</div>
                    <p className="text-xs">{new Date(s.scheduled_start).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})}</p>
                    <div className="flex justify-between text-slate-300">
                      <span>{s.section_name}</span>
                      <span className="font-bold text-[#E8C95A]">{s.session_status==='live'?'مفتوحة':'مجدولة'}</span>
                    </div>
                  </div>
                ))}
              </div>

              <div className="bg-white/10 rounded-xl p-4 border border-white/15 space-y-2">
                <h3 className="text-sm font-extrabold text-[#E8C95A]">
                  ✅ الطلاب الحاضرون الآن في الفصل ({attendance.length})
                </h3>
                <div className="max-h-36 overflow-y-auto space-y-1.5 text-xs">
                  {attendance.map((a) => (
                    <div key={a.id} className="p-2 rounded bg-black/30 flex justify-between">
                      <span>{a.student_name_ar}</span>
                      <span className="text-emerald-300 font-bold">{a.status === "present" ? "حاضر" : a.status === "absent" ? "غائب" : a.status === "late" ? "متأخر" : a.status === "excused" ? "بعذر" : a.status}</span>
                    </div>
                  ))}
                  {attendance.length === 0 && (
                    <p className="text-slate-300">بانتظار دخول طلاب الشعبة إلى القاعة...</p>
                  )}
                </div>
              </div>
            </div>
          </div>
        </div>
        {activeSession?.session_status==='live'&&activeSession.room_scope==='school'&&<LessonWhiteboard key={activeSession.session_id} sessionId={activeSession.session_id} editable />}
        <LessonVideos mode="teacher" />
        <SchoolLibrary />
      </main>
    </div>
  );
}
