import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:http/http.dart' as http;
import 'mobile_library.dart';
import 'mobile_homework.dart';
import 'mobile_timetable.dart';
import 'mobile_practice.dart';
import 'mobile_live.dart';
import 'mobile_roles.dart';
import 'mobile_role_workspace.dart';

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
        // Arabic-first platform fallbacks, without network font requests.
        fontFamily:'Tajawal',
        fontFamilyFallback:const ['Noto Sans Arabic','Noto Naskh Arabic','Tahoma','Arial'],
        textTheme:const TextTheme(headlineSmall:TextStyle(fontWeight:FontWeight.w800,height:1.45),titleLarge:TextStyle(fontWeight:FontWeight.w700,height:1.4),bodyMedium:TextStyle(height:1.5)),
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
  final _mfaCtrl=TextEditingController();
  String? _requestedRole;
  bool _needsMfa=false;
  bool get _isDemo=>isDemoUsername(normalizeMobileUsername(_userCtrl.text));
  void _resetVerification(){_needsMfa=false;_mfaCtrl.clear();_error=null;}
  bool _loading = false;
  bool _showPassword=false;
  String? _error;

  // Configure an approved HTTPS API endpoint at build time.
  static const String apiBase = String.fromEnvironment('TAIZ_API_BASE');
  @override
  void dispose(){_userCtrl.dispose();_passCtrl.dispose();_mfaCtrl.dispose();super.dispose();}


  Future<void> _login() async {
    if (_loading) return;
    final username=normalizeMobileUsername(_userCtrl.text);
    late final String selectedApi;
    try{selectedApi=loginApiBase(apiBase,username);}catch(_){setState(()=>_error='يلزم إعداد عنوان خادم HTTPS المعتمد في نسخة التطبيق');return;}
    if(_isDemo&&_requestedRole==null){setState(()=>_error='اختر البوابة التجريبية');return;}
    final code=normalizeMobileUsername(_mfaCtrl.text);
    if(_needsMfa&&!RegExp(r'^\d{6}
    if(_userCtrl.text.trim().isEmpty||_passCtrl.text.isEmpty){setState(()=>_error='أدخل اسم المستخدم وكلمة المرور');return;}
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final res = await http.post(
        Uri.parse('$selectedApi/auth/login'),
        headers: {'Content-Type': 'application/json'},
        body: jsonEncode({
          'username': username,
          if(_requestedRole!=null)'roleCode':_requestedRole,
          if(code.isNotEmpty)'mfaCode':code,
          'password': _passCtrl.text,
        }),
      ).timeout(const Duration(seconds:20));
      final data = jsonDecode(utf8.decode(res.bodyBytes));
      if (res.statusCode == 200) {
        if (!mounted) return;
        final role=data['user']['role_code'];
        if(role is! String||!roleLabels.containsKey(role)||(_requestedRole!=null&&role!=_requestedRole)){setState(()=>_error='لم يؤكد الخادم الصفة المطلوبة');return;}
        if(data['access_token'] is! String||(data['access_token'] as String).isEmpty){setState(()=>_error='لم يؤكد الخادم جلسة الدخول');return;}
        _passCtrl.clear();_mfaCtrl.clear();
        Navigator.pushReplacement(
          context,
          MaterialPageRoute(
            builder: (_) => StudentMobileHome(
              token: data['access_token'],
              role: role,
              apiBase:selectedApi,
              fullName: data['user']['full_name_ar'],
              accountId: data['user']['id'].toString(),
              schoolId: data['user']['school_id'].toString(),
            ),
          ),
        );
      } else {
        if(mounted)setState((){if(data['code']=='MFA_INVALID')_needsMfa=true;_error=data['message_ar']?.toString()??'فشل تسجيل الدخول';});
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
                  enabled:!_loading,
                  onChanged:(_)=>setState((){_requestedRole=null;_resetVerification();}),
                  maxLength: 128,
                  decoration: const InputDecoration(labelText: 'رقم الهاتف أو اسم المستخدم', prefixIcon:Icon(Icons.person_outline), border: OutlineInputBorder()),
                ),
                const SizedBox(height: 12),
                TextField(
                  controller: _passCtrl,
                  obscureText: !_showPassword,
                  enabled:!_loading,
                  onChanged:(_)=>setState(_resetVerification),
                  maxLength:256,
                  enableSuggestions: false,
                  autocorrect: false,
                  decoration: InputDecoration(labelText: 'كلمة المرور', suffixIcon:IconButton(tooltip:_showPassword?'إخفاء كلمة المرور':'إظهار كلمة المرور',icon:Icon(_showPassword?Icons.visibility_off:Icons.visibility),onPressed:()=>setState(()=>_showPassword=!_showPassword))),
                ),
                const SizedBox(height: 12),
                DropdownButtonFormField<String>(initialValue:_requestedRole??'',isExpanded:true,decoration:const InputDecoration(labelText:'الصفة / البوابة',prefixIcon:Icon(Icons.badge_outlined)),items:[if(!_isDemo)const DropdownMenuItem(value:'',child:Text('الصفة المعتمدة تلقائياً')),if(_isDemo&&_requestedRole==null)const DropdownMenuItem(value:'',child:Text('اختر البوابة التجريبية')),for(final role in roleLabels.entries)DropdownMenuItem(value:role.key,child:Text(role.value))],onChanged:_loading?null:(v)=>setState((){_requestedRole=v==null||v.isEmpty?null:v;_resetVerification();})),
                if(_needsMfa)Padding(padding:const EdgeInsets.only(top:12),child:TextField(controller:_mfaCtrl,enabled:!_loading,maxLength:6,keyboardType:TextInputType.number,decoration:const InputDecoration(labelText:'رمز المصادقة الثنائية',prefixIcon:Icon(Icons.verified_user_outlined)))),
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
  final String role,apiBase;
  bool get teacher=>role=='lecturer';
  bool get student=>role=='student';
  const StudentMobileHome({super.key, required this.token, required this.fullName, required this.accountId, required this.schoolId,required this.role,required this.apiBase});

  @override
  State<StudentMobileHome> createState() => _StudentMobileHomeState();
}

class _StudentMobileHomeState extends State<StudentMobileHome> {
  int _tab=0;
  @override
  Widget build(BuildContext context) {
    if(!widget.student&&!widget.teacher)return Scaffold(appBar:AppBar(backgroundColor:const Color(0xFF0B2D5B),foregroundColor:Colors.white,title:Text(roleLabels[widget.role]??'بوابة المستخدم'),actions:[IconButton(tooltip:'تسجيل الخروج',icon:const Icon(Icons.logout),onPressed:()=>Navigator.pushReplacement(context,MaterialPageRoute<void>(builder:(_)=>const MobileLoginScreen())))]),body:MobileRoleWorkspace(apiBase:widget.apiBase,token:widget.token,role:widget.role));
    return Scaffold(
      appBar: AppBar(
        backgroundColor: const Color(0xFF0B2D5B),
        foregroundColor: Colors.white,
        title: Column(crossAxisAlignment:CrossAxisAlignment.start,children:[Text(roleLabels[widget.role]??'بوابة المستخدم',style:const TextStyle(fontSize:12,color:Color(0xFFF3D778))),Text(widget.fullName,overflow:TextOverflow.ellipsis,style:const TextStyle(fontSize:16,fontWeight:FontWeight.bold))]),
        actions:[IconButton(tooltip:'تسجيل الخروج',icon:const Icon(Icons.logout),onPressed:()=>Navigator.pushReplacement(context,MaterialPageRoute<void>(builder:(_)=>const MobileLoginScreen())))],
      ),
      bottomNavigationBar: NavigationBar(selectedIndex:_tab,onDestinationSelected:(v)=>setState(()=>_tab=v),
        destinations:[
          const NavigationDestination(icon:Icon(Icons.calendar_month_outlined),selectedIcon:Icon(Icons.calendar_month_rounded),label:'الجدول'),
          NavigationDestination(icon:Icon(widget.teacher?Icons.videocam_outlined:Icons.live_tv_outlined),selectedIcon:Icon(widget.teacher?Icons.videocam_rounded:Icons.live_tv_rounded),label:widget.teacher?'الاستوديو':'البث'),
          if(widget.student)...const [
            NavigationDestination(icon:Icon(Icons.menu_book_outlined),selectedIcon:Icon(Icons.menu_book_rounded),label:'المكتبة'),
            NavigationDestination(icon:Icon(Icons.assignment_outlined),selectedIcon:Icon(Icons.assignment_rounded),label:'الواجبات'),
            NavigationDestination(icon:Icon(Icons.quiz_outlined),selectedIcon:Icon(Icons.quiz_rounded),label:'التدريبات'),
          ],
          const NavigationDestination(icon:Icon(Icons.grid_view_outlined),selectedIcon:Icon(Icons.grid_view_rounded),label:'خدماتي'),
        ]),
      body: IndexedStack(index:_tab,children:[
        MobileTimetable(apiBase:widget.apiBase,token:widget.token,teacher:widget.teacher),
        MobileLive(apiBase:widget.apiBase,token:widget.token,teacher:widget.teacher),
        if(widget.student)...[
          MobileLibrary(apiBase:widget.apiBase,token:widget.token,accountId:widget.accountId,schoolId:widget.schoolId),
          MobileHomework(apiBase:widget.apiBase,token:widget.token,accountId:widget.accountId,schoolId:widget.schoolId),
          MobilePractice(apiBase:widget.apiBase,token:widget.token),
        ],
        MobileRoleWorkspace(apiBase:widget.apiBase,token:widget.token,role:widget.role),
      ]),
    );
  }
}
).hasMatch(code)){setState(()=>_error='أدخل رمز المصادقة المكوّن من ستة أرقام');return;}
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
        final role=data['user']['role_code'];
        if(role!='student'&&role!='lecturer'){setState(()=>_error='هذه النسخة تدعم الطالب والمعلم');return;}
        _passCtrl.clear();
        Navigator.pushReplacement(
          context,
          MaterialPageRoute(
            builder: (_) => StudentMobileHome(
              token: data['access_token'],
              teacher: role=='lecturer',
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
  final bool teacher;
  const StudentMobileHome({super.key, required this.token, required this.fullName, required this.accountId, required this.schoolId,this.teacher=false});

  @override
  State<StudentMobileHome> createState() => _StudentMobileHomeState();
}

class _StudentMobileHomeState extends State<StudentMobileHome> {
  int _tab=0;
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        backgroundColor: const Color(0xFF0B2D5B),
        foregroundColor: Colors.white,
        title: Column(crossAxisAlignment:CrossAxisAlignment.start,children:[Text(widget.teacher?'بوابة المعلم':'بوابة الطالب',style:const TextStyle(fontSize:12,color:Color(0xFFF3D778))),Text(widget.fullName,overflow:TextOverflow.ellipsis,style:const TextStyle(fontSize:16,fontWeight:FontWeight.bold))]),
        actions:[IconButton(tooltip:'تسجيل الخروج',icon:const Icon(Icons.logout),onPressed:()=>Navigator.pushReplacement(context,MaterialPageRoute<void>(builder:(_)=>const MobileLoginScreen())))],
      ),
      bottomNavigationBar: NavigationBar(selectedIndex:_tab,onDestinationSelected:(v)=>setState(()=>_tab=v),
        destinations:[
          const NavigationDestination(icon:Icon(Icons.calendar_month_outlined),selectedIcon:Icon(Icons.calendar_month_rounded),label:'الجدول'),
          NavigationDestination(icon:Icon(widget.teacher?Icons.videocam_outlined:Icons.live_tv_outlined),selectedIcon:Icon(widget.teacher?Icons.videocam_rounded:Icons.live_tv_rounded),label:widget.teacher?'الاستوديو':'البث'),
          if(!widget.teacher)...const [
            NavigationDestination(icon:Icon(Icons.menu_book_outlined),selectedIcon:Icon(Icons.menu_book_rounded),label:'المكتبة'),
            NavigationDestination(icon:Icon(Icons.assignment_outlined),selectedIcon:Icon(Icons.assignment_rounded),label:'الواجبات'),
            NavigationDestination(icon:Icon(Icons.quiz_outlined),selectedIcon:Icon(Icons.quiz_rounded),label:'التدريبات'),
          ],
        ]),
      body: IndexedStack(index:_tab,children:[
        MobileTimetable(apiBase:widget.apiBase,token:widget.token,teacher:widget.teacher),
        MobileLive(apiBase:widget.apiBase,token:widget.token,teacher:widget.teacher),
        if(!widget.teacher)...[
          MobileLibrary(apiBase:widget.apiBase,token:widget.token,accountId:widget.accountId,schoolId:widget.schoolId),
          MobileHomework(apiBase:widget.apiBase,token:widget.token,accountId:widget.accountId,schoolId:widget.schoolId),
          MobilePractice(apiBase:widget.apiBase,token:widget.token),
        ],
      ]),
    );
  }
}
