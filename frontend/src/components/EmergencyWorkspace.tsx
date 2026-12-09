'use client';
import EmergencyResponse from '@/components/EmergencyResponse';
import {ServiceEmblem,ServiceLink} from '@/components/ServiceScreen';
import {EMERGENCY_UNITS,EMERGENCY_SERVICES,type AuthorizedUnit,type EmergencyUnitId} from '@/config/emergencyUnits';

type School={status:string;platform_provisioned:boolean;library_provisioned:boolean;studios:number;books:number;student_accounts:number;teacher_accounts:number;principal_accounts:number;external_status:string|null};
type Props={schools:School[]|null;units:AuthorizedUnit[]|undefined;scope:string|undefined;loading:boolean;unitId?:EmergencyUnitId};
const labels:Record<string,string>={schools:'المدارس المسجلة',pendingSchools:'مدارس بانتظار الاعتماد',activeAccounts:'حسابات طلاب نشطة',platforms:'منصات مهيأة',studios:'مساحات استوديو',libraries:'مكتبات مهيأة',books:'كتب رقمية',externalLinks:'روابط خارجية مسجلة',teachers:'حسابات معلمين نشطة',principals:'حسابات إدارة مدرسية نشطة',students:'حسابات طلاب نشطة'};

export default function EmergencyWorkspace({schools,units,scope,loading,unitId}:Props){
 if(loading)return <section className="teds-panel p-5" role="status">جارٍ التحقق من نطاق الصلاحية وتحميل بيانات الوحدات...</section>;
 if(!schools||!Array.isArray(units))return <section className="teds-panel p-5" role="alert">تعذر التحقق من صلاحية الوصول إلى وحدات الاستجابة التعليمية. حدّث مركز القيادة أو سجّل الدخول بحساب إداري مخوّل.</section>;
 const authorized=EMERGENCY_UNITS.filter(u=>units.some(a=>a.id===u.id));
 const selected=authorized.find(u=>u.id===unitId);
 const scopeLabel=scope==='district'?'نطاق المديرية المخوّلة':scope==='governorate'?'نطاق المحافظة المخوّلة':'نطاق الحساب الحالي';
 const sum=(k:'studios'|'books'|'student_accounts'|'teacher_accounts'|'principal_accounts')=>schools.reduce((n,s)=>n+Number(s[k]),0);
 const counts:Record<string,number>={schools:schools.length,pendingSchools:schools.filter(s=>s.status==='pending').length,activeAccounts:sum('student_accounts'),platforms:schools.filter(s=>s.platform_provisioned).length,studios:sum('studios'),libraries:schools.filter(s=>s.library_provisioned).length,books:sum('books'),externalLinks:schools.filter(s=>s.external_status!==null).length,teachers:sum('teacher_accounts'),principals:sum('principal_accounts'),students:sum('student_accounts')};
 if(unitId&&!selected)return <section className="teds-panel p-5" role="alert">الوحدة غير متاحة ضمن صلاحيات الحساب.</section>;
 if(!selected)return <section className="space-y-4"><div className="teds-panel p-5 space-y-2"><p className="text-sm font-bold text-[#087568]">{scopeLabel}</p><h3 className="text-2xl font-extrabold text-[#0B2D5B]">إدارة التعليم الإلكتروني والتعليم عن بُعد</h3><p>وحدات الاستجابة التعليمية الخمس، تحت إشراف مكتب التربية والتعليم واللجنة الفنية. افتح الوحدة للانتقال إلى خدماتها ومؤشراتها الفعلية.</p><p className="text-xs text-slate-600">هذا التقسيم ينظم الخدمات القائمة، ولا يمنح حسابات جديدة أو يغير اختصاصات الاعتماد.</p></div><div className="teds-task-grid">{authorized.map(u=><ServiceLink key={u.id} service={u.id} className="teds-task-card"><ServiceEmblem id={u.id}/><div><h3>{u.title}</h3><p>{u.description}</p><strong>فتح الوحدة ←</strong></div></ServiceLink>)}</div></section>;
 const actions=units.find(u=>u.id===selected.id)?.services||[];
 return <section className="space-y-4"><div className="teds-panel p-5 space-y-2"><p className="text-sm font-bold text-[#087568]">{scopeLabel}</p><h3 className="text-xl font-extrabold text-[#0B2D5B]">{selected.title}</h3><p>{selected.mission}</p><ServiceLink service="emergency-units" className="teds-shortcut">جميع وحدات الاستجابة ←</ServiceLink></div>
 <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">{selected.metrics.map(k=><article key={k} className="teds-panel p-4 border-t-4 border-t-[#D4AF37]"><p className="text-sm">{labels[k]}</p><strong className="block text-3xl font-extrabold text-[#0B2D5B] mt-2">{counts[k].toLocaleString('ar-YE')}</strong></article>)}</div>
 <p className="text-xs text-slate-600">المؤشرات من سجل المدارس في نطاق الحساب؛ الحساب النشط لا يعني اتصالاً حياً، ومساحة الاستوديو لا تعني بثاً جارياً. هذه ليست مؤشرات إنجاز برنامج الطوارئ.</p>
 <section className="teds-panel p-5 space-y-3"><h4 className="font-extrabold">الخدمات المتاحة الآن</h4><div className="teds-task-grid">{actions.filter(a=>Object.prototype.hasOwnProperty.call(EMERGENCY_SERVICES,a)).map(a=><ServiceLink key={a} service={a} className="teds-task-card"><ServiceEmblem id={a}/><div><h3>{EMERGENCY_SERVICES[a]}</h3><strong>فتح الخدمة ←</strong></div></ServiceLink>)}</div></section>
 {selected.id==='emergency-operations'&&<EmergencyResponse/>}
 <section className="teds-panel p-5 space-y-2"><h4 className="font-extrabold">التطوير التالي للوحدة</h4><p>{selected.id==='emergency-operations'?'ربط الاستجابة بالجدول الدراسي والإشعارات والمسارات التعليمية بعد اعتمادها':selected.next}</p><p className="text-xs text-slate-600">متطلبات تطوير لاحقة؛ غير مفعّلة بعد.</p></section></section>;
}
