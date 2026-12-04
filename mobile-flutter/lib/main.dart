import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:http/http.dart' as http;
import 'mobile_library.dart';
import 'mobile_homework.dart';
import 'mobile_timetable.dart';
import 'mobile_practice.dart';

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
      theme: ThemeData(
        useMaterial3: true,
        scaffoldBackgroundColor: const Color(0xFFF8FAFC),
        colorScheme: ColorScheme.fromSeed(
          seedColor: const Color(0xFF0B2D5B),
          primary: const Color(0xFF0B2D5B),
          secondary: const Color(0xFFD4AF37),
        ),
        // Use installed device fonts; no external font download on weak connections.
        inputDecorationTheme: InputDecorationTheme(
          filled:true,fillColor:Colors.white,border:OutlineInputBorder(borderRadius:BorderRadius.circular(14)),
        ),
        cardTheme:CardThemeData(elevation:0,color:Colors.white,shape:RoundedRectangleBorder(borderRadius:BorderRadius.circular(16),side:const BorderSide(color:Color(0xFFDCE5EF)))),
        navigationBarTheme:const NavigationBarThemeData(backgroundColor:Colors.white,indicatorColor:Color(0xFFE3ECF7)),
      ),
      home: const MobileLoginScreen(),
    );
  }
}

class MobileLoginScreen extends StatefulWidget {
  const MobileLoginScreen({super.key});

  @override
  State<MobileLoginScreen> createState() => _MobileLoginScreenState();
}

class _MobileLoginScreenState extends State<MobileLoginScreen> {
  final _userCtrl = TextEditingController();
  final _passCtrl = TextEditingController();
  bool _loading = false;
  bool _showPassword=false;
  String? _error;

  // Configure an approved HTTPS API endpoint at build time.
  static const String apiBase = String.fromEnvironment('TAIZ_API_BASE');
  @override
  void dispose(){_userCtrl.dispose();_passCtrl.dispose();super.dispose();}


  Future<void> _login() async {
    if (_loading) return;
    final uri = Uri.tryParse(apiBase);
    if (uri==null||uri.scheme!='https'||uri.host.isEmpty||uri.userInfo.isNotEmpty||uri.hasQuery||uri.hasFragment) {
      setState(()=>_error='يلزم إعداد عنوان خادم HTTPS المعتمد في نسخة التطبيق');
      return;
    }
    if(_userCtrl.text.trim().isEmpty||_passCtrl.text.isEmpty){setState(()=>_error='أدخل اسم المستخدم وكلمة المرور');return;}
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final res = await http.post(
        Uri.parse('$apiBase/auth/login'),
        headers: {'Content-Type': 'application/json'},
        body: jsonEncode({
          'username': _userCtrl.text.trim(),
          'password': _passCtrl.text,
        }),
      ).timeout(const Duration(seconds:20));
      final data = jsonDecode(utf8.decode(res.bodyBytes));
      if (res.statusCode == 200) {
        if (!mounted) return;
        if(data['user']['role_code']!='student'){setState(()=>_error='هذه النسخة من التطبيق مخصصة للطلاب فقط');return;}
        _passCtrl.clear();
        Navigator.pushReplacement(
          context,
          MaterialPageRoute(
            builder: (_) => StudentMobileHome(
              token: data['access_token'],
              fullName: data['user']['full_name_ar'],
              accountId: data['user']['id'].toString(),
              schoolId: data['user']['school_id'].toString(),
            ),
          ),
        );
      } else {
        if(mounted)setState(() => _error = data['message_ar'] ?? 'فشل تسجيل الدخول');
      }
    } catch (e) {
      if(mounted)setState(() => _error = 'تعذر الاتصال بالخادم');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        backgroundColor: const Color(0xFF0B2D5B),
        foregroundColor: Colors.white,
        title: const Text('منصة التعليم الإلكتروني — تعز', style: TextStyle(fontSize: 16, fontWeight: FontWeight.bold)),
      ),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(20),
        child: Card(
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(18),
            side: const BorderSide(color: Color(0xFFD4AF37), width: 2),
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
                const Text('تعليم رقمي .. لمستقبل أفضل',style:TextStyle(color:Color(0xFF087568),fontWeight:FontWeight.bold)),
                const SizedBox(height: 16),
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
                  maxLength: 100,
                  decoration: const InputDecoration(labelText: 'اسم المستخدم', border: OutlineInputBorder()),
                ),
                const SizedBox(height: 12),
                TextField(
                  controller: _passCtrl,
                  obscureText: !_showPassword,
                  enableSuggestions: false,
                  autocorrect: false,
                  decoration: InputDecoration(labelText: 'كلمة المرور', suffixIcon:IconButton(tooltip:_showPassword?'إخفاء كلمة المرور':'إظهار كلمة المرور',icon:Icon(_showPassword?Icons.visibility_off:Icons.visibility),onPressed:()=>setState(()=>_showPassword=!_showPassword))),
                ),
                const SizedBox(height: 16),
                SizedBox(
                  width: double.infinity,
                  child: ElevatedButton(
                    style: ElevatedButton.styleFrom(
                      backgroundColor: const Color(0xFF0B2D5B),
                      foregroundColor: Colors.white,
                      padding: const EdgeInsets.symmetric(vertical: 14),
                    ),
                    onPressed: _loading || apiBase.isEmpty ? null : _login,
                    child: Text(_loading ? 'جاري التحقق...' : 'تسجيل الدخول الموحد'),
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
  const StudentMobileHome({super.key, required this.token, required this.fullName, required this.accountId, required this.schoolId});

  @override
  State<StudentMobileHome> createState() => _StudentMobileHomeState();
}

class _StudentMobileHomeState extends State<StudentMobileHome> {
  List<dynamic> _sessions = [];
  int _tab=0;
  bool _scheduleLoaded=false;
  bool _scheduleStale=false;
  String _localClock(dynamic value){
    final instant=DateTime.tryParse(value?.toString()??'');
    if(instant==null||!instant.isUtc)return 'موعد غير متاح';
    final local=instant.toUtc().add(const Duration(hours:3));
    String two(int n)=>n.toString().padLeft(2,'0');
    return '${local.year}-${two(local.month)}-${two(local.day)} • ${two(local.hour)}:${two(local.minute)}';
  }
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
      final res=await http.get(Uri.parse('${_MobileLoginScreenState.apiBase}/classrooms/my-schedule'),headers:{'Authorization':'Bearer ${widget.token}'}).timeout(const Duration(seconds:20));
      if(!mounted)return;
      setState((){
        if(res.statusCode==200){_sessions=jsonDecode(utf8.decode(res.bodyBytes)) as List;_scheduleLoaded=true;_scheduleStale=false;_statusMessage=null;}
        else{_sessions=[];_scheduleLoaded=false;_scheduleStale=false;_statusMessage='تعذر تحميل الجدول؛ تحقق من الدخول';}
      });
    }catch(_){if(mounted)setState(()=>{_scheduleStale=_scheduleLoaded,_statusMessage='تعذر الاتصال؛ يمكنك فتح المكتبة والكتب المحفوظة مؤقتاً'});}
    finally{if(mounted)setState(()=>_loadingSchedule=false);}
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        backgroundColor: const Color(0xFF0B2D5B),
        foregroundColor: Colors.white,
        title: Text('مرحباً، ${widget.fullName}', style: const TextStyle(fontSize: 15)),
        actions:[IconButton(tooltip:'تسجيل الخروج',icon:const Icon(Icons.logout),onPressed:()=>Navigator.pushReplacement(context,MaterialPageRoute<void>(builder:(_)=>const MobileLoginScreen())))],
      ),
      bottomNavigationBar: NavigationBar(selectedIndex:_tab,onDestinationSelected:(v)=>setState(()=>_tab=v),destinations:const [NavigationDestination(icon:Icon(Icons.calendar_month),label:'الجدول'),NavigationDestination(icon:Icon(Icons.live_tv),label:'البث'),NavigationDestination(icon:Icon(Icons.menu_book),label:'المكتبة'),NavigationDestination(icon:Icon(Icons.assignment),label:'الواجبات'),NavigationDestination(icon:Icon(Icons.quiz_outlined),label:'التدريبات')]),
      body: IndexedStack(index:_tab,children:[MobileTimetable(apiBase:_MobileLoginScreenState.apiBase,token:widget.token),Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          children: [
            FilledButton.icon(onPressed:_loadingSchedule?null:_fetchSchedule,icon:const Icon(Icons.refresh),label:const Text('تحديث جدول الحصص')),
            const Padding(padding:EdgeInsets.symmetric(vertical:8),child:Text('مشاهدة البث من منصة الويب حالياً؛ التطبيق يعرض المواعيد فقط.',textAlign:TextAlign.center)),
            if(_scheduleStale)const Text('المواعيد المعروضة من آخر تحديث في هذه الجلسة.'),
            if(_scheduleLoaded&&!_loadingSchedule&&_sessions.isEmpty)const Padding(padding:EdgeInsets.all(12),child:Text('لا توجد حصص بث مباشرة أو قادمة حالياً.')),
            if(_loadingSchedule)const LinearProgressIndicator(),
            if (_statusMessage != null)
              Container(
                width: double.infinity,
                padding: const EdgeInsets.all(12),
                margin: const EdgeInsets.symmetric(vertical: 8),
                decoration: BoxDecoration(
                  color: const Color(0xFF168578).withValues(alpha: 0.15),
                  borderRadius: BorderRadius.circular(10),
                ),
                child: Text(_statusMessage!, style: const TextStyle(color: Color(0xFF168578), fontWeight: FontWeight.bold)),
              ),
            Expanded(
              child: ListView.builder(
                itemCount: _sessions.length,
                itemBuilder: (ctx, i) {
                  final s = _sessions[i];
                  return Card(
                    margin: const EdgeInsets.only(bottom: 12),
                    child: ListTile(
                      title: Text(s['title_ar'], style: const TextStyle(fontWeight: FontWeight.bold, color: Color(0xFF0B2D5B))),
                      subtitle: Text('${s['school_name_ar']} • ${s['lecturer_name_ar']}\n${_localClock(s['scheduled_start'])} (اليمن)'),
                      isThreeLine:true,
                      trailing: Chip(label:Text(s['session_status']=='live'&&!_scheduleStale?'مباشرة':_scheduleStale?'آخر حالة':'مجدولة')),
                    ),
                  );
                },
              ),
            ),
          ],
        ),
      ),MobileLibrary(apiBase:_MobileLoginScreenState.apiBase,token:widget.token,accountId:widget.accountId,schoolId:widget.schoolId),MobileHomework(apiBase:_MobileLoginScreenState.apiBase,token:widget.token,accountId:widget.accountId,schoolId:widget.schoolId),MobilePractice(apiBase:_MobileLoginScreenState.apiBase,token:widget.token)]),
    );
  }
}
