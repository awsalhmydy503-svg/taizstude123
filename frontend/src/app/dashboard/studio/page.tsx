'use client';

import { useEffect, useRef, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import WorkspaceNav from '@/components/WorkspaceNav';
import OfficialExamAdmin from '@/components/OfficialExamAdmin';
import { apiFetch } from '@/lib/api';
import SchoolLibrary from '@/components/SchoolLibrary';
import LessonVideos from '@/components/LessonVideos';
import LessonWhiteboard from '@/components/LessonWhiteboard';
import LessonInteractions from '@/components/LessonInteractions';
import SchoolHomework from '@/components/SchoolHomework';
import PracticeLearning from '@/components/PracticeLearning';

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
  const [method,setMethod]=useState<'board'|'notebook'|'screen'>('board');
  const [opening,setOpening]=useState(false);
  const openingLock=useRef(false);
  const [rear,setRear]=useState(true);
  const methods=[
    {id:'board' as const,title:'السبورة العادية أو المنزلية',icon:'▤',description:'وجّه الهاتف أو الكاميرا نحو السبورة واشرح بالقلم كما في الصف.'},
    {id:'notebook' as const,title:'الدفتر والورقة',icon:'✎',description:'ثبّت الهاتف فوق الدفتر بحيث تظهر الكتابة بوضوح.'},
    {id:'screen' as const,title:'مشاركة شاشة الكمبيوتر',icon:'▣',description:'خيار إضافي لمن يشرح باستخدام ملفات أو عروض رقمية.'}
  ];

  const rawRoomKey = session?.room_code || session?.session_id || 'default_class';
  const safeRoom = `taiz_edu_${rawRoomKey}`.replace(/[^a-zA-Z0-9_]/g, '_');
  const bitrate = lowBwMode ? 350 : 1500;

  const params=new URLSearchParams({room:safeRoom,push:safeRoom+'_teacher',outboundvideobitrate:String(bitrate),maxvideobitrate:String(bitrate)});
  if(method==='screen'){params.set('screenshare','');}
  else{
    params.set('webcam','');
    if(rear)params.set('facing','rear');
    params.set('width','1280');params.set('height','720');
  }
  const streamUrl='https://vdo.ninja/?'+params.toString();

  const handleJoinRoom = async () => {
    if (!session || openingLock.current || !['scheduled','live'].includes(session.session_status)) return;
    openingLock.current=true;
    setOpening(true);
    try {
      if (!isLive && !(await onStartLive())) return;
      setJoined(true);
    } finally {openingLock.current=false;setOpening(false);}
  };

  return (
    <div className="space-y-4">
      <section className="rounded-xl bg-white/10 border border-white/20 p-4 space-y-3">
        <h3 className="text-base font-extrabold text-[#E8C95A]">كيف تريد شرح الدرس؟</h3>
        <p className="text-sm text-slate-200">لا تحتاج إلى سبورة إلكترونية أو برنامج إضافي. اختر طريقة الشرح التي اعتدت عليها.</p>
        <div className="grid sm:grid-cols-3 gap-2">
          {methods.map(m=><button key={m.id} type="button" disabled={joined||opening} aria-pressed={method===m.id} onClick={()=>setMethod(m.id)}
            className={'text-right rounded-xl border p-3 space-y-2 disabled:opacity-70 '+(method===m.id?'bg-white text-[#0B2D5B] border-[#D4AF37] border-2':'bg-black/20 text-white border-white/20')}>
            <span className="block text-xl" aria-hidden="true">{m.icon}</span><strong className="block text-sm">{m.title}</strong><span className="block text-xs leading-relaxed">{m.description}</span>
          </button>)}
        </div>
        {method!=='screen'&&<label className="flex items-center gap-2 text-sm"><input type="checkbox" checked={rear} disabled={joined||opening} onChange={e=>setRear(e.target.checked)}/> تفضيل الكاميرا الخلفية للهاتف (يمكن اختيار كاميرا أخرى عند بدء التصوير)</label>}
        {method==='screen'&&<p className="text-xs text-amber-200">مشاركة الشاشة مخصصة للمتصفحات والأجهزة التي تدعمها؛ على الهاتف يوصى بالشرح بالكاميرا.</p>}
        <div className="rounded-lg bg-black/20 p-3 text-sm space-y-2">
          <strong>ثلاث خطوات للمعلم</strong>
          <p>١. ثبّت الهاتف أو الكاميرا، وضعها أفقياً عند الإمكان. وجّهها إلى {method==='notebook'?'الدفتر أو الورقة':method==='board'?'السبورة العادية':'المادة التعليمية التي تريد عرضها'}.</p>
          <p>٢. افتح الكاميرا أو مشاركة الشاشة واسمح باستخدام الميكروفون عند الطلب. تحقق من وضوح الصوت والكتابة في المعاينة.</p>
          <p>٣. ابدأ الشرح بطريقتك المعتادة، ثم أغلق الحصة عند الانتهاء.</p>
          {method!=='screen'&&<p className="text-xs text-amber-200">استخدم إضاءة جيدة وقلمًا واضحًا، وقرّب الكاميرا عند صغر الخط. لا تصور الطلاب أو معلوماتهم الشخصية.</p>}
        </div>
        <p className="text-xs text-slate-300">للبث من الهاتف: افتح موقع المنصة على الهاتف نفسه، وسجّل الدخول بحسابك واختر الحصة. استخدم جهاز تصوير واحداً لكل حصة، وأبقِ نافذة التصوير مفتوحة.</p>
      </section>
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
              disabled={!session || opening || ['ended','cancelled'].includes(session.session_status)}
              className="px-3.5 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-bold"
            >
              {opening?'جارٍ فتح الحصة...':method==='screen'?'فتح مشاركة الشاشة':'فتح الكاميرا والميكروفون'}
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
          {joined&&<p className="text-xs text-slate-300">لتغيير طريقة التصوير أغلق نافذة الفيديو أولاً.</p>}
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
              اختر طريقة الشرح أعلاه، ثم افتح الكاميرا أو مشاركة الشاشة. عند ظهور معاينة التصوير اختر الجهاز المناسب وتأكد من وضوح الكتابة قبل متابعة الشرح.
            </p>
            {lowBwMode && (
              <p className="text-xs text-amber-300">
                وضع الإنترنت الضعيف يطلب معدل فيديو أقل. إذا لم تظهر الكتابة بوضوح، قرّب الكاميرا أو استخدم الوضع العادي.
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
  const actionLock=useRef(false);
  const [busy,setBusy]=useState(false);
  const [showWhiteboard,setShowWhiteboard]=useState(false);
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
    if (actionLock.current || activeSession?.session_id!==session.session_id || session.session_status!=='scheduled') return false;
    actionLock.current=true;setBusy(true);
    try {
      const res = await apiFetch<{ message_ar: string }>(
        `/live-sessions/${session.session_id}/start`,
        {
          method: 'POST',
        }
      );
      setActiveSession({ ...session, session_status: 'live' });
      setStatusMsg(res.message_ar);
      await loadSchedule();
      return true;
    } catch (err: unknown) {
      setStatusMsg(err instanceof Error ? err.message : 'تعذر بدء البث');
      return false;
    } finally {actionLock.current=false;setBusy(false);}
  }

  async function handleEndBroadcast(session: ClassroomSession) {
    if (actionLock.current || activeSession?.session_id!==session.session_id || session.session_status!=='live') return;
    actionLock.current=true;setBusy(true);
    try {
      const res = await apiFetch<{ message_ar: string }>(
        `/live-sessions/${session.session_id}/end`,
        {
          method: 'POST',
        }
      );
      setActiveSession({ ...session, session_status: 'ended' });
      setStatusMsg(res.message_ar);
      await loadSchedule();
    } catch (err: unknown) {
      setStatusMsg(err instanceof Error ? err.message : 'تعذر إنهاء الحصة');
    } finally {actionLock.current=false;setBusy(false);}
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main id="main-content" className="max-w-7xl w-full mx-auto px-4 py-8 space-y-6">
        <WorkspaceNav title="استوديو المعلم" items={[["#official-exam-admin","إعداد الاختبارات"],["#homework","الواجبات"],["#practice-learning","بنك الأسئلة"],["#teacher-videos","أرشيف الدروس"],["#teacher-library","المكتبة"]]}/>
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
                disabled={busy}
                aria-pressed={lowBwMode}
                onClick={() => {if(!actionLock.current)setLowBwMode(v=>!v);}}
                className="px-4 py-2 rounded-lg bg-[#D4AF37] text-[#071E3D] font-extrabold text-xs"
              >
                {lowBwMode
                  ? '📶 وضع الإنترنت الضعيف: مفعّل'
                  : '📶 جودة الفيديو العادية'}
              </button>
              {activeSession && (
                <>
                  <button
                    type="button"
                    disabled={busy||activeSession.session_status!=='scheduled'}
                    onClick={() => handleStartBroadcast(activeSession)}
                    className="px-4 py-2 rounded-lg bg-[#168578] text-white font-bold text-xs"
                  >
                    فتح جلسة الحصة
                  </button>
                  <button
                    type="button"
                    disabled={busy||activeSession.session_status!=='live'}
                    onClick={() => handleEndBroadcast(activeSession)}
                    className="px-4 py-2 rounded-lg bg-red-600 text-white font-bold text-xs"
                  >
                    ⏹ إنهاء الحصة وإصدار التقرير
                  </button>
                </>
              )}
            </div>
          </div>

          {busy&&<p role="status" className="text-sm text-slate-200">جارٍ تنفيذ طلب الحصة، يرجى عدم تغييرها.</p>}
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
                  <select disabled={busy} value={stage} onChange={e=>{if(actionLock.current)return;const value=e.target.value;setStage(value);setActiveSession(sessions.find(s=>value==="all"||s.studio_stage===value)||null);}} className="block w-full rounded-lg bg-white text-[#0B2D5B] p-2 mt-1">
                    <option value="all">جميع المراحل</option><option value="primary">الأساسي</option><option value="middle">الإعدادي</option><option value="secondary">الثانوي</option><option value="shared">المشترك</option>
                  </select>
                </label>
                {visible.length===0&&<p>لا توجد حصص في هذا الاستوديو.</p>}
                {visible.map((s) => (
                  <button type="button"
                    key={s.session_id}
                    disabled={busy}
                    aria-pressed={activeSession?.session_id===s.session_id}
                    onClick={() => {if(!actionLock.current)setActiveSession(s);}}
                    className={`w-full text-right p-2.5 rounded-lg border text-xs space-y-1 disabled:opacity-60 ${
                      activeSession?.session_id === s.session_id
                        ? 'bg-[#0B2D5B] border-[#D4AF37]'
                        : 'bg-black/25 border-white/10'
                    }`}
                  >
                    <div className="font-bold">{s.title_ar}</div>
                    <p className="text-xs">{new Date(s.scheduled_start).toLocaleString('ar-YE',{timeZone:'Asia/Aden'})}</p>
                    <div className="flex justify-between text-slate-300">
                      <span>{s.section_name}</span>
                      <span className="font-bold text-[#E8C95A]">{({live:'مفتوحة',scheduled:'مجدولة',ended:'منتهية',cancelled:'ملغاة'} as Record<string,string>)[s.session_status]||'حالة غير معروفة'}</span>
                    </div>
                  </button>
                ))}
              </div>

              <div className="bg-white/10 rounded-xl p-4 border border-white/15 space-y-2">
                <h3 className="text-sm font-extrabold text-[#E8C95A]">
                  سجلات الحضور الأخيرة ({attendance.length})
                </h3>
                <p className="text-xs text-slate-300">سجل آخر الحصص المتاحة، وليس عدّاداً للمتصلين الآن.</p>
                <div className="max-h-36 overflow-y-auto space-y-1.5 text-xs">
                  {attendance.map((a) => (
                    <div key={a.id} className="p-2 rounded bg-black/30 flex justify-between">
                      <span>{a.student_name_ar}</span>
                      <span className="text-emerald-300 font-bold">{a.status === "present" ? "حاضر" : a.status === "absent" ? "غائب" : a.status === "late" ? "متأخر" : a.status === "excused" ? "بعذر" : a.status}</span>
                    </div>
                  ))}
                  {attendance.length === 0 && (
                    <p className="text-slate-300">لا توجد سجلات حضور معروضة حالياً.</p>
                  )}
                </div>
              </div>
            </div>
          </div>
        </div>
        {activeSession?.session_status==='live'&&activeSession.room_scope==='school'&&<LessonInteractions key={activeSession.session_id} sessionId={activeSession.session_id} teacher />}
        {activeSession?.session_status==='live'&&activeSession.room_scope==='school'&&<section className="teds-panel p-4 space-y-3">
          <button type="button" aria-expanded={showWhiteboard} onClick={()=>setShowWhiteboard(v=>!v)} className="font-bold text-[#0B2D5B] underline">{showWhiteboard?'إخفاء السبورة الإلكترونية':'أدوات إضافية اختيارية: فتح السبورة الإلكترونية'}</button>
          <p className="text-xs text-slate-600">لا تحتاج إلى هذه الأداة للشرح بالكاميرا على السبورة العادية أو الدفتر.</p>
          {showWhiteboard&&<LessonWhiteboard key={activeSession.session_id} sessionId={activeSession.session_id} editable />}
        </section>}
        <OfficialExamAdmin />
        <SchoolHomework teacher />
        <PracticeLearning teacher />
        <div id="teacher-videos"><LessonVideos mode="teacher" /></div>
        <div id="teacher-library"><SchoolLibrary /></div>
      </main>
    </div>
  );
}
