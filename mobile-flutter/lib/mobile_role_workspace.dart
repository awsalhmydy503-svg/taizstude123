import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'mobile_roles.dart';

class RoleSection {
 final String title,path; final IconData icon; final String? listKey; final String nameKey; final Map<String,String> fields;
 const RoleSection(this.title,this.path,this.icon,this.nameKey,this.fields,{this.listKey});
}
const reports=RoleSection('مؤشرات التعليم','/learning-reports/schools',Icons.analytics_outlined,'name_ar',{'district_name':'المديرية','enrolled_students':'الطلاب المقيدون','ended_lessons':'الحصص المنتهية','present_records':'سجلات الحضور','homework_graded':'الواجبات المصححة','published_results':'النتائج المنشورة'},listKey:'schools');
const exams=RoleSection('الاختبارات','/official-exams',Icons.fact_check_outlined,'title_ar',{'subject_name':'المادة','status':'الحالة','question_count':'الأسئلة','total_marks':'الدرجة','started_count':'الجلسات التي بدأت','submitted_count':'المسلّمة'},listKey:'exams');
const attendance=RoleSection('سجل الحضور','/attendance/register',Icons.how_to_reg_outlined,'student_name_ar',{'lesson_title_ar':'الحصة','status':'الحالة','recorded_at':'التاريخ'});
const directory=RoleSection('دليل المدارس','/control-center/overview',Icons.domain_outlined,'name_ar',{'district_name':'المديرية','ministry_code':'الرمز الوزاري','status':'الحالة','student_accounts':'حسابات الطلاب','teacher_accounts':'حسابات المعلمين'},listKey:'schools');
List<RoleSection> roleSections(String role)=>[
 if(role=='guardian') const RoleSection('أبنائي','/guardians/my-children',Icons.family_restroom_outlined,'full_name_ar',{'school_name_ar':'المدرسة','grade_name_ar':'الصف','section_name':'الشعبة','attended_lessons_count':'الحصص المسجلة'}),
 if(role=='school_principal')...[
  const RoleSection('الشعب الدراسية','/schools/me/overview',Icons.groups_outlined,'grade_name_ar',{'section_name':'الشعبة'},listKey:'sections'),
  const RoleSection('المقررات','/schools/me/overview',Icons.menu_book_outlined,'title_ar',{'section_name':'الشعبة','teacher_name_ar':'المعلم'},listKey:'courses'),
  const RoleSection('الجدول المدرسي','/schools/me/overview',Icons.calendar_month_outlined,'course_title_ar',{'day_of_week':'اليوم','period_number':'الحصة','start_time':'من','end_time':'إلى','section_name':'الشعبة','teacher_name_ar':'المعلم'},listKey:'timetable'),
  const RoleSection('طلبات التسجيل','/enrollment-requests',Icons.person_add_alt_outlined,'fullNameAr',{'requestedRole':'الصفة','requestedGradeCode':'الصف','requestStatus':'الحالة'}),
 ],
 if(role=='supervisor')...[
  const RoleSection('المدارس المسندة','/supervision/my-schools',Icons.school_outlined,'name_ar',{'district_name_ar':'المديرية','ministry_code':'الرمز الوزاري'}),
  const RoleSection('الزيارات التربوية','/inspection-visits',Icons.assignment_outlined,'school_name_ar',{'scheduled_date':'التاريخ','visit_type':'نوع الزيارة','status':'الحالة','completion_percentage':'نسبة الإنجاز','recommendations':'التوصيات'}),
 ],
 if(centralRoles.contains(role))directory,
 if(reportsRoles.contains(role))reports,
 if(examRoles.contains(role))exams,
 if({'student','lecturer','school_principal'}.contains(role))attendance,
 if(role=='noc_soc_engineer')...[
  const RoleSection('حالة التشغيل','/ops/dashboard',Icons.monitor_heart_outlined,'',{'tickets_total':'البلاغات','tickets_open':'المفتوحة','urgent_open':'العاجلة','tickets_resolved':'المحلولة','active_live_rooms':'القاعات المباشرة','database_status':'قاعدة البيانات','telemetry_status':'المراقبة'}),
  const RoleSection('بلاغات الدعم','/support-tickets',Icons.support_agent_outlined,'subject_ar',{'school_name_ar':'المدرسة','category':'التصنيف','priority':'الأولوية','status':'الحالة','last_notes':'آخر ملاحظات'}),
 ],
];
String displayValue(dynamic value){
 if(value==null||value=='')return '—';
 const labels={'present':'حاضر','late':'متأخر','absent':'غائب','excused':'بعذر','pending':'بانتظار الاعتماد','active':'نشط','approved':'معتمد','under_review':'قيد المراجعة','published':'منشور','returned_for_correction':'معاد للتصحيح','suspended':'موقوف','ended':'منتهية','open':'مفتوح','resolved':'محلول','saturday':'السبت','sunday':'الأحد','monday':'الاثنين','tuesday':'الثلاثاء','wednesday':'الأربعاء','thursday':'الخميس'};
 return labels[value]??roleLabels[value]??value.toString();
}
class MobileRoleWorkspace extends StatelessWidget{
 final String apiBase,token,role;
 const MobileRoleWorkspace({super.key,required this.apiBase,required this.token,required this.role});
 @override Widget build(BuildContext context)=>ListView(padding:const EdgeInsets.all(16),children:[
  Container(padding:const EdgeInsets.all(20),decoration:BoxDecoration(gradient:const LinearGradient(colors:[Color(0xFF071E3D),Color(0xFF16447A)]),borderRadius:BorderRadius.circular(22),border:Border.all(color:const Color(0xFFD4AF37))),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
   const Icon(Icons.admin_panel_settings_outlined,color:Color(0xFFF3D778),size:34),
   Text(roleLabels[role]??'',style:const TextStyle(fontWeight:FontWeight.w800,fontSize:24,color:Colors.white)),
   const Text('مساحة عمل حسب الصلاحيات المعتمدة في المنصة',style:TextStyle(color:Color(0xFFE5EDF8))),
  ])),
  const SizedBox(height:16),
  for(final section in roleSections(role))Card(child:ListTile(leading:CircleAvatar(backgroundColor:const Color(0xFFE8EFF7),child:Icon(section.icon,color:const Color(0xFF0B2D5B))),title:Text(section.title,style:const TextStyle(fontWeight:FontWeight.bold)),trailing:const Icon(Icons.chevron_left_rounded),onTap:()=>Navigator.push(context,MaterialPageRoute<void>(builder:(_)=>_RoleDataScreen(apiBase:apiBase,token:token,role:role,section:section))))),
  if(role=='guardian')Card(child:ListTile(leading:const CircleAvatar(child:Icon(Icons.person_add_alt_1_outlined)),title:const Text('طلب ربط ابن أو ابنة'),trailing:const Icon(Icons.chevron_left_rounded),onTap:()=>Navigator.push(context,MaterialPageRoute<void>(builder:(_)=>_GuardianLinkScreen(apiBase:apiBase,token:token))))),
  const Padding(padding:EdgeInsets.all(8),child:Text('تظهر البيانات وفق نطاق الحساب. الإجراءات غير المتاحة في التطبيق تبقى في منصة الويب.')),
 ]);
}
class _RoleDataScreen extends StatefulWidget{
 final String apiBase,token,role;final RoleSection section;
 const _RoleDataScreen({required this.apiBase,required this.token,required this.role,required this.section});
 @override State<_RoleDataScreen> createState()=>_RoleDataState();
}
class _RoleDataState extends State<_RoleDataScreen>{
 final client=http.Client();String? error;bool busy=false,loaded=false;String search='';List<Map<String,dynamic>> rows=[];
 @override void initState(){super.initState();load();}
 @override void dispose(){client.close();super.dispose();}
 Future<void> load()async{
  if(busy)return;
  setState((){busy=true;error=null;rows=[];loaded=false;});
  try{
   final res=await client.get(Uri.parse(widget.apiBase+widget.section.path),headers:{'Authorization':'Bearer ${widget.token}'}).timeout(const Duration(seconds:20));
   if(res.statusCode==401||res.statusCode==403)throw const FormatException('انتهت صلاحية الدخول أو لا تملك صلاحية العرض');
   if(res.statusCode!=200)throw const FormatException('تعذر تحميل البيانات');
   final json=jsonDecode(utf8.decode(res.bodyBytes));
   final data=widget.section.listKey!=null?(json as Map)[widget.section.listKey]:json;
   final list=data is List?data:[data];
   final next=list.map((v)=>Map<String,dynamic>.from(v as Map)).toList();
   if(mounted)setState((){rows=next;loaded=true;});
  }catch(e){if(mounted)setState(()=>error=e is FormatException?e.message:'تعذر الاتصال بالخادم');}
  finally{if(mounted)setState(()=>busy=false);}
 }
 Future<void> reviewEnrollment(Map<String,dynamic> row,String decision)async{
  if(busy||widget.role!='school_principal'||widget.section.path!='/enrollment-requests'||row['requestStatus']!='pending')return;
  final id=row['id']?.toString()??'';
  if(id.isEmpty)return;
  final notes=TextEditingController();
  final reason=await showDialog<String>(context:context,builder:(ctx)=>AlertDialog(title:Text(decision=='approved'?'اعتماد طلب التسجيل':'إرجاع الطلب للتصحيح'),content:Column(mainAxisSize:MainAxisSize.min,children:[
   Text(displayValue(row['fullNameAr'])),
   const Text('تحقق من مستندات الهوية والأهلية قبل الاعتماد.'),
   TextField(controller:notes,maxLength:500,decoration:const InputDecoration(labelText:'ملاحظات القرار')),
  ]),actions:[TextButton(onPressed:()=>Navigator.pop(ctx),child:const Text('إلغاء')),FilledButton(onPressed:()=>Navigator.pop(ctx,notes.text.trim()),child:const Text('تأكيد القرار'))]));
  notes.dispose();
  if(reason==null||reason.isEmpty||!mounted||busy)return;
  setState(()=>{busy=true,error=null});
  try{
   final res=await client.post(Uri.parse(widget.apiBase+'/enrollment-requests/'+Uri.encodeComponent(id)+'/approve'),headers:{'Authorization':'Bearer ${widget.token}','Content-Type':'application/json'},body:jsonEncode({'decision':decision,'notes':reason})).timeout(const Duration(seconds:20));
   if(res.statusCode<200||res.statusCode>=300)throw const FormatException('لم يؤكد الخادم تنفيذ القرار');
   if(mounted){ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content:Text('تم حفظ القرار في الخادم')));setState(()=>busy=false);await load();}
  }catch(e){if(mounted)setState(()=>error=e is FormatException?e.message:'تعذر تنفيذ القرار؛ حدّث البيانات قبل المحاولة مجدداً');}
  finally{if(mounted)setState(()=>busy=false);}
 }
 @override Widget build(BuildContext context){
  final section=widget.section;final shown=rows.where((r)=>search.trim().isEmpty||[r[section.nameKey],...section.fields.keys.map((k)=>r[k])].any((v)=>displayValue(v).contains(search.trim()))).toList();
  return Scaffold(appBar:AppBar(title:Text(section.title)),body:RefreshIndicator(onRefresh:load,child:ListView(physics:const AlwaysScrollableScrollPhysics(),padding:const EdgeInsets.all(16),children:[
   OutlinedButton.icon(onPressed:busy?null:load,icon:const Icon(Icons.refresh_rounded),label:const Text('تحديث البيانات')),
   if(busy)const LinearProgressIndicator(),
   if(error!=null)Text(error!,style:TextStyle(color:Theme.of(context).colorScheme.error)),
   if(loaded)TextField(decoration:const InputDecoration(prefixIcon:Icon(Icons.search),labelText:'بحث في النتائج'),onChanged:(v)=>setState(()=>search=v)),
   if(loaded)Padding(padding:const EdgeInsets.symmetric(vertical:12),child:Text('${shown.length} من ${rows.length} نتيجة')),
   if(loaded&&shown.isEmpty)const Text('لا توجد بيانات مطابقة ضمن نطاقك'),
   for(final row in shown)Card(child:Padding(padding:const EdgeInsets.all(14),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
    if(section.nameKey.isNotEmpty)Text(displayValue(row[section.nameKey]),style:const TextStyle(fontSize:18,fontWeight:FontWeight.w800,color:Color(0xFF0B2D5B))),
    for(final field in section.fields.entries)Padding(padding:const EdgeInsets.only(top:5),child:Text(field.value+': '+displayValue(row[field.key]))),
    if(widget.role=='school_principal'&&section.path=='/enrollment-requests'&&row['requestStatus']=='pending')Wrap(spacing:8,children:[
     FilledButton(onPressed:busy?null:()=>reviewEnrollment(row,'approved'),child:const Text('اعتماد')),
     OutlinedButton(onPressed:busy?null:()=>reviewEnrollment(row,'returned_for_correction'),child:const Text('إرجاع للتصحيح')),
    ]),
    if(widget.role=='guardian'&&section.path=='/guardians/my-children')...[
     for(final group in const {'homework':'الواجبات','practice':'التدريبات','published_grades':'النتائج المنشورة'}.entries)
      ExpansionTile(tilePadding:EdgeInsets.zero,title:Text(group.value),children:[
       for(final item in (row[group.key] is List?row[group.key] as List:const []))
        if(item is Map)ListTile(title:Text(displayValue(item['title']??item['exam_title_ar'])),subtitle:Text([if(item['subject']!=null)displayValue(item['subject']),if(item['status']!=null)displayValue(item['status']),if(item['score']!=null)displayValue(item['score'])+' / '+displayValue(item['max_score']??item['total']),if(item['final_score']!=null)displayValue(item['final_score'])+' / '+displayValue(item['total_marks']),if(item['feedback']!=null)displayValue(item['feedback'])].join(' • '))),
      ]),
    ],
   ]))),
  ])));
 }
}

class _GuardianLinkScreen extends StatefulWidget{
 final String apiBase,token;
 const _GuardianLinkScreen({required this.apiBase,required this.token});
 @override State<_GuardianLinkScreen> createState()=>_GuardianLinkState();
}
class _GuardianLinkState extends State<_GuardianLinkScreen>{
 final number=TextEditingController();final client=http.Client();String relation='father';String? message;bool busy=false,success=false;
 @override void dispose(){number.dispose();client.close();super.dispose();}
 Future<void> submit()async{
  if(busy||number.text.trim().isEmpty)return;
  setState(()=>{busy=true,message=null,success=false});
  try{
   final res=await client.post(Uri.parse(widget.apiBase+'/guardians/links'),headers:{'Authorization':'Bearer ${widget.token}','Content-Type':'application/json'},body:jsonEncode({'studentNumber':number.text.trim(),'relationshipType':relation})).timeout(const Duration(seconds:20));
   if(res.statusCode<200||res.statusCode>=300)throw const FormatException('لم يقبل الخادم طلب الربط؛ تحقق من البيانات والصلاحية');
   if(mounted)setState(()=>{success=true,message='تم إرسال الطلب إلى المدرسة للتحقق؛ لا يمنح الطلب وصولاً إلى بيانات الطالب قبل الاعتماد'});
  }catch(e){if(mounted)setState(()=>message=e is FormatException?e.message:'تعذر الاتصال بالخادم');}
  finally{if(mounted)setState(()=>busy=false);}
 }
 @override Widget build(BuildContext context)=>Scaffold(appBar:AppBar(title:const Text('طلب ربط طالب')),body:ListView(padding:const EdgeInsets.all(16),children:[
  const Text('ربط الطالب يتطلب مراجعة المدرسة واعتماد صلة القرابة.'),
  const SizedBox(height:12),
  TextField(controller:number,enabled:!busy&&!success,maxLength:50,decoration:const InputDecoration(labelText:'الرقم المدرسي للطالب')),
  DropdownButtonFormField<String>(initialValue:relation,decoration:const InputDecoration(labelText:'صلة القرابة'),items:const [DropdownMenuItem(value:'father',child:Text('أب')),DropdownMenuItem(value:'mother',child:Text('أم')),DropdownMenuItem(value:'legal_guardian',child:Text('ولي قانوني'))],onChanged:busy||success?null:(v)=>setState(()=>relation=v??'father')),
  const SizedBox(height:12),FilledButton(onPressed:busy||success?null:submit,child:Text(busy?'جارٍ الإرسال...':'إرسال طلب الربط')),
  if(message!=null)Padding(padding:const EdgeInsets.all(12),child:Text(message!,style:TextStyle(color:success?const Color(0xFF087568):Theme.of(context).colorScheme.error))),
 ]));
}
