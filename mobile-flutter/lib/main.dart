import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:http/http.dart' as http;
import 'mobile_library.dart';
import 'mobile_homework.dart';
import 'mobile_live.dart';
import 'mobile_practice.dart';
import 'mobile_timetable.dart';
import 'mobile_roles.dart';
import 'public_portal.dart';
import 'donor_web_portal.dart';

void main() {
  runApp(const TaizElearningApp());
}

class TaizElearningApp extends StatelessWidget {
  const TaizElearningApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'منصة التعليم الإلكتروني - تعز',
      debugShowCheckedModeBanner: false,
      locale: const Locale('ar', 'YE'),
      supportedLocales: const [Locale('ar', 'YE')],
      localizationsDelegates: const [
        GlobalMaterialLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
      ],
      theme: TaizMobileDesign.theme(),
      home: Builder(builder: (context) => PublicPortal(onLogin: () {
        Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => const MobileLoginScreen()));
      })),
    );
  }
}

/// Shared visual language for native role dashboards.
abstract final class TaizMobileDesign {
  static const blue = Color(0xFF244C70);
  static const navy = Color(0xFF102E4A);
  static const green = Color(0xFF15966B);
  static const amber = Color(0xFFE99A35);
  static const red = Color(0xFFD94B4B);
  static const surface = Color(0xFFF3F5F8);
  static const border = Color(0xFFE1E7F0);
  static const gradient = LinearGradient(
    begin: Alignment.topRight, end: Alignment.bottomLeft,
    colors: [navy, blue, Color(0xFF275F70)],
  );

  static ThemeData theme() {
    final base = ThemeData(useMaterial3: true, fontFamily: 'Vazirmatn',
      scaffoldBackgroundColor: surface,
      colorScheme: ColorScheme.fromSeed(seedColor: blue, primary: blue,
        secondary: green, surface: Colors.white, error: const Color(0xFFB3261E)));
    return base.copyWith(
      textTheme: base.textTheme.copyWith(
        headlineSmall: const TextStyle(fontSize: 26, fontWeight: FontWeight.w800, height: 1.35),
        titleLarge: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800, height: 1.4),
        titleMedium: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700, height: 1.45),
        bodyLarge: const TextStyle(fontSize: 16, height: 1.6),
        bodyMedium: const TextStyle(fontSize: 15, height: 1.5),
        labelLarge: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700),
      ).apply(fontFamily: 'Vazirmatn', bodyColor: navy, displayColor: navy),
      appBarTheme: const AppBarTheme(backgroundColor: Colors.white, foregroundColor: navy,
        centerTitle: true, elevation: 0, scrolledUnderElevation: 1),
      cardTheme: CardThemeData(color: Colors.white, elevation: 0,
        margin: EdgeInsets.zero, shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(20), side: const BorderSide(color: border))),
      filledButtonTheme: FilledButtonThemeData(style: FilledButton.styleFrom(
        minimumSize: const Size(0, 48), padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 12),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)))),
      inputDecorationTheme: InputDecorationTheme(filled: true, fillColor: surface,
        contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 16),
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: const BorderSide(color: border)),
        enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: const BorderSide(color: border))),
      navigationBarTheme: const NavigationBarThemeData(backgroundColor: Colors.white,
        indicatorColor: Color(0xFFE4EDFC), height: 76),
    );
  }
}

class _PortalTile extends StatelessWidget {
  final IconData icon;
  final String label;
  final VoidCallback onTap;
  const _PortalTile({required this.icon, required this.label, required this.onTap});
  @override
  Widget build(BuildContext context) => Card(
    clipBehavior: Clip.antiAlias,
    child: InkWell(onTap: onTap, child: Padding(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 14),
      child: Column(mainAxisSize: MainAxisSize.min, children: [
        Container(padding: const EdgeInsets.all(12),
          decoration: BoxDecoration(color: const Color(0xFFEAF1FC), borderRadius: BorderRadius.circular(15)),
          child: Icon(icon, size: 30, color: TaizMobileDesign.blue)),
        const SizedBox(height: 8),
        Text(label, textAlign: TextAlign.center, style: Theme.of(context).textTheme.labelLarge),
      ]),
    )),
  );
}

class MobileLoginScreen extends StatefulWidget {
  const MobileLoginScreen({super.key});

  @override
  State<MobileLoginScreen> createState() => _MobileLoginScreenState();
}

class _MobileLoginScreenState extends State<MobileLoginScreen> {
  final _userCtrl = TextEditingController();
  final _passCtrl = TextEditingController();
  final _mfaCtrl = TextEditingController();
  String? _requestedRole;
  bool _loading = false;
  bool _showPassword=false;
  String? _error;
  String? _progress;

  Future<bool> _awaitDemoReady(String api) async {
    final deadline = DateTime.now().add(const Duration(minutes: 5));
    final client = http.Client();
    try {
      while (mounted && DateTime.now().isBefore(deadline)) {
        try {
          final request = http.Request('GET', Uri.parse('$api/actuator/health'))..followRedirects=false;
          final result = await client.send(request).then(http.Response.fromStream).timeout(const Duration(seconds: 12));
          if (result.statusCode == 200 && jsonDecode(utf8.decode(result.bodyBytes))['status'] == 'UP') return mounted;
        } catch (_) { /* The free demonstration service may still be starting. */ }
        if (!mounted) return false;
        await Future<void>.delayed(const Duration(seconds: 4));
      }
      return false;
    } finally { client.close(); }
  }

  // Configure an approved HTTPS API endpoint at build time.
  static const String apiBase = String.fromEnvironment('TAIZ_API_BASE');
  @override
  void dispose(){_userCtrl.dispose();_passCtrl.dispose();_mfaCtrl.dispose();super.dispose();}


  Future<void> _login() async {
    if (_loading) return;
    final username = normalizeTaizLogin(_userCtrl.text);
    final selectedApi = taizLoginApi(apiBase, username);
    final uri = Uri.tryParse(selectedApi);
    if (uri==null||uri.scheme!='https'||uri.host.isEmpty||uri.userInfo.isNotEmpty||uri.hasQuery||uri.hasFragment) {
      setState(()=>_error='يلزم إعداد عنوان خادم HTTPS المعتمد في نسخة التطبيق');
      return;
    }
    if(selectedApi==taizPreviewApi&&!isTaizDemo(username)){setState(()=>_error='هذه بيئة تجريبية؛ استخدم حساب العرض فقط ولا تدخل بيانات حسابك الحقيقي');return;}
    if(isTaizDemo(username)&&_requestedRole==null){setState(()=>_error='اختر الصفة التجريبية');return;}
    if(username.isEmpty||_passCtrl.text.isEmpty){setState(()=>_error='أدخل اسم المستخدم وكلمة المرور');return;}
    setState(() {
      _loading = true;
      _error = null;
      _progress = selectedApi == taizPreviewApi ? 'جارٍ التحقق من جاهزية خادم العرض التجريبي…' : 'جارٍ تسجيل الدخول…';
    });
    try {
      if (selectedApi == taizPreviewApi) {
        if (!await _awaitDemoReady(selectedApi)) {
          if (mounted) setState(() => _error = 'خادم العرض لم يصبح جاهزاً بعد. أعد المحاولة؛ لم تُرسل كلمة المرور.');
          return;
        }
        if (!mounted) return;
        setState(() => _progress = 'الخادم جاهز — جارٍ تسجيل الدخول…');
      }
      final request = http.Request('POST', Uri.parse('$selectedApi/auth/login'))
        ..followRedirects=false
        ..headers['Content-Type']='application/json'
        ..body=jsonEncode({
          'username': username,
          'password': _passCtrl.text,
          if(_requestedRole!=null) 'roleCode': _requestedRole,
          'mfaCode': _mfaCtrl.text.trim().isEmpty ? null : normalizeTaizLogin(_mfaCtrl.text),
        });
      final res = await request.send().then(http.Response.fromStream).timeout(const Duration(seconds:20));
      if (!mounted) return;
      if (res.statusCode == 503 || res.statusCode == 502) {
        setState(() => _error = 'الخادم غير جاهز مؤقتاً. أعد المحاولة.'); return;
      }
      if (res.statusCode == 429) {
        setState(() => _error = 'محاولات كثيرة. انتظر قبل إعادة تسجيل الدخول.'); return;
      }
      final data = jsonDecode(utf8.decode(res.bodyBytes));
      if (data is! Map) { setState(() => _error = 'استجابة الخادم غير صالحة'); return; }
      if (res.statusCode == 200) {
        if (!mounted) return;
        final user = data['user'];
        final token = data['access_token'];
        if (user is! Map || token is! String || token.isEmpty ||
            user['role_code'] is! String || user['full_name_ar'] is! String) {
          setState(() => _error='استجابة الدخول غير صالحة'); return;
        }
        final role = user['role_code'] as String;
        final name = user['full_name_ar'] as String;
        if(_requestedRole!=null&&role!=_requestedRole){setState(()=>_error='لم يؤكد الخادم الصفة المطلوبة');return;}
        if (role != 'student' && !mobileRoles.containsKey(role)) {
          setState(() => _error='لا تتوفر واجهة لهذا الدور بعد'); return;
        }
        if (role == 'student' && (user['id'] == null || (user['school_id']?.toString().isEmpty ?? true))) {
          setState(() => _error='تعذر التحقق من ارتباط الحساب بالمدرسة'); return;
        }
        _passCtrl.clear();
        _mfaCtrl.clear();
        Navigator.pushReplacement(context, MaterialPageRoute<void>(builder: (routeContext) =>
          role == 'student' ? StudentMobileHome(token: token, fullName: name,
            accountId: user['id'].toString(), schoolId: user['school_id'].toString(), apiBase: selectedApi)
          : RoleMobileHome(role: role, fullName: name, token: token, apiBase: selectedApi,
            onLogout: () => Navigator.of(routeContext).popUntil((route) => route.isFirst))));
      } else {
        if(mounted)setState(() => _error = data['message_ar'] is String ? data['message_ar'] as String : 'فشل تسجيل الدخول');
      }
    } catch (e) {
      if(mounted)setState(() => _error = 'تعذر الاتصال بالخادم');
    } finally {
      if (mounted) setState(() { _loading = false; _progress = null; });
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('منصة التعليم الإلكتروني — تعز', style: TextStyle(fontSize: 17, fontWeight: FontWeight.bold)),
      ),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(20),
        child: Card(
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(18),
            side: const BorderSide(color: TaizMobileDesign.border),
          ),
          child: Padding(
            padding: const EdgeInsets.all(20),
            child: Column(
              children: [
                ClipRRect(
                  borderRadius: BorderRadius.circular(10),
                  child: Image.asset('assets/images/official-emblem.jpg', height: 95),
                ),
                const SizedBox(height: 12),
                const Text(
                  'وزارة التربية والتعليم — مكتب تعز',
                  style: TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: Color(0xFF0B2D5B)),
                ),
                const SizedBox(height: 8),
                const Text('رؤية تعز للتعليم عن بُعد',style:TextStyle(color:Color(0xFF087568),fontWeight:FontWeight.bold)),
                const SizedBox(height: 16),
                if(taizLoginApi(apiBase,'')==taizPreviewApi)const Padding(padding:EdgeInsets.only(bottom:12),child:Text('بيئة تجريبية معزولة — لا تستخدم بيانات الحساب الحقيقي.',textAlign:TextAlign.center)),
                if(taizLoginApi(apiBase,'')==taizPreviewApi) ...[
                  OutlinedButton.icon(onPressed: _loading ? null : () => setState(() { _userCtrl.text='739386046'; _requestedRole='student'; _passCtrl.clear(); _mfaCtrl.clear(); _error=null; }), icon: const Icon(Icons.badge_outlined), label: const Text('استخدام رقم حساب العرض')),
                  const SizedBox(height: 8),
                  OutlinedButton.icon(onPressed: _loading ? null : () => openDonorWebPortal(context), icon: const Icon(Icons.language), label: const Text('جميع شاشات المنصة — عرض الويب')),
                  const Padding(padding: EdgeInsets.only(bottom:12), child:Text('عرض الويب يتطلب تسجيل الدخول مجدداً بحساب العرض. لا تُشارك جلسة التطبيق أو كلمة المرور معه.',textAlign:TextAlign.center)),
                ],
                if (_loading && _progress != null) Padding(padding: const EdgeInsets.only(bottom:12), child: Column(children:[const LinearProgressIndicator(),const SizedBox(height:8),Text(_progress!,textAlign:TextAlign.center)])),
                if(apiBase.isEmpty)const Padding(padding:EdgeInsets.only(bottom:12),child:Text('نسخة معاينة محلية — لم يُربط خادم معتمد بعد.',textAlign:TextAlign.center)),
                if (_error != null)
                  Container(
                    padding: const EdgeInsets.all(10),
                    margin: const EdgeInsets.only(bottom: 12),
                    decoration: BoxDecoration(color: Colors.red.shade50, borderRadius: BorderRadius.circular(8)),
                    child: Text(_error!, style: const TextStyle(color: Colors.red, fontWeight: FontWeight.bold)),
                  ),
                TextField(
                  controller: _userCtrl,
                  autocorrect: false,
                  enabled: !_loading,
                  onChanged: (_) => setState(() { _requestedRole=null; _mfaCtrl.clear(); _error=null; }),
                  maxLength: 128,
                  decoration: const InputDecoration(labelText: 'رقم الهاتف أو اسم المستخدم', prefixIcon: Icon(Icons.person_outline_rounded)),
                ),
                const SizedBox(height: 12),
                TextField(
                  controller: _passCtrl,
                  enabled: !_loading,
                  obscureText: !_showPassword,
                  enableSuggestions: false,
                  autocorrect: false,
                  decoration: InputDecoration(labelText: 'كلمة المرور', prefixIcon: const Icon(Icons.lock_outline_rounded), suffixIcon:IconButton(tooltip:_showPassword?'إخفاء كلمة المرور':'إظهار كلمة المرور',icon:Icon(_showPassword?Icons.visibility_off:Icons.visibility),onPressed:()=>setState(()=>_showPassword=!_showPassword))),
                ),
                const SizedBox(height: 12),
                DropdownButtonFormField<String>(key: ValueKey(_requestedRole ?? ''), initialValue: _requestedRole ?? '', isExpanded: true,
                  decoration: const InputDecoration(labelText: 'الصفة / البوابة', prefixIcon: Icon(Icons.badge_outlined)),
                  items: [const DropdownMenuItem(value: '', child: Text('الصفة المعتمدة تلقائياً')), const DropdownMenuItem(value: 'student', child: Text('الطالب')), for(final entry in mobileRoles.entries) DropdownMenuItem(value: entry.key, child: Text(entry.value.title))],
                  onChanged: _loading ? null : (v) => setState(() { _requestedRole=v==null||v.isEmpty?null:v; _mfaCtrl.clear(); _error=null; })),
                const SizedBox(height: 12),
                TextField(
                  enabled: !_loading,
                  controller: _mfaCtrl,
                  keyboardType: TextInputType.number,
                  textDirection: TextDirection.ltr,
                  autofillHints: const [AutofillHints.oneTimeCode],
                  maxLength: 6,
                  decoration: const InputDecoration(labelText: 'رمز المصادقة الثنائية عند تفعيله', prefixIcon: Icon(Icons.shield_outlined)),
                ),
                const SizedBox(height: 16),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton(
                    onPressed: _loading || apiBase.isEmpty ? null : _login,
                    child: Text(_loading ? (_progress ?? 'جارٍ التحقق…') : 'تسجيل الدخول الموحد', textAlign: TextAlign.center),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class StudentMobileHome extends StatefulWidget {
  final String token;
  final String fullName;
  final String accountId;
  final String schoolId;
  final String apiBase;
  const StudentMobileHome({super.key, required this.token, required this.fullName, required this.accountId, required this.schoolId, this.apiBase = const String.fromEnvironment('TAIZ_API_BASE')});

  @override
  State<StudentMobileHome> createState() => _StudentMobileHomeState();
}

class _StudentMobileHomeState extends State<StudentMobileHome> {
  List<dynamic> _sessions = [];
  int _tab=0;
  bool _loadingSchedule=false;
  String? _statusMessage;

  @override
  void initState() {
    super.initState();
    _fetchSchedule();
  }

  Future<void> _fetchSchedule() async {
    if(_loadingSchedule)return;
    setState(()=>_loadingSchedule=true);
    try{
      final res=await http.get(Uri.parse('${widget.apiBase}/classrooms/my-schedule'),headers:{'Authorization':'Bearer ${widget.token}'}).timeout(const Duration(seconds:20));
      if(!mounted)return;
      setState((){
        if(res.statusCode==200){_sessions=jsonDecode(utf8.decode(res.bodyBytes)) as List;_statusMessage=null;}
        else{_sessions=[];_statusMessage='تعذر تحميل الجدول؛ تحقق من الدخول';}
      });
    }catch(_){if(mounted)setState((){_sessions=[];_statusMessage='تعذر الاتصال؛ يمكنك فتح المكتبة والكتب المحفوظة مؤقتاً';});}
    finally{if(mounted)setState(()=>_loadingSchedule=false);}
  }

  void _logout() => Navigator.of(context).popUntil((route) => route.isFirst);

  void _navigate(int index) => setState(() => _tab = index);
  void _openService(String title, Widget body) => Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => Scaffold(appBar: AppBar(title: Text(title)), body: body)));

  String _sessionTitle(dynamic session) => session is Map
      ? (session['title_ar']?.toString() ?? 'حصة دراسية') : 'حصة دراسية';

  Widget _sessionCard(dynamic session) {
    final item = session is Map ? session : const {};
    final live = item['session_status'] == 'live';
    final date = DateTime.tryParse(item['scheduled_start']?.toString() ?? '')?.toLocal();
    final time = date == null ? 'الموعد غير متاح' :
      '${MaterialLocalizations.of(context).formatShortDate(date)} • ${MaterialLocalizations.of(context).formatTimeOfDay(TimeOfDay.fromDateTime(date))}';
    return Card(child: ListTile(
      contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
      leading: Container(padding: const EdgeInsets.all(10),
        decoration: BoxDecoration(color: const Color(0xFFEAF1FC), borderRadius: BorderRadius.circular(12)),
        child: const Icon(Icons.school_outlined, color: TaizMobileDesign.blue)),
      title: Text(_sessionTitle(item), style: Theme.of(context).textTheme.titleMedium),
      subtitle: Text('${item['lecturer_name_ar'] ?? 'المعلم'}\n$time'),
      isThreeLine: true,
      trailing: Text(live ? 'مباشرة' : 'مجدولة',
        style: TextStyle(color: live ? TaizMobileDesign.green : TaizMobileDesign.navy, fontWeight: FontWeight.w700)),
    ));
  }

  Widget _scheduleNotice() {
    if (_loadingSchedule) return const LinearProgressIndicator();
    if (_statusMessage != null) return Card(child: Padding(
      padding: const EdgeInsets.all(16),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Text(_statusMessage!, style: const TextStyle(color: Color(0xFF92501A))),
        TextButton.icon(onPressed: _fetchSchedule, icon: const Icon(Icons.refresh_rounded), label: const Text('إعادة المحاولة')),
      ]),
    ));
    return const SizedBox.shrink();
  }

  Widget _home() => RefreshIndicator(onRefresh: _fetchSchedule, child: ListView(
    physics: const AlwaysScrollableScrollPhysics(), padding: const EdgeInsets.fromLTRB(16, 16, 16, 24),
    children: [
      Container(
        padding: const EdgeInsets.all(20),
        decoration: BoxDecoration(gradient: TaizMobileDesign.gradient,
          borderRadius: BorderRadius.circular(24),
          boxShadow: const [BoxShadow(color: Color(0x242457A7), blurRadius: 18, offset: Offset(0, 8))]),
        child: Row(children: [
          Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            const Text('مرحباً بك', style: TextStyle(color: Color(0xFFDCE8FA), fontSize: 15)),
            Text(widget.fullName, style: const TextStyle(color: Colors.white, fontSize: 24, fontWeight: FontWeight.w800)),
            const SizedBox(height: 6),
            const Text('في رحلتك نحو مستقبل أفضل', style: TextStyle(color: Color(0xFFDCE8FA), height: 1.5)),
          ])),
          const Icon(Icons.school_rounded, color: Colors.white, size: 52),
        ]),
      ),
      const SizedBox(height: 16),
      Card(child: Padding(padding: const EdgeInsets.all(16), child: Column(
        crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [
            const Icon(Icons.calendar_month_rounded, color: TaizMobileDesign.blue),
            const SizedBox(width: 8),
            Expanded(child: Text('جدول حصصك', style: Theme.of(context).textTheme.titleMedium)),
            if (!_loadingSchedule && _statusMessage == null)
              Container(padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
                decoration: BoxDecoration(color: TaizMobileDesign.blue, borderRadius: BorderRadius.circular(12)),
                child: Text('${_sessions.length}', style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w800))),
          ]),
          const SizedBox(height: 12),
          _scheduleNotice(),
          if (!_loadingSchedule && _statusMessage == null && _sessions.isEmpty)
            const Text('لا توجد حصص متاحة في الجدول حالياً.'),
          for (final session in _sessions.take(3)) Padding(
            padding: const EdgeInsets.only(top: 8), child: _sessionCard(session)),
        ],
      ))),
      const SizedBox(height: 12),
      FilledButton.icon(onPressed: () => _navigate(1),
        icon: const Icon(Icons.play_circle_outline_rounded), label: const Text('الحصص المباشرة والجدول')),
      const SizedBox(height: 8),
      OutlinedButton.icon(onPressed: () => _openService('البث المباشر', MobileLive(apiBase: widget.apiBase, token: widget.token, teacher: false)), icon: const Icon(Icons.live_tv_outlined), label: const Text('دخول قاعة البث التجريبية')),
      const Text('البث المدمج قيد التحقق في بيئة المعاينة فقط.', style: TextStyle(fontSize: 12)),
      const SizedBox(height: 20),
      Text('اختصاراتي', style: Theme.of(context).textTheme.titleLarge),
      const SizedBox(height: 10),
      LayoutBuilder(builder: (context, constraints) {
        final scale = MediaQuery.textScalerOf(context).scale(15) / 15;
        final columns = constraints.maxWidth >= 620 ? 4 : (constraints.maxWidth >= 320 && scale <= 1.2 ? 3 : 2);
        final width = (constraints.maxWidth - (columns - 1) * 10) / columns;
        return Wrap(spacing: 10, runSpacing: 10, children: [
          SizedBox(width: width, child: _PortalTile(icon: Icons.calendar_month_rounded, label: 'جدولي الدراسي', onTap: () => _navigate(1))),
          SizedBox(width: width, child: _PortalTile(icon: Icons.menu_book_rounded, label: 'مكتبتي', onTap: () => _navigate(2))),
          SizedBox(width: width, child: _PortalTile(icon: Icons.assignment_rounded, label: 'الواجبات', onTap: () => _navigate(3))),
          SizedBox(width: width, child: _PortalTile(icon: Icons.quiz_outlined, label: 'التدريبات', onTap: () => _openService('التدريبات', MobilePractice(apiBase: widget.apiBase, token: widget.token)))),
          SizedBox(width: width, child: _PortalTile(icon: Icons.calendar_view_week, label: 'الجدول الأسبوعي', onTap: () => _openService('الجدول الأسبوعي', MobileTimetable(apiBase: widget.apiBase, token: widget.token, teacher: false)))),
        ]);
      }),
    ],
  ));

  Widget _schedule() => RefreshIndicator(onRefresh: _fetchSchedule, child: ListView(
    physics: const AlwaysScrollableScrollPhysics(), padding: const EdgeInsets.all(16),
    children: [
      Text('جدولي الدراسي', style: Theme.of(context).textTheme.headlineSmall),
      const Text('مواعيد الحصص المسجلة في المنصة'),
      const SizedBox(height: 12),
      OutlinedButton.icon(onPressed: _loadingSchedule ? null : _fetchSchedule,
        icon: const Icon(Icons.refresh_rounded), label: const Text('تحديث الجدول')),
      _scheduleNotice(),
      if (!_loadingSchedule && _statusMessage == null && _sessions.isEmpty)
        const Padding(padding: EdgeInsets.all(16), child: Text('لا توجد حصص متاحة حالياً.')),
      for (final session in _sessions) Padding(padding: const EdgeInsets.only(top: 10), child: _sessionCard(session)),
    ],
  ));

  @override
  Widget build(BuildContext context) {
    const destinations = [
      NavigationDestination(icon: Icon(Icons.home_outlined), selectedIcon: Icon(Icons.home_rounded), label: 'الرئيسية'),
      NavigationDestination(icon: Icon(Icons.calendar_month_outlined), selectedIcon: Icon(Icons.calendar_month_rounded), label: 'الحصص'),
      NavigationDestination(icon: Icon(Icons.menu_book_outlined), selectedIcon: Icon(Icons.menu_book_rounded), label: 'المكتبة'),
      NavigationDestination(icon: Icon(Icons.assignment_outlined), selectedIcon: Icon(Icons.assignment_rounded), label: 'الواجبات'),
    ];
    return Scaffold(
      appBar: AppBar(
        title: Row(mainAxisSize: MainAxisSize.min, children: [
          Image.asset('assets/images/official-emblem.jpg', height: 34, width: 38, fit: BoxFit.contain),
          const SizedBox(width: 8),
          const Flexible(child: Text('منصة التعليم الإلكتروني\nتعز', textAlign: TextAlign.center,
            style: TextStyle(fontSize: 15, fontWeight: FontWeight.w800))),
        ]),
        actions: [IconButton(tooltip: 'تسجيل الخروج', icon: const Icon(Icons.logout_rounded), onPressed: _logout)],
      ),
      drawer: Drawer(child: SafeArea(child: ListView(padding: EdgeInsets.zero, children: [
        Container(padding: const EdgeInsets.all(22), decoration: const BoxDecoration(gradient: TaizMobileDesign.gradient),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            const CircleAvatar(radius: 27, backgroundColor: Colors.white, child: Icon(Icons.person_rounded, color: TaizMobileDesign.blue, size: 30)),
            const SizedBox(height: 12),
            Text(widget.fullName, style: const TextStyle(color: Colors.white, fontSize: 19, fontWeight: FontWeight.w800)),
            const Text('طالب', style: TextStyle(color: Color(0xFFDCE8FA))),
          ])),
        const SizedBox(height: 8),
        for (var i=0; i<destinations.length; i++)
          ListTile(selected: _tab == i, selectedColor: TaizMobileDesign.blue,
            leading: destinations[i].icon, title: Text(destinations[i].label),
            onTap: () { Navigator.pop(context); _navigate(i); }),
        const Divider(),
        ListTile(leading: const Icon(Icons.logout_rounded, color: TaizMobileDesign.red), title: const Text('تسجيل الخروج'),
          onTap: _logout),
      ]))),
      bottomNavigationBar: NavigationBar(selectedIndex: _tab, onDestinationSelected: _navigate, destinations: destinations),
      body: IndexedStack(index: _tab, children: [
        _home(), _schedule(),
        MobileLibrary(apiBase: widget.apiBase, token: widget.token, accountId: widget.accountId, schoolId: widget.schoolId),
        MobileHomework(apiBase: widget.apiBase, token: widget.token, accountId: widget.accountId, schoolId: widget.schoolId),
      ]),
    );
  }
}
