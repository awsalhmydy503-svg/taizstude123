// Document-derived unit names; existing service permissions remain authoritative.
export const EMERGENCY_UNITS = [
 {id:'emergency-operations',title:'وحدة إدارة العمليات الطارئة',short:'العمليات الطارئة',description:'متابعة جاهزية المدارس والحسابات والتنسيق لاستمرارية التعليم.',mission:'حصر المدارس المتأثرة وتنسيق الاستجابة ومتابعة استعادة الخدمات.',metrics:['schools','pendingSchools','activeAccounts'],next:'خطط الاستجابة وحالات التشغيل والتحول إلى نمط بديل'},
 {id:'emergency-platforms',title:'وحدة المنصات والفصول الافتراضية',short:'المنصات والفصول',description:'متابعة تهيئة المنصات المدرسية ومساحات الاستوديو والمكتبات.',mission:'تنسيق تشغيل المنصات والفصول ومراجعة الربط الخارجي.',metrics:['platforms','studios','libraries'],next:'تكامل بيانات المنصات المحلية ومتابعة استمرارية البث'},
 {id:'emergency-alternatives',title:'وحدة البدائل التعليمية والدعم الفني',short:'البدائل والدعم',description:'متابعة الموارد الرقمية والربط الخارجي وجاهزية الوصول.',mission:'تيسير التعلم المتزامن وغير المتزامن والوسائل البديلة والتعليم المجتمعي.',metrics:['books','externalLinks','activeAccounts'],next:'التعلم دون اتصال والحقائب الرقمية والمسارات التعليمية المرنة'},
 {id:'emergency-training',title:'وحدة التدريب وبناء القدرات',short:'التدريب وبناء القدرات',description:'حصر حسابات الكادر التعليمي ومتابعة التوجيه التربوي.',mission:'تحديد الاحتياجات التدريبية وتطوير الكفايات الرقمية للمعلمين.',metrics:['teachers','principals','schools'],next:'الأكاديمية الرقمية والدورات والاختبارات القبلية والبعدية'},
 {id:'emergency-evaluation',title:'وحدة المتابعة والتقييم',short:'المتابعة والتقييم',description:'الانتقال إلى مؤشرات التعليم وتقارير الإشراف والتوجيه.',mission:'قياس تقدم التعليم ومتابعة الأداء والأدلة والإجراءات التصحيحية.',metrics:['schools','students','teachers'],next:'الاستبانات وإطار المؤشرات وتقارير المراقبة والتقييم والمساءلة والتعلم'}
] as const;
export type EmergencyUnitId=typeof EMERGENCY_UNITS[number]['id'];
export type AuthorizedUnit={id:string;services:string[]};
export const EMERGENCY_SERVICES:Record<string,string>={
 'school-directory':'دليل المدارس','account-readiness':'جاهزية الحسابات','platform-registry':'سجل المنصات','inspection-followups':'متابعة التوجيه','learning-reports':'مؤشرات التعليم'
};
