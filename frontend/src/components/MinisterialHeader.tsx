'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import LearningAlerts from '@/components/LearningAlerts';
import { useRouter } from 'next/navigation';

interface StoredUser {
  username: string;
  full_name_ar: string;
  role_code: string;
}

export default function MinisterialHeader() {
  const router = useRouter();
  const [user, setUser] = useState<StoredUser | null>(null);

  useEffect(() => {
    try {
      const raw = localStorage.getItem('taiz_edu_user');
      if (raw) setUser(JSON.parse(raw));
    } catch {
      setUser(null);
    }
  }, []);

  function handleLogout() {
    localStorage.removeItem('taiz_edu_token');
    localStorage.removeItem('taiz_edu_user');
    setUser(null);
    router.push('/login');
  }

  return (
    <header className="sticky top-0 z-50 bg-gradient-to-l from-[#071E3D] via-[#0B2D5B] to-[#12345A] text-white border-b-4 border-[#D4AF37] shadow-lg">
      <div className="max-w-7xl mx-auto px-4 py-3 flex flex-wrap items-center justify-between gap-3">
        <Link href="/" className="flex items-center gap-3">
          <div className="w-16 h-12 rounded-lg bg-white p-0.5 border-2 border-[#D4AF37] overflow-hidden shrink-0">
            <img
              src="/images/official-emblem.jpg"
              alt="الشعار الرسمي - وزارة التربية والتعليم - مكتب تعز"
              className="w-full h-full object-contain"
            />
          </div>
          <div>
            <p className="text-xs text-[#E8C95A] font-semibold">الجمهورية اليمنية • وزارة التربية والتعليم</p>
            <h1 className="text-sm md:text-base font-extrabold leading-tight">
              مكتب التربية والتعليم بمحافظة تعز
            </h1>
            <p className="text-xs text-blue-100 mt-1">الإدارة العامة للمنصة الإلكترونية</p>
          </div>
        </Link>

        <nav className="flex flex-wrap items-center gap-1 text-xs font-bold">
          <Link href="/" className="px-2 py-2 rounded-lg hover:bg-white/10 transition">الموقع العام</Link>
          <Link href="/dashboard/central" className="px-2 py-2 rounded-lg hover:bg-white/10 transition">إدارة منصات المدارس</Link>
          <Link href="/dashboard/school" className="px-2 py-2 rounded-lg hover:bg-white/10 transition">بوابة المدرسة</Link>
          <Link href="/dashboard/studio" className="px-2 py-2 rounded-lg hover:bg-white/10 transition">🎥 المعلم</Link>
          <Link href="/dashboard/student" className="px-2 py-2 rounded-lg hover:bg-white/10 transition">🎓 الطالب</Link>
          <Link href="/dashboard/exams" className="px-2 py-2 rounded-lg hover:bg-white/10 transition">📝 الاختبارات</Link>
          <Link href="/dashboard/guardian" className="px-2 py-2 rounded-lg hover:bg-white/10 transition">👨‍👧‍👦 ولي الأمر</Link>
          <Link href="/dashboard/supervision" className="px-2 py-2 rounded-lg hover:bg-white/10 transition">📋 التوجيه</Link>
          <Link href="/dashboard/noc" className="px-2 py-2 rounded-lg hover:bg-white/10 transition">🛡️ NOC/SOC</Link>

          {user ? (
            <div className="flex items-center gap-2 mr-1 bg-white/10 px-2.5 py-1.5 rounded-lg border border-[#D4AF37]/50">
              <LearningAlerts key={user.username} role={user.role_code}/>
              <span className="text-[#E8C95A] text-[11px]">{user.username}</span>
              <button
                onClick={handleLogout}
                className="px-2 py-1 rounded bg-red-600 text-white text-[11px] hover:bg-red-700"
              >
                خروج
              </button>
            </div>
          ) : (
            <Link
              href="/login"
              className="px-3 py-2 rounded-lg bg-[#D4AF37] text-[#071E3D] font-extrabold hover:brightness-105 transition"
            >
              الدخول الموحد
            </Link>
          )}
        </nav>
      </div>
    </header>
  );
}
