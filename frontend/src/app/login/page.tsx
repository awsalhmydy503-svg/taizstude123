'use client';

import { useEffect, useState } from 'react';
import { useRouter } from 'next/navigation';
import MinisterialHeader from '@/components/MinisterialHeader';
import { ApiError, apiFetch, hasIsolatedDemoLogin, isProductionPortal, prepareDemoLogin } from '@/lib/api';

import FirstRegistration from '@/components/FirstRegistration';
export default function LoginPage() {
  const [register,setRegister]=useState(true);
  useEffect(()=>{if(localStorage.getItem('taiz_registered')||localStorage.getItem('taiz_edu_user')||new URLSearchParams(location.search).has('signin'))setRegister(false);},[]);
  const router = useRouter();
  const [username, setUsername] = useState('');
  const [showPassword,setShowPassword]=useState(false);
  const [password, setPassword] = useState('');
  const [mfaCode, setMfaCode] = useState('');
  const [needsCode, setNeedsCode] = useState(false);
  function resetVerification() {
    setNeedsCode(false);
    setMfaCode('');
    setError(null);
  }
  const [roleCode, setRoleCode] = useState('student');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const demoEnabled = process.env.NEXT_PUBLIC_ENABLE_DEMO_LOGIN === "true";

  const [phoneDemo,setPhoneDemo]=useState(false);
  useEffect(()=>{if(hasIsolatedDemoLogin && new URLSearchParams(location.search).has('demo')){setPhoneDemo(true);setRegister(false);}},[]);
  const isDemo = username.trim() === 'demo.taiz' || (phoneDemo && /^(?:\+967|00967)?7\d{8}$/.test(username.trim()));
  const preparingDemo = hasIsolatedDemoLogin && isDemo;
  const [demoStatus, setDemoStatus] = useState<'idle' | 'starting' | 'ready' | 'unavailable'>('idle');

  useEffect(() => {
    if (!preparingDemo) {
      setDemoStatus('idle');
      return;
    }
    const controller = new AbortController();
    const deadline = window.setTimeout(() => controller.abort(), 150_000);
    let active = true;
    setDemoStatus('starting');
    prepareDemoLogin(controller.signal)
      .then(() => { if (active) setDemoStatus('ready'); })
      .catch(() => { if (active) setDemoStatus('unavailable'); })
      .finally(() => window.clearTimeout(deadline));
    return () => {
      active = false;
      window.clearTimeout(deadline);
      controller.abort();
    };
  }, [preparingDemo]);

  async function handleLogin(e: React.FormEvent) {
    e.preventDefault();
    if (busy || (preparingDemo && demoStatus === 'starting')) return;
    setError(null);
    setBusy(true);
    const controller = new AbortController();
    const deadline = window.setTimeout(() => controller.abort(), 15000);
    try {
      const res = await apiFetch<{
        access_token: string;
        user: { role_code: string; full_name_ar: string };
      }>('/auth/login', {
        method: 'POST',
        signal: controller.signal,
        body: JSON.stringify({ username: username.trim().replace(/[٠-٩]/g,c=>String('٠١٢٣٤٥٦٧٨٩'.indexOf(c))).replace(/^(?:\+967|00967)(7\d{8})$/,'$1'), password, mfaCode: mfaCode || null, roleCode: isDemo ? roleCode : null }),
      });

      localStorage.setItem('taiz_registered','1');
      localStorage.setItem('taiz_edu_token', res.access_token);
      localStorage.setItem('taiz_edu_user', JSON.stringify(res.user));

      switch (res.user.role_code) {
        case 'school_principal':
          router.push('/dashboard/school');
          break;
        case 'lecturer':
          router.push('/dashboard/studio');
          break;
        case 'student':
          router.push('/dashboard/student');
          break;
        case 'guardian':
          router.push('/dashboard/guardian');
          break;
        case 'exam_committee':
          router.push('/dashboard/exams');
          break;
        case 'supervisor':
          router.push('/dashboard/supervision');
          break;
        case 'noc_soc_engineer':
          router.push('/dashboard/noc');
          break;
        default:
          router.push('/dashboard/central');
      }
    } catch (err: unknown) {
      if (err instanceof ApiError && err.code === 'MFA_INVALID' && !needsCode) {
        setNeedsCode(true);
        return;
      }
      setError(controller.signal.aborted ? 'انتهت مهلة الاتصال (15 ثانية). قد يكون الخادم في طور الاستيقاظ؛ تحقق من الإنترنت وأعد المحاولة.' : err instanceof TypeError ? 'تعذر الاتصال بخادم المنصة. تحقق من اتصال الإنترنت ثم أعد المحاولة.' : err instanceof Error ? err.message : 'فشل تسجيل الدخول');
    } finally {
      window.clearTimeout(deadline);
      setBusy(false);
    }
  }

  function fillPreset(user: string, mfa = '') {
    if (!demoEnabled) return;
    resetVerification();
    setUsername(user);
    setPassword('TaizEdu@2026');
    setMfaCode(mfa);
    setError(null);
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main id="main-content" className="flex-1 teds-auth-shell">
        <aside className="hidden lg:flex flex-col justify-center gap-6 bg-[#0B2D5B] text-white rounded-r-3xl border-y border-r border-[#D4AF37] p-12"><img src="/images/taiz-digital-mark.svg" alt="علامة المنصة" className="w-32 h-32"/><h2 className="text-4xl font-extrabold leading-tight">مدرستك الرقمية<br/><span className="text-[#F3D778]">أينما كنت</span></h2><p className="text-blue-100 leading-8">بوابة موحدة تربط الطالب والمعلم والأسرة وإدارة المدرسة في منظومة تعليمية واحدة.</p><p className="text-sm text-[#F3D778]">معاً .. نبني جيلاً متعلماً ومبدعاً</p></aside>
        <div className="w-full bg-white rounded-3xl lg:rounded-r-none border border-slate-200 p-6 md:p-10 shadow-lg space-y-5">
          <div className="flex flex-wrap gap-2"><a href="/register" className="teds-view-control">طلب حساب من الكشف المرجعي / متابعة</a><a href="/activate" className="teds-view-control">تفعيل الحساب برمز المدرسة</a></div>
          {register ? <FirstRegistration onLogin={phone=>{if(phone)setUsername(phone);setRegister(false);}}/> : <>
          <button className="underline" onClick={()=>setRegister(true)}>التسجيل لأول مرة</button>
          <div className="text-center space-y-2">
            <img
              src="/images/official-emblem.jpg"
              alt="الشعار الرسمي"
              className="w-24 h-18 mx-auto rounded-lg border border-[#0B2D5B]"
            />
            <h2 className="text-xl font-extrabold text-[#0B2D5B]">تسجيل الدخول الموحد (SSO)</h2>
            <p className="text-xs text-slate-500">مكتب التربية والتعليم بمحافظة تعز — المنظومة الكاملة</p>
          </div>

          {error && (
            <div role="alert" className="p-3 rounded-lg bg-red-50 border border-red-300 text-red-700 text-xs font-bold">
              {error}
            </div>
          )}

          {phoneDemo && <p role="status">دخول حساب العرض العام • أدخل رقم الاختبار ثم اختر البوابة. <button type="button" onClick={()=>{resetVerification();setPhoneDemo(false);setPassword('');setUsername('');}}>العودة للدخول المعتاد</button></p>}
          <form onSubmit={handleLogin} className="space-y-3">
            <div>
              <label className="block text-xs font-bold text-slate-700 mb-1">رقم الهاتف أو اسم المستخدم</label>
              <input
                type="text"
                required
                autoComplete="username"
                maxLength={128}
                spellCheck={false}
                value={username}
                disabled={busy}
                onChange={(e) => { resetVerification(); setUsername(e.target.value); }}
                className="w-full border border-slate-300 rounded-lg px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label className="block text-xs font-bold text-slate-700 mb-1">كلمة المرور</label>
              <input
                type={showPassword?"text":"password"}
                autoComplete="current-password"
                maxLength={256}
                required
                value={password}
                disabled={busy}
                onChange={(e) => { resetVerification(); setPassword(e.target.value); }}
                className="w-full border border-slate-300 rounded-lg px-3 py-2 text-sm"
              />
            </div>
            <button type="button" className="text-xs font-bold text-[#0B2D5B] underline" onClick={()=>setShowPassword(v=>!v)}>{showPassword?"إخفاء كلمة المرور":"إظهار كلمة المرور"}</button>
            {needsCode && <div>
              <label htmlFor="verification-code" className="block text-xs font-bold text-slate-700 mb-1">
                أدخل الرمز المكوّن من 6 أرقام من مولّد الرموز الخاص بحسابك
              </label>
              <input
                type="text"
                id="verification-code" required autoFocus pattern="[0-9]{6}"
                maxLength={6}
                value={mfaCode}
                onChange={(e) => setMfaCode(e.target.value)}
                autoComplete="one-time-code"
                inputMode="numeric"
                placeholder="رمز تطبيق المصادقة"
                className="w-full border border-slate-300 rounded-lg px-3 py-2 text-sm"
              />
            </div>}
            {isDemo && <div>
              <label htmlFor="demo-role" className="block text-xs font-bold text-slate-700 mb-1">البوابة التجريبية</label>
              <select id="demo-role" value={roleCode} disabled={busy} onChange={e=>{resetVerification();setRoleCode(e.target.value);}} className="w-full border border-slate-300 rounded-lg px-3 py-2 text-sm">
                {Object.entries({student:"الطالب",guardian:"ولي الأمر",lecturer:"المعلم",school_principal:"مدير المدرسة",supervisor:"الموجه التربوي",district_director:"إدارة المديرية",governorate_admin:"مكتب التربية",central_ops:"إدارة التعليم الإلكتروني",exam_committee:"لجنة الاختبارات",noc_soc_engineer:"الدعم الفني"}).map(([code,label])=><option key={code} value={code}>{label}</option>)}
              </select>
            </div>}
            {preparingDemo && <p role="status" className="text-xs text-slate-600">
              {demoStatus === 'starting' && 'جارٍ تهيئة خادم التجربة.'}
              {demoStatus === 'ready' && 'خادم التجربة جاهز. يمكنك تسجيل الدخول.'}
              {demoStatus === 'unavailable' && 'لم يُؤكد استعداد خادم التجربة. يمكنك محاولة تسجيل الدخول.'}
            </p>}
            <button
              type="submit"
              disabled={busy || (preparingDemo && demoStatus === 'starting')}
              className="w-full py-2.5 rounded-lg bg-[#0B2D5B] text-white font-extrabold text-sm hover:bg-[#071E3D]"
            >
              {busy ? "جارٍ تسجيل الدخول..." : "دخول إلى البوابة"}
            </button>
          </form>

          {hasIsolatedDemoLogin && <section className="rounded-xl border border-[#D4AF37] bg-slate-50 p-4 space-y-2 text-right" aria-label="تجربة المنصة">
            <h3 className="font-extrabold text-sm text-[#0B2D5B]">تجربة المنصة التعليمية</h3>
            <p className="text-xs leading-6 text-slate-600">اختر إحدى البوابات العشر، وأدخل كلمة مرور الحساب التجريبي.</p>
            <button type="button" disabled={busy} onClick={()=>{resetVerification();setUsername("demo.taiz");setPassword("");setMfaCode("");setError(null);}} className="block w-full text-center rounded-lg border border-[#0B2D5B] text-[#0B2D5B] bg-white font-bold py-2 hover:bg-blue-50">استخدام الحساب التجريبي هنا</button>
            <button type="button" disabled={busy} className="underline" onClick={()=>{resetVerification();setPhoneDemo(true);setUsername("");setPassword("");}}>تجربة البوابات برقم الاختبار</button>
          </section>}

          {demoEnabled && !isProductionPortal && <div className="bg-slate-50 p-3.5 rounded-xl border space-y-2">
            <div className="text-xs font-extrabold text-[#0B2D5B]">تعبئة سريعة لحسابات جميع البوابات (كلمة المرور: TaizEdu@2026):</div>
            <div className="grid grid-cols-2 md:grid-cols-4 gap-2 text-xs">
              <button type="button" onClick={() => fillPreset('supervisor.taiz')} className="p-2 rounded-lg bg-white border hover:border-[#0B2D5B] text-right font-bold">
                📋 موجه تربوي:<br /><span className="text-[#168578] font-mono">supervisor.taiz</span>
              </button>
              <button type="button" onClick={() => fillPreset('noc.engineer')} className="p-2 rounded-lg bg-white border hover:border-[#0B2D5B] text-right font-bold">
                🛡️ مهندس NOC:<br /><span className="text-[#168578] font-mono">noc.engineer</span>
              </button>
              <button type="button" onClick={() => fillPreset('teacher.sabri')} className="p-2 rounded-lg bg-white border hover:border-[#0B2D5B] text-right font-bold">
                🎥 معلم (الثورة):<br /><span className="text-[#0B2D5B] font-mono">teacher.sabri</span>
              </button>
              <button type="button" onClick={() => fillPreset('student.ahmed')} className="p-2 rounded-lg bg-white border hover:border-[#0B2D5B] text-right font-bold">
                🎓 طالب (الثورة):<br /><span className="text-[#0B2D5B] font-mono">student.ahmed</span>
              </button>
              <button type="button" onClick={() => fillPreset('guardian.ali')} className="p-2 rounded-lg bg-white border hover:border-[#0B2D5B] text-right font-bold">
                👨‍👧‍👦 ولي أمر:<br /><span className="text-[#0B2D5B] font-mono">guardian.ali</span>
              </button>
              <button type="button" onClick={() => fillPreset('principal.thawra')} className="p-2 rounded-lg bg-white border hover:border-[#0B2D5B] text-right font-bold">
                🏫 مدير مدرسة:<br /><span className="text-[#0B2D5B] font-mono">principal.thawra</span>
              </button>
              <button type="button" onClick={() => fillPreset('exam.committee')} className="p-2 rounded-lg bg-white border hover:border-[#0B2D5B] text-right font-bold">
                📝 لجنة الاختبارات:<br /><span className="text-[#0B2D5B] font-mono">exam.committee</span>
              </button>
              <button type="button" onClick={() => fillPreset('admin.taiz')} className="p-2 rounded-lg bg-white border hover:border-[#0B2D5B] text-right font-bold">
                🏛️ الإدارة العليا:<br /><span className="text-[#0B2D5B] font-mono">admin.taiz</span>
              </button>
            </div>
          </div>}
          </>}
        </div>
      </main>
    </div>
  );
}
