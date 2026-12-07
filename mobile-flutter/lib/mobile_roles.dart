import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'mobile_guardian.dart';
import 'mobile_live.dart';
import 'mobile_timetable.dart';

const taizProductionApi = 'https://taiz-edu-api.onrender.com/api/v1';
const taizPreviewApi = 'https://taiz-education-v2-api-preview.onrender.com/api/v1';
String normalizeTaizLogin(String input) {
  var value = input.trim();
  for(var i=0;i<10;i++){
    value=value.replaceAll('٠١٢٣٤٥٦٧٨٩'[i],i.toString()).replaceAll('۰۱۲۳۴۵۶۷۸۹'[i],i.toString());
  }
  return value.replaceFirstMapped(RegExp(r'^(?:\+967|00967)(7\d{8})

class RoleSection {
  final String title, endpoint;
  final IconData icon;
  final String? collection;
  final List<String> titleKeys;
  final Map<String, String> fields;
  const RoleSection(this.title, this.icon, this.endpoint, this.titleKeys, this.fields, {this.collection});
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

/// Only roles and GET endpoints already used by the corresponding web portals.
const mobileRoles = <String, MobileRole>{
  'lecturer': MobileRole('المعلم', Icons.co_present_rounded, [_schedule, _attendance, _exams, _teacherHomework, _archive, _alerts]),
  'school_principal': MobileRole('مدير المدرسة', Icons.school_rounded, [
    RoleSection('الشعب الدراسية', Icons.groups_rounded, '/schools/me/overview', ['section_name'], {'grade_name_ar':'الصف'}, collection:'sections'),
    RoleSection('المواد الدراسية', Icons.menu_book_rounded, '/schools/me/overview', ['title_ar'], {'section_name':'الشعبة','teacher_name_ar':'المعلم'}, collection:'courses'),
    RoleSection('طلبات التسجيل', Icons.how_to_reg_rounded, '/enrollment-requests', ['fullNameAr'], {'requestedGradeCode':'الصف','requestStatus':'الحالة'}),
    _attendance, _exams, _archive, _reports, _alerts]),
  'guardian': MobileRole('ولي الأمر', Icons.family_restroom_rounded, [
    RoleSection('متابعة الأبناء', Icons.people_rounded, '/guardians/my-children', ['full_name_ar'], {'school_name_ar':'المدرسة','grade_name_ar':'الصف','attended_lessons_count':'الحصص المسجلة'}), _alerts]),
  'supervisor': MobileRole('الموجه التربوي', Icons.fact_check_rounded, [
    RoleSection('مدارسي', Icons.school_rounded, '/supervision/my-schools', ['name_ar'], {'district_name_ar':'المديرية','ministry_code':'الرمز'}),
    RoleSection('الزيارات التوجيهية', Icons.assignment_turned_in_rounded, '/inspection-visits', ['school_name_ar'], {'scheduled_date':'التاريخ','status':'الحالة','recommendations':'التوصيات'}), _reports]),
  'governorate_admin': MobileRole('الإدارة المركزية', Icons.account_balance_rounded, [_schools, _districts, _exams, _reports]),
  'central_ops': MobileRole('إدارة المنصة', Icons.dashboard_rounded, [_schools, _districts, _reports]),
  'district_director': MobileRole('إدارة المديرية', Icons.location_city_rounded, [_schools, _districts, _reports]),
  'exam_committee': MobileRole('لجنة الاختبارات', Icons.assignment_rounded, [_exams]),
  'noc_soc_engineer': MobileRole('الدعم الفني', Icons.support_agent_rounded, [
    RoleSection('بلاغات الدعم', Icons.confirmation_number_rounded, '/support-tickets', ['subject_ar'], {'school_name_ar':'المدرسة','priority':'الأولوية','status':'الحالة'}),
  ]),
};

class RoleMobileHome extends StatefulWidget {
  final String role, fullName, token, apiBase;
  final VoidCallback onLogout;
  const RoleMobileHome({super.key, required this.role, required this.fullName, required this.token, required this.apiBase, required this.onLogout});
  @override
  State<RoleMobileHome> createState() => _RoleMobileHomeState();
}

class _RoleMobileHomeState extends State<RoleMobileHome> {
  int _tab = 0;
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
        FilledButton.icon(onPressed: () => Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => Scaffold(appBar: AppBar(title: const Text('استوديو المعلم')), body: MobileLive(apiBase: widget.apiBase, token: widget.token, teacher: true)))), icon: const Icon(Icons.videocam_outlined), label: const Text('استوديو البث التجريبي')),
        OutlinedButton.icon(onPressed: () => Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => Scaffold(appBar: AppBar(title: const Text('الجدول الأسبوعي')), body: MobileTimetable(apiBase: widget.apiBase, token: widget.token, teacher: true)))), icon: const Icon(Icons.calendar_view_week), label: const Text('الجدول الأسبوعي')),
      ],
      const SizedBox(height: 16),
      const Text('هذه المساحة تعرض السجلات المتاحة لحسابك. إجراءات الإدارة والبث غير المتاحة في التطبيق تُستكمل من منصة الويب.'),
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
        : _RoleRecords(key: ValueKey(_tab), section: sections[_tab-1], apiBase: widget.apiBase, token: widget.token),
    );
  }
}

class _RoleRecords extends StatefulWidget {
  final RoleSection section;
  final String apiBase, token;
  const _RoleRecords({super.key, required this.section, required this.apiBase, required this.token});
  @override
  State<_RoleRecords> createState() => _RoleRecordsState();
}

class _RoleRecordsState extends State<_RoleRecords> {
  final _client = http.Client();
  List<Map<String,dynamic>> _rows = [];
  bool _busy = true;
  String? _error;
  @override
  void initState() { super.initState(); _load(); }
  @override
  void dispose() { _client.close(); super.dispose(); }
  Future<void> _load() async {
    setState(() { _busy=true; _error=null; _rows=[]; });
    try {
      final request = http.Request('GET', Uri.parse(widget.apiBase+widget.section.endpoint))
        ..followRedirects=false ..headers['Authorization']='Bearer '+widget.token;
      final response = await _client.send(request).then(http.Response.fromStream).timeout(const Duration(seconds:20));
      if (!mounted) return;
      if (response.statusCode!=200) {
        setState(() => _error = response.statusCode==401||response.statusCode==403
          ? 'لا تتوفر صلاحية الوصول أو انتهت الجلسة. أعد تسجيل الدخول.' : 'تعذر تحميل السجلات.');
        return;
      }
      final decoded = jsonDecode(utf8.decode(response.bodyBytes));
      final items = widget.section.collection == null ? decoded : (decoded is Map ? decoded[widget.section.collection] : null);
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
        ]),
      ))),
    ],
  ));
}
),(m)=>m.group(1)!);
}
bool isTaizDemo(String value) => value=='demo.taiz'||value=='739386046';
String taizLoginApi(String configured,String username){
  var base=configured.trim().replaceFirst(RegExp(r'/+

class RoleSection {
  final String title, endpoint;
  final IconData icon;
  final String? collection;
  final List<String> titleKeys;
  final Map<String, String> fields;
  const RoleSection(this.title, this.icon, this.endpoint, this.titleKeys, this.fields, {this.collection});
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

/// Only roles and GET endpoints already used by the corresponding web portals.
const mobileRoles = <String, MobileRole>{
  'lecturer': MobileRole('المعلم', Icons.co_present_rounded, [_schedule, _attendance, _exams, _teacherHomework, _archive, _alerts]),
  'school_principal': MobileRole('مدير المدرسة', Icons.school_rounded, [
    RoleSection('الشعب الدراسية', Icons.groups_rounded, '/schools/me/overview', ['section_name'], {'grade_name_ar':'الصف'}, collection:'sections'),
    RoleSection('المواد الدراسية', Icons.menu_book_rounded, '/schools/me/overview', ['title_ar'], {'section_name':'الشعبة','teacher_name_ar':'المعلم'}, collection:'courses'),
    RoleSection('طلبات التسجيل', Icons.how_to_reg_rounded, '/enrollment-requests', ['fullNameAr'], {'requestedGradeCode':'الصف','requestStatus':'الحالة'}),
    _attendance, _exams, _archive, _reports, _alerts]),
  'guardian': MobileRole('ولي الأمر', Icons.family_restroom_rounded, [
    RoleSection('متابعة الأبناء', Icons.people_rounded, '/guardians/my-children', ['full_name_ar'], {'school_name_ar':'المدرسة','grade_name_ar':'الصف','attended_lessons_count':'الحصص المسجلة'}), _alerts]),
  'supervisor': MobileRole('الموجه التربوي', Icons.fact_check_rounded, [
    RoleSection('مدارسي', Icons.school_rounded, '/supervision/my-schools', ['name_ar'], {'district_name_ar':'المديرية','ministry_code':'الرمز'}),
    RoleSection('الزيارات التوجيهية', Icons.assignment_turned_in_rounded, '/inspection-visits', ['school_name_ar'], {'scheduled_date':'التاريخ','status':'الحالة','recommendations':'التوصيات'}), _reports]),
  'governorate_admin': MobileRole('الإدارة المركزية', Icons.account_balance_rounded, [_schools, _districts, _exams, _reports]),
  'central_ops': MobileRole('إدارة المنصة', Icons.dashboard_rounded, [_schools, _districts, _reports]),
  'district_director': MobileRole('إدارة المديرية', Icons.location_city_rounded, [_schools, _districts, _reports]),
  'exam_committee': MobileRole('لجنة الاختبارات', Icons.assignment_rounded, [_exams]),
  'noc_soc_engineer': MobileRole('الدعم الفني', Icons.support_agent_rounded, [
    RoleSection('بلاغات الدعم', Icons.confirmation_number_rounded, '/support-tickets', ['subject_ar'], {'school_name_ar':'المدرسة','priority':'الأولوية','status':'الحالة'}),
  ]),
};

class RoleMobileHome extends StatefulWidget {
  final String role, fullName, token, apiBase;
  final VoidCallback onLogout;
  const RoleMobileHome({super.key, required this.role, required this.fullName, required this.token, required this.apiBase, required this.onLogout});
  @override
  State<RoleMobileHome> createState() => _RoleMobileHomeState();
}

class _RoleMobileHomeState extends State<RoleMobileHome> {
  int _tab = 0;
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
      const SizedBox(height: 16),
      const Text('هذه المساحة تعرض السجلات المتاحة لحسابك. إجراءات الإدارة والبث غير المتاحة في التطبيق تُستكمل من منصة الويب.'),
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
        : _RoleRecords(key: ValueKey(_tab), section: sections[_tab-1], apiBase: widget.apiBase, token: widget.token),
    );
  }
}

class _RoleRecords extends StatefulWidget {
  final RoleSection section;
  final String apiBase, token;
  const _RoleRecords({super.key, required this.section, required this.apiBase, required this.token});
  @override
  State<_RoleRecords> createState() => _RoleRecordsState();
}

class _RoleRecordsState extends State<_RoleRecords> {
  final _client = http.Client();
  List<Map<String,dynamic>> _rows = [];
  bool _busy = true;
  String? _error;
  @override
  void initState() { super.initState(); _load(); }
  @override
  void dispose() { _client.close(); super.dispose(); }
  Future<void> _load() async {
    setState(() { _busy=true; _error=null; _rows=[]; });
    try {
      final request = http.Request('GET', Uri.parse(widget.apiBase+widget.section.endpoint))
        ..followRedirects=false ..headers['Authorization']='Bearer '+widget.token;
      final response = await _client.send(request).then(http.Response.fromStream).timeout(const Duration(seconds:20));
      if (!mounted) return;
      if (response.statusCode!=200) {
        setState(() => _error = response.statusCode==401||response.statusCode==403
          ? 'لا تتوفر صلاحية الوصول أو انتهت الجلسة. أعد تسجيل الدخول.' : 'تعذر تحميل السجلات.');
        return;
      }
      final decoded = jsonDecode(utf8.decode(response.bodyBytes));
      final items = widget.section.collection == null ? decoded : (decoded is Map ? decoded[widget.section.collection] : null);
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
        ]),
      ))),
    ],
  ));
}
),'');
  if(base=='https://taiz-edu-api.onrender.com')base=taizProductionApi;
  if(isTaizDemo(username)&&base==taizProductionApi)return taizPreviewApi;
  return base;
}


class RoleSection {
  final String title, endpoint;
  final IconData icon;
  final String? collection;
  final List<String> titleKeys;
  final Map<String, String> fields;
  const RoleSection(this.title, this.icon, this.endpoint, this.titleKeys, this.fields, {this.collection});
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

/// Only roles and GET endpoints already used by the corresponding web portals.
const mobileRoles = <String, MobileRole>{
  'lecturer': MobileRole('المعلم', Icons.co_present_rounded, [_schedule, _attendance, _exams, _teacherHomework, _archive, _alerts]),
  'school_principal': MobileRole('مدير المدرسة', Icons.school_rounded, [
    RoleSection('الشعب الدراسية', Icons.groups_rounded, '/schools/me/overview', ['section_name'], {'grade_name_ar':'الصف'}, collection:'sections'),
    RoleSection('المواد الدراسية', Icons.menu_book_rounded, '/schools/me/overview', ['title_ar'], {'section_name':'الشعبة','teacher_name_ar':'المعلم'}, collection:'courses'),
    RoleSection('طلبات التسجيل', Icons.how_to_reg_rounded, '/enrollment-requests', ['fullNameAr'], {'requestedGradeCode':'الصف','requestStatus':'الحالة'}),
    _attendance, _exams, _archive, _reports, _alerts]),
  'guardian': MobileRole('ولي الأمر', Icons.family_restroom_rounded, [
    RoleSection('متابعة الأبناء', Icons.people_rounded, '/guardians/my-children', ['full_name_ar'], {'school_name_ar':'المدرسة','grade_name_ar':'الصف','attended_lessons_count':'الحصص المسجلة'}), _alerts]),
  'supervisor': MobileRole('الموجه التربوي', Icons.fact_check_rounded, [
    RoleSection('مدارسي', Icons.school_rounded, '/supervision/my-schools', ['name_ar'], {'district_name_ar':'المديرية','ministry_code':'الرمز'}),
    RoleSection('الزيارات التوجيهية', Icons.assignment_turned_in_rounded, '/inspection-visits', ['school_name_ar'], {'scheduled_date':'التاريخ','status':'الحالة','recommendations':'التوصيات'}), _reports]),
  'governorate_admin': MobileRole('الإدارة المركزية', Icons.account_balance_rounded, [_schools, _districts, _exams, _reports]),
  'central_ops': MobileRole('إدارة المنصة', Icons.dashboard_rounded, [_schools, _districts, _reports]),
  'district_director': MobileRole('إدارة المديرية', Icons.location_city_rounded, [_schools, _districts, _reports]),
  'exam_committee': MobileRole('لجنة الاختبارات', Icons.assignment_rounded, [_exams]),
  'noc_soc_engineer': MobileRole('الدعم الفني', Icons.support_agent_rounded, [
    RoleSection('بلاغات الدعم', Icons.confirmation_number_rounded, '/support-tickets', ['subject_ar'], {'school_name_ar':'المدرسة','priority':'الأولوية','status':'الحالة'}),
  ]),
};

class RoleMobileHome extends StatefulWidget {
  final String role, fullName, token, apiBase;
  final VoidCallback onLogout;
  const RoleMobileHome({super.key, required this.role, required this.fullName, required this.token, required this.apiBase, required this.onLogout});
  @override
  State<RoleMobileHome> createState() => _RoleMobileHomeState();
}

class _RoleMobileHomeState extends State<RoleMobileHome> {
  int _tab = 0;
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
      const SizedBox(height: 16),
      const Text('هذه المساحة تعرض السجلات المتاحة لحسابك. إجراءات الإدارة والبث غير المتاحة في التطبيق تُستكمل من منصة الويب.'),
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
        : _RoleRecords(key: ValueKey(_tab), section: sections[_tab-1], apiBase: widget.apiBase, token: widget.token),
    );
  }
}

class _RoleRecords extends StatefulWidget {
  final RoleSection section;
  final String apiBase, token;
  const _RoleRecords({super.key, required this.section, required this.apiBase, required this.token});
  @override
  State<_RoleRecords> createState() => _RoleRecordsState();
}

class _RoleRecordsState extends State<_RoleRecords> {
  final _client = http.Client();
  List<Map<String,dynamic>> _rows = [];
  bool _busy = true;
  String? _error;
  @override
  void initState() { super.initState(); _load(); }
  @override
  void dispose() { _client.close(); super.dispose(); }
  Future<void> _load() async {
    setState(() { _busy=true; _error=null; _rows=[]; });
    try {
      final request = http.Request('GET', Uri.parse(widget.apiBase+widget.section.endpoint))
        ..followRedirects=false ..headers['Authorization']='Bearer '+widget.token;
      final response = await _client.send(request).then(http.Response.fromStream).timeout(const Duration(seconds:20));
      if (!mounted) return;
      if (response.statusCode!=200) {
        setState(() => _error = response.statusCode==401||response.statusCode==403
          ? 'لا تتوفر صلاحية الوصول أو انتهت الجلسة. أعد تسجيل الدخول.' : 'تعذر تحميل السجلات.');
        return;
      }
      final decoded = jsonDecode(utf8.decode(response.bodyBytes));
      final items = widget.section.collection == null ? decoded : (decoded is Map ? decoded[widget.section.collection] : null);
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
        ]),
      ))),
    ],
  ));
}
