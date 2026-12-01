'use client';

import { useEffect, useState } from 'react';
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

interface JoinResponse {
  session_id: string;
  room_code: string;
  title_ar: string;
  active_stream_url: string;
  hls_manifest_url: string;
  audio_only_stream_url: string;
  bitrate_kbps: number;
  attendance_recorded: boolean;
  student_number: string;
  message_ar: string;
}

export default function StudentPortalPage() {
  const [sessions, setSessions] = useState<ClassroomSession[]>([]);
  const [joinedRoom, setJoinedRoom] = useState<JoinResponse | null>(null);
  const [lowBandwidth, setLowBandwidth] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  useEffect(() => {
    apiFetch<ClassroomSession[]>('/classrooms/my-schedule')
      .then(setSessions)
      .catch((err) => setErrorMsg(err instanceof Error ? err.message : 'يرجى تسجيل الدخول بحساب الطالب (student.ahmed)'));
  }, []);

  async function handleJoinClass(sessionId: string, useLowBw: boolean) {
    setErrorMsg(null);
    try {
      const res = await apiFetch<JoinResponse>(
        `/live-sessions/${sessionId}/join?low_bandwidth=${useLowBw}`,
        { method: 'POST' }
      );
      setJoinedRoom(res);
    } catch (err: unknown) {
      setErrorMsg(err instanceof Error ? err.message : 'تعذر دخول القاعة الصفية');
    }
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main className="max-w-7xl w-full mx-auto px-4 py-8 space-y-6">
        <div className="bg-white rounded-2xl border-2 border-[#0B2D5B] p-6 shadow-sm flex flex-wrap justify-between items-center gap-4">
          <div>
            <span className="text-xs font-bold px-3 py-1 rounded-full bg-[#0B2D5B]/10 text-[#0B2D5B]">
              بوابة الطالب • فصول مدرستك المباشرة
            </span>
            <h2 className="text-2xl font-extrabold text-[#0B2D5B] mt-2">
              جدول حصصي المباشرة اليوم في مدرستي
            </h2>
            <p className="text-xs text-slate-500">
              عند دخولك لحصة معلمك يتم تسجيل حضورك آلياً في كشف المدرسة ويمكنك التبديل إلى وضع الصوت (48 kbps) عند ضعف الإنترنت
            </p>
          </div>

          <button
            onClick={() => {
              const nextVal = !lowBandwidth;
              setLowBandwidth(nextVal);
              if (joinedRoom) {
                handleJoinClass(joinedRoom.session_id, nextVal);
              }
            }}
            className="px-4 py-2.5 rounded-xl bg-[#D4AF37] text-[#071E3D] font-extrabold text-xs shadow"
          >
            {lowBandwidth ? '📶 وضع الإنترنت الضعيف: مفعّل (48 kbps صوت)' : '📶 التبديل لوضع الإنترنت الضعيف (48 kbps)'}
          </button>
        </div>

        {errorMsg && (
          <div className="p-4 rounded-xl bg-red-50 border border-red-300 text-red-800 text-sm font-bold">
            🔒 {errorMsg}
          </div>
        )}

        {/* Active Classroom Live Player */}
        {joinedRoom && (
          <div className="rounded-2xl bg-[#071E3D] text-white p-6 border-2 border-[#D4AF37] shadow-xl space-y-4">
            <div className="flex flex-wrap justify-between items-center gap-2 border-b border-white/15 pb-3">
              <div>
                <span className="text-xs font-bold text-emerald-300">✓ {joinedRoom.message_ar}</span>
                <h3 className="text-xl font-extrabold mt-1">{joinedRoom.title_ar}</h3>
              </div>
              <span className="px-3 py-1 rounded-full bg-[#D4AF37]/20 border border-[#D4AF37] text-[#E8C95A] text-xs font-bold">
                معدل البث: {joinedRoom.bitrate_kbps} kbps
              </span>
            </div>

            <div className="bg-black/40 rounded-xl p-6 border border-white/10 text-center space-y-3">
              <div className="text-4xl">{lowBandwidth ? '🎙️' : '📺'}</div>
              <div className="text-base font-bold text-[#E8C95A]">
                {lowBandwidth
                  ? 'وضع الصوت والسبورة التفاعلية فقط (مناسب لشبكات الجوال والريف في تعز)'
                  : 'بث الفيديو التكيفي المباشر من قاعة المدرسة (LL-HLS)'}
              </div>
              <div className="text-xs font-mono text-slate-300 bg-black/50 p-2 rounded">
                Stream Endpoint: {joinedRoom.active_stream_url}
              </div>
            </div>
          </div>
        )}

        {/* List of Student's School Classes */}
        <div className="grid md:grid-cols-2 gap-5">
          {sessions.map((s) => (
            <div key={s.session_id} className="bg-white rounded-xl border border-slate-200 p-5 shadow-sm space-y-3">
              <div className="flex justify-between items-center">
                <span className="text-xs font-bold px-2.5 py-0.5 rounded-full bg-[#0B2D5B]/10 text-[#0B2D5B]">
                  {s.room_scope === 'central_shared' ? 'قاعة مركزية لمكتب التربية' : s.school_name_ar}
                </span>
                <span
                  className={`text-xs font-bold px-2.5 py-0.5 rounded-full ${
                    s.session_status === 'live'
                      ? 'bg-red-100 text-red-700'
                      : 'bg-slate-100 text-slate-700'
                  }`}
                >
                  {s.session_status === 'live' ? '● مباشر الآن' : 'مجدولة'}
                </span>
              </div>

              <h3 className="text-lg font-extrabold text-[#0B2D5B]">{s.title_ar}</h3>
              <p className="text-xs text-slate-600">
                المعلم: <strong>{s.lecturer_name_ar}</strong> • الشعبة: <strong>{s.section_name}</strong>
              </p>

              <button
                onClick={() => handleJoinClass(s.session_id, lowBandwidth)}
                className="w-full py-2.5 rounded-lg bg-[#168578] text-white font-extrabold text-sm hover:brightness-105 transition"
              >
                ▶ دخول قاعة الدرس وتسجيل الحضور
              </button>
            </div>
          ))}
        </div>
      </main>
    </div>
  );
}
