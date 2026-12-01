import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:google_fonts/google_fonts.dart';
import 'package:http/http.dart' as http;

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
        textTheme: GoogleFonts.ibmPlexSansArabicTextTheme(),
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
  final _userCtrl = TextEditingController(text: 'student.ahmed');
  final _passCtrl = TextEditingController(text: 'TaizEdu@2026');
  bool _loading = false;
  String? _error;

  // ملاحظة: على محاكي أندرويد استخدم 10.0.2.2 بدلاً من localhost
  static const String apiBase = 'http://10.0.2.2:8080/api/v1';

  Future<void> _login() async {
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
      );
      final data = jsonDecode(utf8.decode(res.bodyBytes));
      if (res.statusCode == 200) {
        if (!mounted) return;
        Navigator.pushReplacement(
          context,
          MaterialPageRoute(
            builder: (_) => StudentMobileHome(
              token: data['access_token'],
              fullName: data['user']['full_name_ar'],
            ),
          ),
        );
      } else {
        setState(() => _error = data['message_ar'] ?? 'فشل تسجيل الدخول');
      }
    } catch (e) {
      setState(() => _error = 'تعذر الاتصال بالخادم: $e');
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
                const SizedBox(height: 16),
                if (_error != null)
                  Container(
                    padding: const EdgeInsets.all(10),
                    margin: const EdgeInsets.only(bottom: 12),
                    decoration: BoxDecoration(color: Colors.red.shade50, borderRadius: BorderRadius.circular(8)),
                    child: Text(_error!, style: const TextStyle(color: Colors.red, fontWeight: FontWeight.bold)),
                  ),
                TextField(
                  controller: _userCtrl,
                  decoration: const InputDecoration(labelText: 'اسم المستخدم', border: OutlineInputBorder()),
                ),
                const SizedBox(height: 12),
                TextField(
                  controller: _passCtrl,
                  obscureText: true,
                  decoration: const InputDecoration(labelText: 'كلمة المرور', border: OutlineInputBorder()),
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
                    onPressed: _loading ? null : _login,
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
  const StudentMobileHome({super.key, required this.token, required this.fullName});

  @override
  State<StudentMobileHome> createState() => _StudentMobileHomeState();
}

class _StudentMobileHomeState extends State<StudentMobileHome> {
  List<dynamic> _sessions = [];
  bool _lowBandwidth = true; // مفعّل افتراضياً على الهاتف لتوفير البيانات في تعز
  String? _statusMessage;

  @override
  void initState() {
    super.initState();
    _fetchSchedule();
  }

  Future<void> _fetchSchedule() async {
    final res = await http.get(
      Uri.parse('${_MobileLoginScreenState.apiBase}/classrooms/my-schedule'),
      headers: {'Authorization': 'Bearer ${widget.token}'},
    );
    if (res.statusCode == 200) {
      setState(() => _sessions = jsonDecode(utf8.decode(res.bodyBytes)));
    }
  }

  Future<void> _joinSession(String sessionId) async {
    final res = await http.post(
      Uri.parse('${_MobileLoginScreenState.apiBase}/live-sessions/$sessionId/join?low_bandwidth=$_lowBandwidth'),
      headers: {'Authorization': 'Bearer ${widget.token}'},
    );
    final data = jsonDecode(utf8.decode(res.bodyBytes));
    setState(() => _statusMessage = data['message_ar']);
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        backgroundColor: const Color(0xFF0B2D5B),
        foregroundColor: Colors.white,
        title: Text('مرحباً، ${widget.fullName}', style: const TextStyle(fontSize: 15)),
      ),
      body: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          children: [
            SwitchListTile(
              title: const Text('وضع الإنترنت الضعيف (48 kbps صوت فقط)', style: TextStyle(fontWeight: FontWeight.bold)),
              subtitle: const Text('يوفر استهلاك البيانات ويمنع تقطيع البث في الريف وشبكات الجوال'),
              value: _lowBandwidth,
              activeColor: const Color(0xFF168578),
              onChanged: (v) => setState(() => _lowBandwidth = v),
            ),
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
                      subtitle: Text('${s['school_name_ar']} • ${s['lecturer_name_ar']}'),
                      trailing: ElevatedButton(
                        style: ElevatedButton.styleFrom(backgroundColor: const Color(0xFF168578), foregroundColor: Colors.white),
                        onPressed: () => _joinSession(s['session_id']),
                        child: const Text('دخول الحصة'),
                      ),
                    ),
                  );
                },
              ),
            ),
          ],
        ),
      ),
    );
  }
}
