'use client';

import { useEffect, useRef, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import { apiFetch } from '@/lib/api';

interface ClassroomSession {
  session_id: string;
  classroom_id: string;
  room_code: string;
  room_scope: string;
  title_ar: string;
  session_status: string;
  school_name_ar: string;
  section_name: string;
  lecturer_name_ar: string;
}

interface AttendanceItem {
  id: string;
  student_number: string;
  student_name_ar: string;
  lesson_title_ar: string;
  status: string;
}

export default function TeacherBroadcastStudioPage() {
  const [sessions, setSessions] = useState<ClassroomSession[]>([]);
  const [activeSession, setActiveSession] = useState<ClassroomSession | null>(null);
  const [attendance, setAttendance] = useState<AttendanceItem[]>([]);
  const [lowBwMode, setLowBwMode] = useState(false);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const drawingRef = useRef(false);
  const [penColor, setPenColor] = useState('#0B2D5B');

  async function loadSchedule() {
    try {
      const data = await apiFetch<ClassroomSession[]>('/classrooms/my-schedule');
      setSessions(data);
      if (data.length > 0 && !activeSession) {
        setActiveSession(data[0]);
      }
      const att = await apiFetch<AttendanceItem[]>('/attendance/register');
      setAttendance(att);
    } catch (err: unknown) {
      setStatusMsg(err instanceof Error ? err.message : 'يرجى تسجيل الدخول بحساب معلم المدرسة (teacher.sabri)');
    }
  }

  useEffect(() => {
    loadSchedule();
    const canvas = canvasRef.current;
    if (canvas) {
      const ctx = canvas.getContext('2d');
      if (ctx) {
        ctx.fillStyle = '#0B2D5B';
        ctx.font = 'bold 20px sans-serif';
        ctx.fillText('السبورة الرقمية التفاعلية — اكتب هنا لطلاب شعبتك', 110, 50);
      }
    }
  }, []);

  async function handleStartBroadcast(session: ClassroomSession) {
    try {
      const res = await apiFetch<{ message_ar: string }>(`/live-sessions/${session.session_id}/start`, {
        method: 'POST',
      });
      setActiveSession({ ...session, session_status: 'live' });
      setStatusMsg(res.message_ar);
      loadSchedule();
    } catch (err: unknown) {
      setStatusMsg(err instanceof Error ? err.message : 'تعذر بدء البث');
    }
  }

  async function handleEndBroadcast(session: ClassroomSession) {
    try {
      const res = await apiFetch<{ message_ar: string }>(`/live-sessions/${session.session_id}/end`, {
        method: 'POST',
      });
      setActiveSession({ ...session, session_status: 'ended' });
      setStatusMsg(res.message_ar);
      loadSchedule();
    } catch (err: unknown) {
      setStatusMsg(err instanceof Error ? err.message : 'تعذر إنهاء الحصة');
    }
  }

  function startDraw(e: React.MouseEvent<HTMLCanvasElement>) {
    drawingRef.current = true;
    const canvas = canvasRef.current;
    if (!canvas) return;
    const rect = canvas.getBoundingClientRect();
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.beginPath();
    ctx.moveTo((e.clientX - rect.left) * (canvas.width / rect.width), (e.clientY - rect.top) * (canvas.height / rect.height));
  }

  function draw(e: React.MouseEvent<HTMLCanvasElement>) {
    if (!drawingRef.current || !canvasRef.current) return;
    const canvas = canvasRef.current;
    const rect = canvas.getBoundingClientRect();
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.strokeStyle = penColor;
    ctx.lineWidth = 3;
    ctx.lineCap = 'round';
    ctx.lineTo((e.clientX - rect.left) * (canvas.width / rect.width), (e.clientY - rect.top) * (canvas.height / rect.height));
    ctx.stroke();
  }

  function clearCanvas() {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    ctx?.clearRect(0, 0, canvas.width, canvas.height);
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
                {activeSession?.school_name_ar} • {activeSession?.section_name} • رمز القاعة: {activeSession?.room_code}
              </p>
            </div>

            <div className="flex flex-wrap gap-2">
              <button
                onClick={() => setLowBwMode(!lowBwMode)}
                className="px-4 py-2 rounded-lg bg-[#D4AF37] text-[#071E3D] font-extrabold text-xs"
              >
                {lowBwMode ? '📶 وضع الإنترنت الضعيف: مفعّل (48 kbps)' : '📶 وضع الإنترنت الضعيف: متوقف (HD)'}
              </button>
              {activeSession && (
                <>
                  <button
                    onClick={() => handleStartBroadcast(activeSession)}
                    className="px-4 py-2 rounded-lg bg-[#168578] text-white font-bold text-xs"
                  >
                    ▶ بدء البث المباشر للحصة
                  </button>
                  <button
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
            {/* Digital Whiteboard */}
            <div className="md:col-span-2 space-y-2">
              <div className="flex justify-between items-center text-xs">
                <span className="font-bold text-[#E8C95A]">✏️ السبورة الرقمية المباشرة لطلاب الفصل</span>
                <div className="flex gap-2">
                  <button onClick={() => setPenColor('#0B2D5B')} className="px-2.5 py-1 rounded bg-white text-[#0B2D5B] font-bold">أزرق</button>
                  <button onClick={() => setPenColor('#DC2626')} className="px-2.5 py-1 rounded bg-white text-red-600 font-bold">أحمر</button>
                  <button onClick={clearCanvas} className="px-2.5 py-1 rounded bg-white text-slate-800 font-bold">مسح السبورة</button>
                </div>
              </div>
              <canvas
                ref={canvasRef}
                width={700}
                height={320}
                onMouseDown={startDraw}
                onMouseMove={draw}
                onMouseUp={() => { drawingRef.current = false; }}
                className="w-full h-72 bg-white rounded-xl border-2 border-[#D4AF37] cursor-crosshair"
              />
            </div>

            {/* Teacher's Daily School Periods & Live Attendance */}
            <div className="space-y-4">
              <div className="bg-white/10 rounded-xl p-4 border border-white/15 space-y-2">
                <h3 className="text-sm font-extrabold text-[#E8C95A]">📅 حصصي المجدولة في المدرسة</h3>
                {sessions.map((s) => (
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
                    <div className="flex justify-between text-slate-300">
                      <span>{s.section_name}</span>
                      <span className="font-bold text-[#E8C95A]">{s.session_status}</span>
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
                      <span className="text-emerald-300 font-bold">حاضر</span>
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
      </main>
    </div>
  );
}
