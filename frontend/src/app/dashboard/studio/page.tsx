'use client';

import { useEffect, useRef, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import WorkspaceNav from '@/components/WorkspaceNav';
import {WorkspaceScreen,ServiceLink} from '@/components/ServiceScreen';
import AttendanceManagement from '@/components/AttendanceManagement';
import OfficialExamAdmin from '@/components/OfficialExamAdmin';
import { apiFetch } from '@/lib/api';
import EducationCard from '@/components/EducationCard';
import SchoolLibrary from '@/components/SchoolLibrary';
import LessonVideos from '@/components/LessonVideos';
import LessonWhiteboard from '@/components/LessonWhiteboard';
import LessonInteractions from '@/components/LessonInteractions';
import SchoolHomework from '@/components/SchoolHomework';
import MyWeeklyTimetable from '@/components/MyWeeklyTimetable';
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

function selectAuthorizedSession(data:ClassroomSession[],previous:ClassroomSession|null,stage:string){
  if(!previous)return null;
  return data.find(s=>s.session_id===previous.session_id&&['scheduled','live'].includes(s.session_status)&&(stage==='all'||s.studio_stage===stage))||null;
}

function SharedClassRoom({
  session,
  lowBwMode,
  isLive,
  onStartLive,
  disabled,
}: {
  session: ClassroomSession | null;
  lowBwMode: boolean;
  isLive: boolean;
  onStartLive: () => Promise<boolean>;
  disabled: boolean;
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
    if (disabled || !session || openingLock.current || !['scheduled','live'].includes(session.session_status)) return;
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
        <p className="text-sm text-slate-200">اختر طريقة الشرح التي اعتدت عليها. البث الخارجي في هذه النسخة تجريبي؛ لا تعرض بيانات الطلاب قبل اعتماد حماية الوسائط.</p>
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

        </div>

        <div className="flex flex-wrap gap-2">
          {!joined ? (
            <button
              type="button"
              onClick={handleJoinRoom}
              disabled={disabled||!session||opening||!['scheduled','live'].includes(session.session_status)}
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
          {joined&&<p className="text-xs text-slate-300">داخل نافذة الفيديو اختر جهاز التصوير واضغط بدء المشاركة. ظهور المعاينة وحده لا يؤكد وصول البث للطالب.</p>}
          {!joined&&isLive&&session&&!disabled&&<a href={streamUrl} target="_blank" rel="noopener noreferrer" className="px-3.5 py-1.5 rounded-lg border border-white/30 text-white font-bold">تشغيل البث في نافذة مستقلة (بديل)</a>}
          {joined&&<p className="text-xs text-slate-300">لتغيير طريقة التصوير أغلق نافذة الفيديو أولاً. لا تستخدم نافذتين للإرسال في وقت واحد.</p>}
        </div>
      </div>

      <div className="relative w-full h-80 md:h-96 bg-black rounded-xl border-2 border-[#D4AF37] overflow-hidden flex items-center justify-center">
        {joined && isLive ? (
          <iframe
            src={streamUrl}
            title="غرفة البث المدرسي المباشر"
            className="w-full h-full border-0"
            allow="camera *; microphone *; fullscreen; display-capture; autoplay"
            allowFullScreen
          />
        ) : (
          <div className="text-center text-slate-300 px-6 space-y-2">
            <p className="text-sm font-extrabold text-[#E8C95A]">
              استوديو البث المرئي التجريبي — إرسال الوسائط للطلاب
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

function LocalCameraTest() {
  const video=useRef<HTMLVideoElement>(null);
  const stream=useRef<MediaStream|null>(null);
  const generation=useRef(0);
  const [running,setRunning]=useState(false),[pending,setPending]=useState(false),[error,setError]=useState('');
  function stop(){generation.current++;stream.current?.getTracks().forEach(t=>t.stop());stream.current=null;if(video.current)video.current.srcObject=null;setRunning(false);setPending(false);}
  useEffect(()=>()=>{generation.current++;stream.current?.getTracks().forEach(t=>t.stop());},[]);
  async function open(screen:boolean){
    stop();const id=generation.current;setPending(true);setError('');
    try{
      if(!navigator.mediaDevices)throw new Error('يتطلب اختبار التصوير اتصال HTTPS ومتصفحاً يدعم الكاميرا');
      const media=screen?await navigator.mediaDevices.getDisplayMedia({video:true,audio:true}):await navigator.mediaDevices.getUserMedia({video:true,audio:true});
      if(id!==generation.current){media.getTracks().forEach(t=>t.stop());return;}
      stream.current=media;if(video.current)video.current.srcObject=media;
      media.getVideoTracks().forEach(t=>t.addEventListener('ended',()=>{if(id===generation.current)stop();},{once:true}));
      setRunning(true);
    }catch(e){if(id===generation.current)setError(e instanceof Error&&e.name==='NotAllowedError'?'لم يتم السماح بالتصوير. راجع أذونات الكاميرا والميكروفون في المتصفح.':e instanceof Error?e.message:'تعذر فتح جهاز التصوير');}
    finally{if(id===generation.current)setPending(false);}
  }
  return <section className="rounded-xl border border-white/20 p-4 space-y-3">
    <h3 className="font-bold text-[#E8C95A]">اختبار الكاميرا والشاشة دون حصة</h3>
    <p className="text-xs text-slate-200">معاينة محلية على جهازك فقط؛ لا تُرسل الصورة أو الصوت إلى الطلاب.</p>
    <div className="flex flex-wrap gap-2">
      <button type="button" disabled={pending||running} onClick={()=>void open(false)} className="px-3 py-2 rounded-lg bg-emerald-700 text-white disabled:opacity-50">اختبار الكاميرا والميكروفون</button>
      <button type="button" disabled={pending||running} onClick={()=>void open(true)} className="px-3 py-2 rounded-lg bg-slate-700 text-white disabled:opacity-50">اختبار مشاركة الشاشة</button>
      {(running||pending)&&<button type="button" onClick={stop} className="px-3 py-2 rounded-lg bg-red-700 text-white">إيقاف المعاينة</button>}
    </div>
    {error&&<p role="alert" className="text-sm text-red-200">{error}</p>}
    <video ref={video} muted autoPlay playsInline className={running?'w-full max-h-80 bg-black rounded-lg':'hidden'}/>
  </section>;
}

export default function TeacherBroadcastStudioPage() {
  const [sessions, setSessions] = useState<ClassroomSession[]>([]);
  const [activeSession, setActiveSession] = useState<ClassroomSession | null>(null);
  const [attendance, setAttendance] = useState<AttendanceItem[]>([]);
  const [lowBwMode, setLowBwMode] = useState(false);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);
  const [stage, setStage] = useState("all");
  const actionLock=useRef(false),scheduleLock=useRef(false),scheduleVersion=useRef(0);
  const [loadingSchedule,setLoadingSchedule]=useState(true),[scheduleError,setScheduleError]=useState(''),[attendanceError,setAttendanceError]=useState('');
  const [busy,setBusy]=useState(false);
  const [showWhiteboard,setShowWhiteboard]=useState(false);
  const [demoTeacher,setDemoTeacher]=useState(false);
  useEffect(()=>{try{const u=JSON.parse(localStorage.getItem("taiz_edu_user")||"{}");setDemoTeacher(u.username==="demo.taiz"&&u.role_code==="lecturer");}catch{setDemoTeacher(false);}},[]);
  const visible = sessions.filter(s => stage === "all" || s.studio_stage === stage);

  async function loadSchedule(){
    const version=++scheduleVersion.current;
    scheduleLock.current=true;setLoadingSchedule(true);setScheduleError('');setAttendanceError('');
    setAttendance([]);
    try{
      const data=await apiFetch<ClassroomSession[]>('/classrooms/my-schedule',{cache:'no-store'});
      if(version!==scheduleVersion.current)return null;
      setSessions(data);
      setActiveSession(previous=>selectAuthorizedSession(data,previous,stage));
      try{
        const att=await apiFetch<AttendanceItem[]>('/attendance/register',{cache:'no-store'});
        if(version===scheduleVersion.current)setAttendance(att);
      }catch(err){
        if(version===scheduleVersion.current){setAttendance([]);setAttendanceError(err instanceof Error?err.message:'تعذر تحديث سجل الحضور');}
      }
      return version===scheduleVersion.current?data:null;
    }catch(err){
      if(version===scheduleVersion.current){setSessions([]);setActiveSession(null);setAttendance([]);setScheduleError(err instanceof Error?err.message:'تعذر التحقق من جدول الحصص؛ أعد تحديثه');}
      return null;
    }finally{
      if(version===scheduleVersion.current){scheduleLock.current=false;setLoadingSchedule(false);}
    }
  }

  useEffect(()=>{
    void loadSchedule();
    return ()=>{scheduleVersion.current++;scheduleLock.current=false;};
  },[]);

  async function handleDemoTest(){
    if(!demoTeacher||actionLock.current||scheduleLock.current)return;
    actionLock.current=true;setBusy(true);setStatusMsg(null);
    try{
      const result=await apiFetch<{session_id:string;message_ar:string}>('/classrooms/demo-test',{method:'POST'});
      const data=await loadSchedule();
      const lesson=data?.find(s=>s.session_id===result.session_id&&s.session_status==='live');
      if(!lesson)throw new Error('لم يتم التحقق من ظهور الحصة التجريبية في الجدول');
      setStage('all');setActiveSession(lesson);
      setStatusMsg('تم فتح جلسة الاختبار. اضغط فتح الكاميرا والميكروفون لتجربة إرسال الوسائط.');
    }catch(e){setStatusMsg(e instanceof Error?e.message:'تعذر فتح جلسة الاختبار');}
    finally{actionLock.current=false;setBusy(false);}
  }

  async function handleStartBroadcast(session: ClassroomSession) {
    if (actionLock.current || scheduleLock.current || activeSession?.session_id!==session.session_id || activeSession.session_status!=='scheduled') return false;
    actionLock.current=true;setBusy(true);
    try {
      const res = await apiFetch<{ message_ar: string }>(
        `/live-sessions/${session.session_id}/start`,
        {
          method: 'POST',
        }
      );
      setStatusMsg(res.message_ar);
      const latest=await loadSchedule();
      return !!latest?.some(s=>s.session_id===session.session_id&&s.session_status==='live');
    } catch (err: unknown) {
      await loadSchedule();
      setStatusMsg((err instanceof Error?err.message:'تعذر بدء البث')+' — تحقق من حالة الحصة قبل المحاولة مجدداً.');
      return false;
    } finally {actionLock.current=false;setBusy(false);}
  }

  async function handleEndBroadcast(session: ClassroomSession) {
    if (actionLock.current || scheduleLock.current || activeSession?.session_id!==session.session_id || activeSession.session_status!=='live') return;
    actionLock.current=true;setBusy(true);
    try {
      const res = await apiFetch<{ message_ar: string }>(
        `/live-sessions/${session.session_id}/end`,
        {
          method: 'POST',
        }
      );
      setActiveSession(null);
      setStatusMsg(res.message_ar);
      await loadSchedule();
    } catch (err: unknown) {
      await loadSchedule();
      setStatusMsg((err instanceof Error?err.message:'تعذر إنهاء الحصة')+' — تحقق من حالة الحصة قبل المحاولة مجدداً.');
    } finally {actionLock.current=false;setBusy(false);}
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main id="main-content" className="teds-dashboard">
        <WorkspaceNav title="استوديو المعلم" items={[["#workspace-overview","البث المباشر والاستوديو"],["#my-weekly-timetable","الجدول الأسبوعي"],["#attendance-management","رصد الحضور"],["#homework","الواجبات"],["#practice-learning","بنك الأسئلة"],["#official-exam-admin","إعداد الاختبارات"],["#teacher-videos","أرشيف الدروس"],["#teacher-library","المكتبة"],["#education-card","بطاقتي التعليمية"]]}/><div id="workspace-overview" className="teds-dashboard-content space-y-6">
<WorkspaceScreen id="workspace-overview">        <div className="rounded-2xl bg-gradient-to-l from-[#07172E] to-[#0D2447] text-white p-6 border-2 border-[#D4AF37] shadow-xl space-y-5">
          <div className="flex flex-wrap items-center justify-between gap-4 border-b border-white/15 pb-4">
            <div>
              <span className="inline-block px-3 py-1 rounded-full bg-red-500/20 border border-red-400 text-red-200 text-xs font-bold">
                استوديو البث المدرسي التجريبي — الوصول عبر حساب المنصة
              </span>
              <h2 className="text-xl md:text-2xl font-extrabold mt-1">
                {activeSession ? activeSession.title_ar : 'قاعة البث المدرسي'}
              </h2>
              <p className="text-xs text-slate-300">
                {activeSession?.school_name_ar} • {activeSession?.section_name}
              </p>
            </div>

            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                disabled={busy||loadingSchedule}
                aria-pressed={lowBwMode}
                onClick={() => {if(!actionLock.current&&!scheduleLock.current)setLowBwMode(v=>!v);}}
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
                    disabled={busy||loadingSchedule||activeSession.session_status!=='scheduled'}
                    onClick={() => handleStartBroadcast(activeSession)}
                    className="px-4 py-2 rounded-lg bg-[#168578] text-white font-bold text-xs"
                  >
                    فتح جلسة الحصة
                  </button>
                  <button
                    type="button"
                    disabled={busy||loadingSchedule||activeSession.session_status!=='live'}
                    onClick={() => handleEndBroadcast(activeSession)}
                    className="px-4 py-2 rounded-lg bg-red-600 text-white font-bold text-xs"
                  >
                    ⏹ إنهاء الحصة وإصدار التقرير
                  </button>
                </>
              )}
            </div>
          </div>

          <button type="button" className="px-3 py-2 rounded-lg border border-white/30 text-xs" disabled={busy||loadingSchedule} onClick={()=>{if(!actionLock.current&&!scheduleLock.current){setStatusMsg(null);void loadSchedule();}}}>تحديث جدول الحصص والحضور</button>
          {loadingSchedule&&<p role="status" className="text-sm text-slate-200">جارٍ التحقق من جدول الحصص...</p>}
          {scheduleError&&<p role="alert" className="rounded-lg bg-red-900/70 p-3 text-sm">{scheduleError}</p>}
          {busy&&<p role="status" className="text-sm text-slate-200">جارٍ تنفيذ طلب الحصة، يرجى عدم تغييرها.</p>}
          {statusMsg && (
            <div className="p-3 rounded-lg bg-amber-500/20 border border-amber-400 text-amber-100 text-sm font-bold">
              {statusMsg}
            </div>
          )}

          <LocalCameraTest />
          {demoTeacher&&<div className="rounded-lg border border-[#D4AF37] p-3 space-y-2">
            <button type="button" disabled={busy||loadingSchedule} onClick={()=>void handleDemoTest()} className="px-4 py-2 rounded-lg bg-[#168578] text-white font-bold disabled:opacity-50">إنشاء حصة بث تجريبية الآن</button>
            <p className="text-xs text-slate-200">جلسة اختبار في المدرسة الاصطناعية فقط. لا تعرض بيانات شخصية. أوقف المعاينة المحلية قبل تشغيل البث الخارجي.</p>
          </div>}
          <div className="grid md:grid-cols-3 gap-6">
            {/* Live Video Broadcast Room (replaces Digital Whiteboard) */}
            <div className="md:col-span-2">
              <SharedClassRoom
                key={activeSession?.session_id || 'no-session'}
                session={activeSession}
                disabled={busy||loadingSchedule}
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
                  <select disabled={busy||loadingSchedule} value={stage} onChange={e=>{if(actionLock.current||scheduleLock.current)return;setStage(e.target.value);setActiveSession(null);}} className="block w-full rounded-lg bg-white text-[#0B2D5B] p-2 mt-1">
                    <option value="all">جميع المراحل</option><option value="primary">الأساسي</option><option value="middle">الإعدادي</option><option value="secondary">الثانوي</option><option value="shared">المشترك</option>
                  </select>
                </label>
                {!loadingSchedule&&!scheduleError&&visible.length===0&&<p>لا توجد حصص في هذا الاستوديو.</p>}
                {!activeSession&&visible.length>0&&<p className="text-xs">اختر الحصة التي تريد فتحها.</p>}
                {visible.map((s) => (
                  <button type="button"
                    key={s.session_id}
                    disabled={busy||loadingSchedule}
                    aria-pressed={activeSession?.session_id===s.session_id}
                    onClick={() => {if(!actionLock.current&&!scheduleLock.current)setActiveSession(s);}}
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
                  سجلات الحضور الأخيرة ({attendanceError||scheduleError||loadingSchedule?'—':attendance.length})
                </h3>
                <p className="text-xs text-slate-300">سجل آخر الحصص المتاحة، وليس عدّاداً للمتصلين الآن.</p>
                {attendanceError&&<p role="alert" className="text-xs text-red-200">{attendanceError}</p>}
                <div className="max-h-36 overflow-y-auto space-y-1.5 text-xs">
                  {attendance.map((a) => (
                    <div key={a.id} className="p-2 rounded bg-black/30 flex justify-between">
                      <span>{a.student_name_ar}</span>
                      <span className="text-emerald-300 font-bold">{a.status === "present" ? "حاضر" : a.status === "absent" ? "غائب" : a.status === "late" ? "متأخر" : a.status === "excused" ? "بعذر" : a.status}</span>
                    </div>
                  ))}
                  {!loadingSchedule&&!attendanceError&&!scheduleError&&attendance.length === 0 && (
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
        </section>}</WorkspaceScreen>
<WorkspaceScreen id="attendance-management" title="رصد الحضور">        <AttendanceManagement /></WorkspaceScreen>
<WorkspaceScreen id="my-weekly-timetable" title="الجدول الأسبوعي">        <MyWeeklyTimetable teacher /></WorkspaceScreen>
<WorkspaceScreen id="homework" title="الواجبات">        <SchoolHomework teacher /></WorkspaceScreen>
<WorkspaceScreen id="practice-learning" title="بنك الأسئلة">        <PracticeLearning teacher /></WorkspaceScreen>
<WorkspaceScreen id="official-exam-admin" title="إعداد الاختبارات">        <OfficialExamAdmin /></WorkspaceScreen>
<WorkspaceScreen id="teacher-videos" title="أرشيف الدروس">        <div id="teacher-videos"><LessonVideos mode="teacher" /></div></WorkspaceScreen>
<WorkspaceScreen id="teacher-library" title="المكتبة">        <div id="teacher-library"><SchoolLibrary /></div></WorkspaceScreen>
<WorkspaceScreen id="education-card" title="بطاقتي التعليمية">        <EducationCard /></WorkspaceScreen>
      </div></main>
    </div>
  );
}
