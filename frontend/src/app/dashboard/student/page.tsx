'use client';

import { useEffect, useRef, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import WorkspaceNav from '@/components/WorkspaceNav';
import Link from 'next/link';
import EducationCard from '@/components/EducationCard';
import AttendanceReport from '@/components/AttendanceReport';
import PersonalWeeklyTimetable from '@/components/PersonalWeeklyTimetable';
import { apiFetch } from '@/lib/api';
import SchoolLibrary from '@/components/SchoolLibrary';
import LessonVideos from '@/components/LessonVideos';
import LessonWhiteboard from '@/components/LessonWhiteboard';
import LessonInteractions from '@/components/LessonInteractions';
import SchoolHomework from '@/components/SchoolHomework';
import PracticeLearning from '@/components/PracticeLearning';
import StudyGuide from '@/components/StudyGuide';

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

function validJoinResponse(response: JoinResponse, sessionId: string): boolean {
  return Boolean(response && response.session_id === sessionId &&
    typeof response.room_code === 'string' && /^[a-zA-Z0-9_-]{1,128}$/.test(response.room_code) &&
    typeof response.title_ar === 'string' && response.title_ar.trim() &&
    typeof response.attendance_recorded === 'boolean');
}

export default function StudentPortalPage() {
  const [sessions, setSessions] = useState<ClassroomSession[]>([]);
  const [joinedRoom, setJoinedRoom] = useState<JoinResponse | null>(null);
  const [lowBandwidth, setLowBandwidth] = useState(false);
  const [showWhiteboard,setShowWhiteboard]=useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const [scheduleState, setScheduleState] = useState<'loading' | 'ready' | 'error'>('loading');
  const [scheduleError, setScheduleError] = useState<string | null>(null);
  const [scheduleRevision, setScheduleRevision] = useState(0);
  const [joining, setJoining] = useState<string | null>(null);
  const joinLock = useRef(false);

  useEffect(() => {
    let active = true;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let controller: AbortController | undefined;
    let inFlight=false;
    setScheduleState('loading');
    setScheduleError(null);
    async function refresh(){
      if(!active||inFlight)return;
      inFlight=true;
      if(timer)clearTimeout(timer);
      controller=new AbortController();
      const timeout=setTimeout(()=>controller?.abort(),15000);
      try{
        const next=await apiFetch<ClassroomSession[]>('/classrooms/my-schedule',{cache:'no-store',signal:controller.signal});
        if(!active)return;
        if(!Array.isArray(next))throw new Error('استجابة جدول الحصص غير صالحة');
        setSessions(next);setScheduleState('ready');setScheduleError(null);
        setJoinedRoom(prev=>prev&&next.some(s=>s.session_id===prev.session_id&&s.session_status==='live')?prev:null);
      }catch(err){
        if(active){setScheduleState('error');setScheduleError(err instanceof Error?err.message:'تعذر تحديث جدول الحصص');}
      }finally{
        clearTimeout(timeout);inFlight=false;
        if(active)timer=setTimeout(refresh,5000);
      }
    }
    const onFocus=()=>{if(document.visibilityState==='visible')void refresh();};
    void refresh();
    window.addEventListener('focus',onFocus);
    document.addEventListener('visibilitychange',onFocus);
    return ()=>{active=false;controller?.abort();if(timer)clearTimeout(timer);window.removeEventListener('focus',onFocus);document.removeEventListener('visibilitychange',onFocus);};
  }, [scheduleRevision]);

  async function handleJoinClass(sessionId: string, useLowBw: boolean) {
    if (joinLock.current || scheduleState !== 'ready' || !sessions.some(s => s.session_id === sessionId && s.session_status === 'live')) return;
    if (joinedRoom?.session_id === sessionId && lowBandwidth === useLowBw && joinedRoom.attendance_recorded === true) return;
    joinLock.current = true;
    setJoining(sessionId);
    setErrorMsg(null);
    try {
      const res = await apiFetch<JoinResponse>(
        `/live-sessions/${sessionId}/join?low_bandwidth=${useLowBw}`,
        { method: 'POST' }
      );
      if (!validJoinResponse(res, sessionId)) throw new Error('تعذر التحقق من استجابة القاعة المطلوبة');
      setJoinedRoom(res);
      setLowBandwidth(useLowBw);
      if (joinedRoom?.session_id !== sessionId) setShowWhiteboard(false);
    } catch (err: unknown) {
      setErrorMsg(err instanceof Error ? err.message : 'تعذر دخول القاعة الصفية');
    } finally {
      joinLock.current = false;
      setJoining(null);
    }
  }

  // توليد نفس معرّف غرفة البث المطابق لغرفة المعلم
  const rawRoomKey =
    joinedRoom?.room_code || joinedRoom?.session_id || 'default_class';
  const safeRoom = `taiz_edu_${rawRoomKey}`.replace(/[^a-zA-Z0-9_]/g, '_');
  const studentParams=new URLSearchParams({room:safeRoom,view:safeRoom+'_teacher',solo:'',autostart:''});
  if(lowBandwidth)studentParams.set('novideo','1');
  const studentStreamUrl='https://vdo.ninja/?'+studentParams.toString();
  const [playerRevision,setPlayerRevision]=useState(0);

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main id="main-content" className="teds-dashboard">
        <WorkspaceNav title="رحلتي التعليمية" items={[["#education-card","بطاقتي التعليمية"],["#student-bag","حقيبتي الرقمية"],["#student-achievements","إنجازاتي التعليمية"],["#workspace-overview","الحصص المباشرة"],["#personal-weekly-timetable","الجدول الأسبوعي"],["#attendance-report","كشف الحضور"],["#homework","واجباتي"],["#practice-learning","التدريبات"],["#study-guide","مراجعة شخصية"],["#lesson-videos","الدروس المسجلة"],["#student-library","مكتبتي"],["/dashboard/exams","الاختبارات والنتائج"]]}/><div id="workspace-overview" className="teds-dashboard-content space-y-6">
        <div className="bg-white rounded-2xl border-2 border-[#0B2D5B] p-6 shadow-sm flex flex-wrap justify-between items-center gap-4">
          <div>
            <span className="text-xs font-bold px-3 py-1 rounded-full bg-[#0B2D5B]/10 text-[#0B2D5B]">
              بوابة الطالب • فصول مدرستك المباشرة
            </span>
            <h2 className="text-2xl font-extrabold text-[#0B2D5B] mt-2">
              جدول حصصي المباشرة اليوم في مدرستي
            </h2>
            <p className="text-xs text-slate-500">
              شاهد شرح معلمك بالصوت والصورة على السبورة العادية أو الدفتر. يمكنك اختيار وضع الصوت عند ضعف الإنترنت، ثم مراجعة التسجيل عبر أرشيف الدروس.
            </p>
          </div>

          <button
            type="button"
            disabled={joining !== null || (Boolean(joinedRoom) && scheduleState !== 'ready')}
            aria-pressed={lowBandwidth}
            onClick={() => {
              if (joinLock.current) return;
              const nextVal = !lowBandwidth;
              if (joinedRoom) void handleJoinClass(joinedRoom.session_id, nextVal);
              else setLowBandwidth(nextVal);
            }}
            className="px-4 py-2.5 rounded-xl bg-[#D4AF37] text-[#071E3D] font-extrabold text-xs shadow"
          >
            {lowBandwidth
              ? '📶 وضع الإنترنت الضعيف: مفعّل (صوت فقط)'
              : '📶 التبديل لوضع الإنترنت الضعيف (صوت فقط)'}
          </button>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-2">
          <p className="text-sm text-slate-600">الحصص المفتوحة الآن: {sessions.filter(s=>s.session_status==='live').length} — تحديث تلقائي كل 5 ثوانٍ عند نجاح الاتصال.</p>
          <button type="button" disabled={joining!==null} onClick={()=>setScheduleRevision(v=>v+1)} className="rounded-lg border border-[#0B2D5B] px-3 py-2 font-bold text-[#0B2D5B] text-sm">تحديث البث المباشر</button>
        </div>
        {scheduleState === 'loading' && <p role="status" className="text-sm text-slate-600">جارٍ تحميل جدول الحصص...</p>}
        {scheduleState === 'error' && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-red-800">
          <p>{scheduleError}</p><button type="button" disabled={joining !== null} onClick={() => setScheduleRevision(v => v + 1)} className="mt-2 font-bold underline">إعادة تحميل الجدول</button>
        </div>}
        {scheduleState === 'ready' && sessions.length === 0 && <p role="status" className="teds-panel p-4 text-slate-600">لا توجد حصص في الجدول المتاح حالياً. يمكنك مراجعة الدروس المسجلة والواجبات.</p>}
        {joining !== null && <p role="status" className="text-sm text-slate-600">جارٍ الاتصال بالقاعة...</p>}
        {errorMsg && (
          <div role="alert" className="p-4 rounded-xl bg-red-50 border border-red-300 text-red-800 text-sm font-bold">
            🔒 {errorMsg}
          </div>
        )}

        {/* Active Classroom Live Video Player */}
        {joinedRoom && (
          <div className="rounded-2xl bg-[#071E3D] text-white p-6 border-2 border-[#D4AF37] shadow-xl space-y-4">
            <div className="flex flex-wrap justify-between items-center gap-2 border-b border-white/15 pb-3">
              <div>
                <p className="text-xs font-bold text-slate-200">تم قبول طلب الانضمام إلى القاعة؛ تحقق من تشغيل البث أدناه.</p>
                <p role="status" className={`text-xs font-bold mt-1 ${joinedRoom.attendance_recorded === true ? 'text-emerald-300' : 'text-amber-200'}`}>
                  {joinedRoom.attendance_recorded === true ? '✓ الحضور مؤكد في السجل' : 'لم يُؤكد تسجيل الحضور؛ يمكنك إعادة التحقق أو مراجعة إدارة المدرسة.'}
                </p>
                {joinedRoom.attendance_recorded !== true && <button type="button" disabled={joining !== null || scheduleState !== 'ready' || !sessions.some(s => s.session_id === joinedRoom.session_id && s.session_status === 'live')} onClick={() => void handleJoinClass(joinedRoom.session_id, lowBandwidth)} className="text-xs text-amber-200 underline mt-1">إعادة التحقق من الحضور</button>}
                <h3 className="text-xl font-extrabold mt-1">{joinedRoom.title_ar}</h3>
                <p className="text-xs text-slate-300 font-mono">
                  رمز القاعة: {joinedRoom.room_code}
                </p>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                <span className="px-3 py-1 rounded-full bg-[#D4AF37]/20 border border-[#D4AF37] text-[#E8C95A] text-xs font-bold">
                  {lowBandwidth ? 'وضع الصوت فقط' : `مشاهدة شرح المعلم`}
                </span>
                <button type="button" onClick={()=>setPlayerRevision(v=>v+1)} className="px-3 py-1.5 rounded-lg bg-white/10 text-white text-xs font-bold">إعادة اتصال الفيديو</button>
                <a
                  href={studentStreamUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="px-3 py-1.5 rounded-lg bg-white/10 hover:bg-white/20 text-white text-xs font-bold"
                >
                  فتح البث في نافذة مستقلة ↗
                </a>
                <button
                  type="button"
                  disabled={joining !== null}
                  onClick={() => { if (!joinLock.current) { setJoinedRoom(null); setShowWhiteboard(false); } }}
                  className="px-3 py-1.5 rounded-lg bg-red-600 hover:bg-red-500 text-white text-xs font-bold"
                >
                  مغادرة القاعة
                </button>
              </div>
            </div>

            <div className="relative w-full h-80 md:h-[450px] bg-black rounded-xl border-2 border-[#D4AF37] overflow-hidden">
              <iframe
                key={`${joinedRoom.session_id}-${lowBandwidth ? 'audio' : 'video'}-${playerRevision}`}
                src={studentStreamUrl}
                title="البث المباشر للحصة الدراسية"
                className="w-full h-full border-0"
                allow="autoplay; fullscreen"
                allowFullScreen
              />
            </div>

            <p className="text-xs text-slate-300 text-center">
              {lowBandwidth
                ? '🎙️ وضع الصوت فقط مطلوب لتوفير الإنترنت؛ تحقق من وصول الصوت من المعلم.'
                : '📺 تابع شرح المعلم على السبورة العادية أو الدفتر. يمكنك تكبير الفيديو إلى ملء الشاشة لقراءة الكتابة. إذا لم تظهر الصورة، تحقق من الاتصال وانتظر تشغيل كاميرا المعلم.'}
            </p>
          </div>
        )}

        {joinedRoom&&sessions.find(s=>s.session_id===joinedRoom.session_id)?.room_scope==='school'&&<LessonInteractions key={joinedRoom.session_id} sessionId={joinedRoom.session_id} />}
        {/* List of Student's School Classes */}
        <div className="grid md:grid-cols-2 gap-5">
          {sessions.map((s) => (
            <div
              key={s.session_id}
              className="bg-white rounded-xl border border-slate-200 p-5 shadow-sm space-y-3"
            >
              <div className="flex justify-between items-center">
                <span className="text-xs font-bold px-2.5 py-0.5 rounded-full bg-[#0B2D5B]/10 text-[#0B2D5B]">
                  {s.room_scope === 'central_shared'
                    ? 'قاعة مركزية لمكتب التربية'
                    : s.school_name_ar}
                </span>
                <span
                  className={`text-xs font-bold px-2.5 py-0.5 rounded-full ${
                    s.session_status === 'live'
                      ? 'bg-red-100 text-red-700'
                      : 'bg-slate-100 text-slate-700'
                  }`}
                >
                  {s.session_status === 'live' ? '● جلسة مفتوحة' : 'مجدولة'}
                </span>
              </div>

              <h3 className="text-lg font-extrabold text-[#0B2D5B]">{s.title_ar}</h3>
              <p className="text-xs text-slate-600">
                المعلم: <strong>{s.lecturer_name_ar}</strong> • الشعبة:{' '}
                <strong>{s.section_name}</strong>
              </p>

              <p className="text-xs text-slate-600">{new Date(s.scheduled_start).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})}</p>
              <button
                type="button"
                disabled={scheduleState !== 'ready' || joining !== null || s.session_status !== 'live' || joinedRoom?.session_id === s.session_id}
                onClick={() => handleJoinClass(s.session_id, lowBandwidth)}
                className="w-full py-2.5 rounded-lg bg-[#168578] text-white font-extrabold text-sm hover:brightness-105 transition"
              >
                {joining === s.session_id ? 'جارٍ الاتصال...' : joinedRoom?.session_id === s.session_id ? 'أنت داخل القاعة' : s.session_status === 'live' ? 'دخول قاعة الدرس وتسجيل الحضور' : 'بانتظار بدء المعلم'}
              </button>
            </div>
          ))}
        </div>
        {joinedRoom&&sessions.find(s=>s.session_id===joinedRoom.session_id)?.room_scope==='school'&&<section className="teds-panel p-4 space-y-3">
          <button type="button" aria-expanded={showWhiteboard} className="text-sm font-bold underline text-[#0B2D5B]" onClick={()=>setShowWhiteboard(v=>!v)}>{showWhiteboard?'إخفاء السبورة الإلكترونية':'عرض السبورة الإلكترونية إذا استخدمها المعلم (اختياري)'}</button>
          {showWhiteboard&&<LessonWhiteboard key={joinedRoom.session_id} sessionId={joinedRoom.session_id} />}
        </section>}
        <PersonalWeeklyTimetable />
        <AttendanceReport />
        <SchoolHomework />
        <EducationCard />
        <section id="student-bag" className="teds-panel teds-student-bag" aria-labelledby="student-bag-title">
          <div className="teds-bag-heading"><div><span className="portal-section-kicker">مساحتك التعليمية</span><h2 id="student-bag-title">حقيبتي الرقمية</h2><p>الكتب والواجبات والدروس والمراجعة في مكان واحد.</p></div><svg aria-hidden="true" viewBox="0 0 24 24" width="44" height="44" fill="none" stroke="currentColor" strokeWidth="1.25" strokeLinecap="round" strokeLinejoin="round"><path d="M8 6V4a4 4 0 0 1 8 0v2M5 6h14l2 15H3zM3 12h18M9 12v4h6v-4"/></svg></div>
          <div className="teds-bag-grid">{[
            ['#student-library','المكتبة المدرسية','الكتب والمواد المصرّح بها'],
            ['#homework','دفتر الواجبات','التسليم والتصحيح'],
            ['#lesson-videos','أرشيف الدروس','التسجيلات المعتمدة'],
            ['#practice-learning','دفتر التدريبات','التمارين وبنك الأسئلة'],
            ['#study-guide','دليل المراجعة','توصيات حسب تدريباتك'],
            ['/dashboard/exams','الاختبارات','الاختبارات والنتائج المنشورة']
          ].map(([href,title,description],i)=><Link key={href} href={href} prefetch={false} className="teds-bag-item"><span aria-hidden="true" className="teds-bag-index">{String(i+1).padStart(2,'0')}</span><strong>{title}</strong><span>{description}</span><span aria-hidden="true" className="teds-bag-arrow">←</span></Link>)}</div>
        </section>
        <section id="student-achievements" className="teds-panel teds-achievement" aria-labelledby="student-achievement-title">
          <div className="teds-achievement-heading"><span className="portal-section-kicker">مسار الإنجاز</span><h2 id="student-achievement-title">إنجازاتي التعليمية</h2><p>راجع إنجازاتك الفعلية في السجلات التعليمية المعتمدة، دون احتساب أوسمة أو درجات افتراضية.</p></div>
          <div className="teds-bag-grid"><a className="teds-bag-item" href="#homework"><strong>الواجبات والتصحيح</strong><span>متابعة التسليم والدرجات في سجل الواجبات.</span></a><a className="teds-bag-item" href="#study-guide"><strong>تقدم المراجعة</strong><span>مؤشرات إجابات التدريبات من دليل المراجعة.</span></a><Link prefetch={false} className="teds-bag-item" href="/dashboard/exams"><strong>نتائجي المنشورة</strong><span>النتائج التي اعتمدتها المدرسة.</span></Link></div>
        </section>
        
        <PracticeLearning />
        <StudyGuide />
        <div id="lesson-videos"><LessonVideos mode="student" /></div>
        <div id="student-library"><SchoolLibrary /></div>
      </div></main>
    </div>
  );
}
