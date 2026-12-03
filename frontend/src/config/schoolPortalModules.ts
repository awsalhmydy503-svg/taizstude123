export interface SchoolPortalModule {
  id: string;
  order: number;
  titleAr: string;
  slug: string;
  href: string;
  descriptionAr: string;
}

export const PLATFORM_LINKS = {
  appUrl: process.env.NEXT_PUBLIC_APP_URL || "https://frontend-aws-041c.vercel.app",
  teacherStudioUrl: "/dashboard/studio",
  studentPortalUrl: "/dashboard/student",
  apiBaseUrl: process.env.NEXT_PUBLIC_API_BASE_URL || "https://taiz-edu-api.onrender.com",
  vdoNinjaUrl: process.env.NEXT_PUBLIC_VDO_NINJA_URL || "https://vdo.ninja",
} as const;

export const SCHOOL_PORTAL_MODULES: SchoolPortalModule[] = [
  { id: "01", order: 1, titleAr: "لوحة المدرسة", slug: "overview", href: "/dashboard/school", descriptionAr: "متابعة جميع مؤشرات المدرسة" },
  { id: "02", order: 2, titleAr: "بيانات المدرسة", slug: "profile", href: "/dashboard/school/profile", descriptionAr: "بيانات المدرسة واعتمادها" },
  { id: "03", order: 3, titleAr: "التسجيل والقبول", slug: "admissions", href: "/dashboard/school/admissions", descriptionAr: "تسجيل الطلاب ومراجعة الطلبات" },
  { id: "04", order: 4, titleAr: "الطلاب", slug: "students", href: "/dashboard/school/students", descriptionAr: "الملفات والسجلات الدراسية" },
  { id: "05", order: 5, titleAr: "أولياء الأمور", slug: "guardians", href: "/dashboard/school/guardians", descriptionAr: "ربط أولياء الأمور بالطلاب" },
  { id: "06", order: 6, titleAr: "المعلمون والمحاضرون", slug: "teachers", href: "/dashboard/school/teachers", descriptionAr: "الهيئة التعليمية والتكليفات" },
  { id: "07", order: 7, titleAr: "الصفوف والشعب", slug: "classes", href: "/dashboard/school/classes", descriptionAr: "تنظيم الفصول والمجموعات" },
  { id: "08", order: 8, titleAr: "المواد والمقررات", slug: "courses", href: "/dashboard/school/courses", descriptionAr: "إدارة الخطة التعليمية وتغطية المنهج" },
  { id: "09", order: 9, titleAr: "الجدول الدراسي", slug: "timetable", href: "/dashboard/school/timetable", descriptionAr: "جدولة المحاضرات ومنع التعارض" },
  { id: "10", order: 10, titleAr: "القاعات والبث المباشر", slug: "live-rooms", href: "/dashboard/school/live-rooms", descriptionAr: "إدارة البث المدرسي" },
  { id: "11", order: 11, titleAr: "الحضور والغياب", slug: "attendance", href: "/dashboard/school/attendance", descriptionAr: "متابعة حضور الطلاب والمحاضرين" },
  { id: "12", order: 12, titleAr: "الواجبات والأنشطة", slug: "assignments", href: "/dashboard/school/assignments", descriptionAr: "التكليفات التعليمية" },
  { id: "13", order: 13, titleAr: "الاختبارات", slug: "exams", href: "/dashboard/school/exams", descriptionAr: "الاختبارات المدرسية" },
  { id: "14", order: 14, titleAr: "النتائج", slug: "results", href: "/dashboard/school/results", descriptionAr: "الدرجات والتحليلات" },
  { id: "15", order: 15, titleAr: "التوجيه والرقابة", slug: "supervision", href: "/dashboard/school/supervision", descriptionAr: "الزيارات والتقييم" },
  { id: "16", order: 16, titleAr: "الإعلانات والتواصل", slug: "announcements", href: "/dashboard/school/announcements", descriptionAr: "التعاميم والإشعارات" },
  { id: "17", order: 17, titleAr: "التقارير", slug: "reports", href: "/dashboard/school/reports", descriptionAr: "التقارير الإدارية والتعليمية" },
  { id: "18", order: 18, titleAr: "الإعدادات والصلاحيات", slug: "settings", href: "/dashboard/school/settings", descriptionAr: "المستخدمون والضبط والأمان" },
];
