import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'mobile_guardian.dart';
import 'mobile_live.dart';
import 'mobile_timetable.dart';
import 'mobile_library.dart';
import 'native_actions.dart';
import 'native_record_actions.dart';
import 'native_exam.dart';
import 'teacher_specialization.dart';

const taizProductionApi = 'https://taiz-edu-api.onrender.com/api/v1';
const taizPreviewApi = 'https://taiz-education-v2-api-preview.onrender.com/api/v1';
String normalizeTaizLogin(String input) {
  var value = input.trim();
  for(var i=0;i<10;i++){
    value=value.replaceAll('٠١٢٣٤٥٦٧٨٩'[i],i.toString()).replaceAll('۰۱۲۳۴۵۶۷۸۹'[i],i.toString());
  }
  return value.replaceFirstMapped(RegExp(r'^(?:\+967|00967)(7\d{8})$'),(m)=>m.group(1)!);
}
bool isTaizDemo(String value) => value=='demo.taiz'||value=='739386046';
String taizLoginApi(String configured,String username){
  var base=configured.trim().replaceFirst(RegExp(r'/+$'),'');
  if(base=='https://taiz-edu-api.onrender.com')base=taizProductionApi;
  if(isTaizDemo(username)&&base==taizProductionApi)return taizPreviewApi;
  return base;
}


class RoleSection {
  final String title, endpoint;
  final IconData icon;
  final String? collection;
  final bool singleton;
  final List<String> titleKeys;
  final Map<String, String> fields;
  const RoleSection(this.title, this.icon, this.endpoint, this.titleKeys, this.fields, {this.collection,this.singleton=false});
}

class MobileRole {
  final String title;
  final IconData icon;
  final List<RoleSection> sections;
  const MobileRole(this.title, this.icon, this.sections);
}

const _schedule = RoleSection('جدول الحصص', Icons.calendar_month_rounded, '/classrooms/my-schedule', ['title_ar'], {'section_name':'الشعبة','scheduled_start':'الموعد','session_status':'الحالة'});
const _attendance = RoleSection('سجل الحضور', Icons.fact_check_rounded, '/attendance/register', ['student_name_ar'], {'lesson_title_ar':'الحصة','status':'الحالة'});
const _exams = RoleSection('الاختبارات الرسمية', Icons.assignment_rounded, '/official-exams', ['title_ar'], {'subject_name':'المادة','status':'الحالة','duration_minutes':'المدة بالدقائق'}, collection:'exams');
const _schools = RoleSection('المدارس', Icons.school_rounded, '/control-center/overview', ['name_ar'], {'district_name':'المديرية','ministry_code':'الرمز','status':'الحالة'}, collection:'schools');
const _districts = RoleSection('المديريات', Icons.map_rounded, '/control-center/overview', ['name_ar'], {'code':'الرمز'}, collection:'districts');

const _teacherHomework = RoleSection('الواجبات', Icons.assignment_rounded, '/homework', ['title'], {'course_title':'المقرر','section_name':'الشعبة','due_at':'موعد التسليم','max_score':'الدرجة القصوى'});
const _archive = RoleSection('أرشيف الدروس', Icons.video_library_rounded, '/lesson-videos', ['title_ar'], {'subject_ar':'المادة','teacher_name':'المعلم','review_status':'حالة المراجعة'});
const _alerts = RoleSection('التنبيهات', Icons.notifications_rounded, '/learning-alerts', ['title'], {'kind':'النوع','event_at':'الموعد'});
const _reports = RoleSection('مؤشرات التعليم', Icons.insights_rounded, '/learning-reports/schools', ['name_ar'], {'district_name':'المديرية','enrolled_students':'الطلاب بقيد نشط','ended_lessons':'الحصص المنتهية','present_records':'سجلات حاضر','homework_graded':'الواجبات المصححة','published_results':'النتائج المنشورة'}, collection:'schools');

const _educationCard = RoleSection('بطاقتي التعليمية', Icons.badge_outlined, '/users/me/education-card', ['full_name_ar'], {'education_number':'الرقم التعليمي','school_name':'المدرسة','grade_name':'الصف','section_name':'الشعبة','academic_year':'العام الدراسي','specialization':'التخصص'}, singleton:true);
const _readiness = RoleSection('جاهزية الحسابات', Icons.how_to_reg, '/account-readiness', ['name_ar','school_name_ar'], {'students':'الطلاب','teachers':'المعلمون','student_accounts':'حسابات الطلاب','teacher_accounts':'حسابات المعلمين'}, collection:'schools');
const _platforms = RoleSection('منصات المدارس', Icons.hub_outlined, '/school-platforms', ['name_ar'], {'ministry_code':'الرمز','education_stage':'المرحلة','status':'الحالة','verification_status':'حالة الربط'});
const _followups = RoleSection('متابعة التوجيه', Icons.assignment_turned_in_outlined, '/inspection-followups', ['school_name','school_name_ar'], {'state':'الحالة','recommendations':'التوصيات','action_taken':'الإجراء','follow_up_date':'الموعد'});
const _officialList = RoleSection('الاختبارات', Icons.assignment_outlined, '/exams', ['title_ar'], {'subject_name_ar':'المادة','status':'الحالة','duration_minutes':'المدة','total_marks':'الدرجة'});
const _support = RoleSection('بلاغات الدعم', Icons.support_agent, '/support-tickets', ['subject_ar'], {'school_name_ar':'المدرسة','priority':'الأولوية','status':'الحالة','last_notes':'آخر إجراء'});
const _ops = RoleSection('حالة التشغيل', Icons.monitor_heart_outlined, '/ops/dashboard', ['title'], {'tickets_total':'البلاغات','tickets_open':'المفتوحة','urgent_open':'العاجلة','tickets_resolved':'المحلولة','active_live_rooms':'البث المباشر','database_status':'قاعدة البيانات','telemetry_status':'القياس التقني'}, singleton:true);
const studentAdditionalSections = <RoleSection>[
  _educationCard, _archive, _officialList,
  RoleSection('النتائج المنشورة', Icons.grade_outlined, '/results', ['exam_title_ar','title_ar'], {'final_score':'الدرجة','total_marks':'الدرجة الكلية','subject_name_ar':'المادة'}),
  RoleSection('مراجعة شخصية', Icons.psychology_outlined, '/study-guide', ['course_title','topic'], {'topic':'الموضوع','answered':'الإجابات','correct':'الصحيحة'}, collection:'topics'),
  RoleSection('مراجعة الإجابات', Icons.fact_check_outlined, '/study-guide', ['prompt'], {'course_title':'المقرر','topic':'الموضوع','selected_answer':'إجابتي','correct_answer':'الإجابة الصحيحة','explanation':'التفسير'}, collection:'reviews'), _alerts,
];

/// Only roles and GET endpoints already used by the corresponding web portals.
const mobileRoles = <String, MobileRole>{
  'lecturer': MobileRole('المعلم', Icons.co_present_rounded, [_schedule, _attendance, _teacherHomework, RoleSection('بنك الأسئلة', Icons.quiz_outlined, '/practice/questions', ['prompt'], {'topic':'الموضوع','course_title':'المقرر'}), RoleSection('التدريبات المنشورة', Icons.fact_check, '/practice/quizzes', ['title'], {'course_title':'المقرر','question_count':'الأسئلة'}), _archive, _educationCard, _alerts]),
  'school_principal': MobileRole('مدير المدرسة', Icons.school_rounded, [
    RoleSection('تخصصات المعلمين', Icons.badge_outlined, '/teacher-specializations/school', ['full_name_ar'], {'grade_name':'الصف','subject_name':'المقرر','declared_at':'تاريخ الاختيار'}),
    RoleSection('الشعب الدراسية', Icons.groups_rounded, '/schools/me/overview', ['section_name'], {'grade_name_ar':'الصف'}, collection:'sections'),
    RoleSection('المواد الدراسية', Icons.menu_book_rounded, '/schools/me/overview', ['title_ar'], {'section_name':'الشعبة','teacher_name_ar':'المعلم'}, collection:'courses'),
    RoleSection('طلبات التسجيل', Icons.how_to_reg_rounded, '/enrollment-requests', ['fullNameAr'], {'requestedGradeCode':'الصف','requestStatus':'الحالة'}),
    RoleSection('المعلمون', Icons.co_present, '/schools/me/management', ['full_name_ar'], {'employee_number':'الرقم','specialization':'التخصص'}, collection:'teachers'),
    RoleSection('الطلاب', Icons.groups, '/schools/me/management', ['full_name_ar'], {'student_number':'الرقم','grade_name':'الصف','section_name':'الشعبة'}, collection:'students'),
    RoleSection('الجدول المدرسي', Icons.calendar_month, '/schools/me/overview', ['course_title','title_ar'], {'day_of_week':'اليوم','period_number':'الحصة','start_time':'البداية','end_time':'النهاية'}, collection:'timetable'),
    RoleSection('منصة المدرسة', Icons.school, '/school-platforms/me', ['name_ar'], {'ministry_code':'الرمز','status':'الحالة'}, collection:'platform',singleton:true),
    RoleSection('استوديوهات المدرسة', Icons.videocam, '/school-platforms/me', ['stage'], {'stage':'المرحلة'}, collection:'studios'),
    RoleSection('طلبات ربط أولياء الأمور', Icons.family_restroom, '/guardians/school-links', ['student_name_ar'], {'verification_status':'الحالة','guardian_name_ar':'ولي الأمر'}),
    _readiness, _followups, _attendance, _officialList, _archive, _reports, _alerts]),
  'guardian': MobileRole('ولي الأمر', Icons.family_restroom_rounded, [
    RoleSection('متابعة الأبناء', Icons.people_rounded, '/guardians/my-children', ['full_name_ar'], {'school_name_ar':'المدرسة','grade_name_ar':'الصف','attended_lessons_count':'الحصص المسجلة'}), _alerts]),
  'supervisor': MobileRole('الموجه التربوي', Icons.fact_check_rounded, [
    RoleSection('مدارسي', Icons.school_rounded, '/supervision/my-schools', ['name_ar'], {'district_name_ar':'المديرية','ministry_code':'الرمز'}),
    RoleSection('الزيارات التوجيهية', Icons.assignment_turned_in_rounded, '/inspection-visits', ['school_name','school_name_ar'], {'scheduled_date':'التاريخ','status':'الحالة','recommendations':'التوصيات'}), _followups, _reports]),
  'governorate_admin': MobileRole('الإدارة المركزية', Icons.account_balance_rounded, [_schools, _districts, _platforms, _readiness, _officialList, _followups, _reports, _ops, _support]),
  'central_ops': MobileRole('إدارة المنصة', Icons.dashboard_rounded, [_schools, _districts, _platforms, _readiness, _officialList, _followups, _reports, _ops, _support]),
  'district_director': MobileRole('إدارة المديرية', Icons.location_city_rounded, [_schools, _districts, _platforms, _readiness, _followups, _reports]),
  'exam_committee': MobileRole('لجنة الاختبارات', Icons.assignment_rounded, [_officialList]),
  'noc_soc_engineer': MobileRole('الدعم الفني', Icons.support_agent_rounded, [
    _ops, _support,
  ]),
};

class RoleMobileHome extends StatefulWidget {
  final String role, fullName, token, apiBase, accountId, schoolId;
  final VoidCallback onLogout;
  const RoleMobileHome({super.key, required this.role, required this.fullName, required this.token, required this.apiBase, required this.onLogout, this.accountId='', this.schoolId=''});
  @override
  State<RoleMobileHome> createState() => _RoleMobileHomeState();
}

class _RoleMobileHomeState extends State<RoleMobileHome> {
  int _tab = 0;
  @override
  void initState(){
    super.initState();
    if(widget.role=='lecturer'&&widget.apiBase==taizPreviewApi&&widget.accountId.isNotEmpty){
      WidgetsBinding.instance.addPostFrameCallback((_){if(mounted)_checkSpecialization();});
    }
  }
  Future<void> _checkSpecialization()async{
    final client=http.Client();
    try{
      final req=http.Request('GET',Uri.parse(widget.apiBase+'/teacher-specializations/me'))..followRedirects=false..headers['Authorization']='Bearer '+widget.token;
      final res=await client.send(req).then(http.Response.fromStream).timeout(const Duration(seconds:15));
      if(res.statusCode!=200||!mounted)return;
      final data=jsonDecode(utf8.decode(res.bodyBytes));
      if(data is Map&&data['needs_setup']==true)await _openSpecialization();
    }catch(_){/* Existing teaching access remains available; retry from the dashboard. */}
    finally{client.close();}
  }
  Future<void> _openSpecialization()async{
    await Navigator.of(context).push(MaterialPageRoute<void>(builder:(_)=>TeacherSpecialization(apiBase:widget.apiBase,token:widget.token)));
  }
  static const _blue = Color(0xFF244C70);
  static const _navy = Color(0xFF102E4A);
  @override
  Widget build(BuildContext context) {
    final role = mobileRoles[widget.role];
    if (role == null) return Scaffold(body: SafeArea(child: Center(child: TextButton(onPressed: widget.onLogout, child: const Text('الدور غير مدعوم — تسجيل الخروج')))));
    final sections = role.sections;
    void open(int index) => setState(() => _tab = index);
    final home = ListView(padding: const EdgeInsets.all(16), children: [
      Container(padding: const EdgeInsets.all(20), decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(24),
        gradient: const LinearGradient(begin: Alignment.topRight, end: Alignment.bottomLeft, colors: [_navy, _blue, Color(0xFF275F70)])),
        child: Row(children: [
          Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(role.title, style: const TextStyle(color: Color(0xFFDCE8FA))),
            const SizedBox(height: 8),
            Text('مرحباً، '+widget.fullName, style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w800, fontSize: 23)),
            const SizedBox(height: 6),
            const Text('مساحة عملك في منصة تعز التعليمية', style: TextStyle(color: Color(0xFFDCE8FA))),
          ])),
          Icon(role.icon, color: Colors.white, size: 48),
        ])),
      const SizedBox(height: 20),
      Text('خدماتي', style: Theme.of(context).textTheme.titleLarge),
      const SizedBox(height: 10),
      LayoutBuilder(builder: (context, constraints) {
        final scale = MediaQuery.textScalerOf(context).scale(15)/15;
        final count = constraints.maxWidth >= 320 && scale <= 1.2 ? 3 : 2;
        final width = (constraints.maxWidth-(count-1)*10)/count;
        return Wrap(spacing: 10, runSpacing: 10, children: [
          for (var i=0; i<sections.length; i++)
            SizedBox(width: width, child: Card(clipBehavior: Clip.antiAlias, child: InkWell(
              onTap: () => open(i+1), child: Padding(padding: const EdgeInsets.all(12), child: Column(mainAxisSize: MainAxisSize.min, children: [
                Container(padding: const EdgeInsets.all(12), decoration: BoxDecoration(color: const Color(0xFFEAF1FC), borderRadius: BorderRadius.circular(15)),
                  child: Icon(sections[i].icon, color: _blue, size: 30)),
                const SizedBox(height: 8),
                Text(sections[i].title, textAlign: TextAlign.center, style: Theme.of(context).textTheme.labelLarge),
              ]))))),
        ]);
      }),
      if(widget.role=='lecturer') ...[
        const SizedBox(height: 16),
        OutlinedButton.icon(onPressed:_openSpecialization,icon:const Icon(Icons.badge_outlined),label:const Text('اختيار التخصص والمقررات')),
        const SizedBox(height:8),
        FilledButton.icon(onPressed: () => Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => Scaffold(appBar: AppBar(title: const Text('استوديو المعلم')), body: MobileLive(apiBase: widget.apiBase, token: widget.token, teacher: true)))), icon: const Icon(Icons.videocam_outlined), label: const Text('استوديو البث التجريبي')),
        OutlinedButton.icon(onPressed: () => Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => Scaffold(appBar: AppBar(title: const Text('الجدول الأسبوعي')), body: MobileTimetable(apiBase: widget.apiBase, token: widget.token, teacher: true)))), icon: const Icon(Icons.calendar_view_week), label: const Text('الجدول الأسبوعي')),
      ],
      const SizedBox(height: 16),
      if (['lecturer','school_principal'].contains(widget.role) && widget.accountId.isNotEmpty && widget.schoolId.isNotEmpty)
        OutlinedButton.icon(onPressed: () => Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => Scaffold(appBar: AppBar(title: const Text('المكتبة')), body: MobileLibrary(apiBase:widget.apiBase,token:widget.token,accountId:widget.accountId,schoolId:widget.schoolId)))),icon:const Icon(Icons.menu_book),label:const Text('المكتبة الإلكترونية')),
      for (final action in nativeActionsFor(widget.role))
        Padding(padding:const EdgeInsets.only(top:8),child:OutlinedButton.icon(onPressed:()=>Navigator.of(context).push(MaterialPageRoute<void>(builder:(_)=>NativeActionPage(action:action,apiBase:widget.apiBase,token:widget.token))),icon:const Icon(Icons.edit_note),label:Text(action.title))),
      if(widget.apiBase==taizPreviewApi) const Text('بيئة عرض تجريبية — السجلات والأعمال اصطناعية.'),
      const Text('الشاشات تعمل داخل التطبيق. الخدمات غير المطورة بعد لا تُعرض باعتبارها مكتملة.'),
    ]);
    final navIndex = _tab == 0 ? 0 : 1;
    return Scaffold(
      appBar: AppBar(title: const Text('منصة التعليم الإلكتروني — تعز', style: TextStyle(fontSize: 15, fontWeight: FontWeight.w800))),
      drawer: Drawer(child: SafeArea(child: ListView(padding: EdgeInsets.zero, children: [
        Container(padding: const EdgeInsets.all(22), color: _navy, child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          CircleAvatar(backgroundColor: Colors.white, child: Icon(role.icon, color: _blue)),
          const SizedBox(height: 12),
          Text(widget.fullName, style: const TextStyle(color: Colors.white, fontSize: 20, fontWeight: FontWeight.w800)),
          Text(role.title, style: const TextStyle(color: Color(0xFFDCE8FA))),
        ])),
        ListTile(leading: const Icon(Icons.home_rounded), title: const Text('الرئيسية'), selected: _tab == 0,
          onTap: () { Navigator.pop(context); open(0); }),
        for (var i=0; i<sections.length; i++)
          ListTile(leading: Icon(sections[i].icon), title: Text(sections[i].title), selected: _tab == i+1,
            onTap: () { Navigator.pop(context); open(i+1); }),
        const Divider(),
        ListTile(leading: const Icon(Icons.logout_rounded), title: const Text('تسجيل الخروج'), onTap: widget.onLogout),
      ]))),
      bottomNavigationBar: NavigationBar(selectedIndex: navIndex, onDestinationSelected: (i) => open(i==0 ? 0 : (_tab==0 ? 1 : _tab)),
        destinations: const [
          NavigationDestination(icon: Icon(Icons.home_outlined), selectedIcon: Icon(Icons.home_rounded), label: 'الرئيسية'),
          NavigationDestination(icon: Icon(Icons.dashboard_outlined), selectedIcon: Icon(Icons.dashboard_rounded), label: 'الخدمات'),
        ]),
      body: _tab == 0 ? home : widget.role == 'guardian' && sections[_tab-1].endpoint == '/guardians/my-children'
        ? MobileGuardian(apiBase: widget.apiBase, token: widget.token)
        : NativeRoleRecords(key: ValueKey(_tab), section: sections[_tab-1], apiBase: widget.apiBase, token: widget.token,role:widget.role,accountId:widget.accountId),
    );
  }
}

class NativeRoleRecords extends StatefulWidget {
  final RoleSection section;
  final String apiBase, token,role,accountId;
  const NativeRoleRecords({super.key, required this.section, required this.apiBase, required this.token,this.role='student',this.accountId=''});
  @override
  State<NativeRoleRecords> createState() => NativeRoleRecordsState();
}

class NativeRoleRecordsState extends State<NativeRoleRecords> {
  final _client = http.Client();
  List<Map<String,dynamic>> _rows = [];
  bool _busy = true, _actionBusy=false;
  String? _error;
  List<Map<String,dynamic>> _courses=[];
  String? _courseId;
  @override
  void initState() { super.initState(); _load(); }
  @override
  void dispose() { _client.close(); super.dispose(); }
  Future<void> _load() async {
    setState(() { _busy=true; _error=null; _rows=[]; });
    try {
      var endpoint=widget.section.endpoint;
      if(endpoint=='/practice/questions'){
        if(_courses.isEmpty){
          final courseRequest=http.Request('GET',Uri.parse(widget.apiBase+'/homework/courses'))..followRedirects=false..headers['Authorization']='Bearer '+widget.token;
          final result=await _client.send(courseRequest).then(http.Response.fromStream).timeout(const Duration(seconds:20));
          if(result.statusCode!=200)throw const FormatException('Course list unavailable');
          final data=jsonDecode(utf8.decode(result.bodyBytes));
          if(data is! List)throw const FormatException('Invalid courses');
          if(!mounted)return;
          _courses=data.whereType<Map<String,dynamic>>().where((r)=>r['id']!=null).toList();
          if(_courses.isEmpty)return;
          _courseId??=_courses.first['id'].toString();
        }
        endpoint += '?courseId='+Uri.encodeQueryComponent(_courseId!);
      }
      final request = http.Request('GET', Uri.parse(widget.apiBase+endpoint))
        ..followRedirects=false ..headers['Authorization']='Bearer '+widget.token;
      final response = await _client.send(request).then(http.Response.fromStream).timeout(const Duration(seconds:20));
      if (!mounted) return;
      if (response.statusCode!=200) {
        setState(() => _error = response.statusCode==401||response.statusCode==403
          ? 'لا تتوفر صلاحية الوصول أو انتهت الجلسة. أعد تسجيل الدخول.' : 'تعذر تحميل السجلات.');
        return;
      }
      final decoded = jsonDecode(utf8.decode(response.bodyBytes));
      final value = widget.section.collection == null ? decoded : (decoded is Map ? decoded[widget.section.collection] : null);
      final items = widget.section.singleton && value is Map ? [value] : value;
      if (items is! List || items.any((item)=>item is! Map<String,dynamic>)) throw const FormatException('Unexpected records');
      setState(() => _rows = items.cast<Map<String,dynamic>>());
    } catch (_) {
      if (mounted) setState(() => _error='تعذر الاتصال أو قراءة البيانات.');
    } finally {
      if (mounted) setState(() => _busy=false);
    }
  }
  String _title(Map<String,dynamic> row) {
    for(final key in widget.section.titleKeys) {
      final value=row[key]; if(value is String && value.trim().isNotEmpty) return value;
    }
    return 'سجل';
  }
  @override
  Widget build(BuildContext context) => RefreshIndicator(onRefresh: () async { if(!_busy) await _load(); }, child: ListView(
    physics: const AlwaysScrollableScrollPhysics(), padding: const EdgeInsets.all(16), children: [
      Text(widget.section.title, style: Theme.of(context).textTheme.headlineSmall),
      const SizedBox(height: 12),
      if(_busy) const LinearProgressIndicator(),
      if(widget.section.endpoint=='/practice/questions'&&_courses.isNotEmpty) DropdownButtonFormField<String>(key:ValueKey(_courseId),initialValue:_courseId,isExpanded:true,decoration:const InputDecoration(labelText:'المقرر'),items:_courses.map((r)=>DropdownMenuItem(value:r['id'].toString(),child:Text((r['title_ar']??'مقرر').toString(),overflow:TextOverflow.ellipsis))).toList(),onChanged:_busy?null:(v){if(v!=null){setState(()=>_courseId=v);_load();}}),
      if(_error!=null) ...[Text(_error!), TextButton(onPressed: _busy ? null : _load, child: const Text('إعادة المحاولة'))],
      if(!_busy && _error==null && _rows.isEmpty) const Text('لا توجد سجلات متاحة حالياً.'),
      if(widget.section.endpoint == '/learning-alerts') const Text('تنبيهات عند فتح الشاشة، وليست إشعارات دفع.'),
      if(widget.section.endpoint == '/learning-reports/schools') const Text('سجلات العام الحالي ضمن الصلاحية؛ لا تمثل عدد المتصلين أو مدة مشاهدة البث.'),
      for(final row in _rows) Padding(padding: const EdgeInsets.only(bottom:10), child: Card(child: Padding(
        padding: const EdgeInsets.all(16), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(_title(row), style: Theme.of(context).textTheme.titleMedium),
          for(final field in widget.section.fields.entries)
            if(row[field.key] is String || row[field.key] is num)
              Text(field.value+': '+row[field.key].toString()),
          if(widget.role=='student'&&widget.section.endpoint=='/exams'&&row['id'] is String)
            FilledButton.icon(onPressed:_actionBusy?null:()=>Navigator.of(context).push(MaterialPageRoute<void>(builder:(_)=>NativeExamPage(apiBase:widget.apiBase,token:widget.token,examId:row['id'] as String,title:_title(row)))),icon:const Icon(Icons.assignment),label:const Text('بدء / استئناف الاختبار')),
          if(widget.role=='lecturer'&&widget.section.endpoint=='/homework'&&row['id'] is String)
            OutlinedButton.icon(onPressed:()=>Navigator.of(context).push(MaterialPageRoute<void>(builder:(_)=>Scaffold(appBar:AppBar(title:Text(_title(row))),body:NativeRoleRecords(apiBase:widget.apiBase,token:widget.token,role:widget.role,accountId:widget.accountId,section:RoleSection('تسليمات الطلاب',Icons.fact_check,'/homework/${Uri.encodeComponent(row['id'] as String)}/submissions',['student_name'],{'answer':'الإجابة','score':'الدرجة','feedback':'الملاحظات','submitted_at':'التسليم'}))))),icon:const Icon(Icons.fact_check),label:const Text('عرض التسليمات والتصحيح')),
          for(final action in actionsForRecord(widget.role,widget.section.endpoint,row,widget.accountId))
            OutlinedButton(onPressed:_actionBusy||_busy?null:()async{
              setState(()=>_actionBusy=true);
              try{if(await showRecordAction(context,action,widget.apiBase,widget.token)&&mounted)await _load();}
              finally{if(mounted)setState(()=>_actionBusy=false);}
            },child:Text(action.title)),

        ]),
      ))),
    ],
  ));
}
