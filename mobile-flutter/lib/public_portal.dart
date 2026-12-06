import 'package:flutter/material.dart';
import 'mobile_roles.dart';
import 'public_directory.dart';

class PublicPortal extends StatelessWidget {
  final VoidCallback onLogin;
  const PublicPortal({super.key, required this.onLogin});

  @override
  Widget build(BuildContext context) {
    const api = String.fromEnvironment('TAIZ_PUBLIC_DIRECTORY_BASE',
      defaultValue: String.fromEnvironment('TAIZ_API_BASE'));
    final server = Uri.tryParse(api);
    final connected = server != null && server.scheme == 'https' && server.host.isNotEmpty &&
      server.userInfo.isEmpty && !server.hasQuery && !server.hasFragment;
    final theme = Theme.of(context);
    final roles = [
      const MobileRole('الطالب', Icons.school_outlined, []),
      ...mobileRoles.values,
    ];
    return Scaffold(
      appBar: AppBar(title: const Text('مكتب التربية والتعليم بمحافظة تعز')),
      body: SafeArea(child: Center(child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 620),
        child: ListView(padding: const EdgeInsets.all(20), children: [
          DecoratedBox(
            decoration: BoxDecoration(
              gradient: const LinearGradient(begin: Alignment.topRight, end: Alignment.bottomLeft, colors: [Color(0xFF0C2542), Color(0xFF204969)]),
              border: Border.all(color: const Color(0xFFB88B39)),
              borderRadius: BorderRadius.circular(20)),
            child: Padding(padding: const EdgeInsets.all(24), child: Column(
              crossAxisAlignment: CrossAxisAlignment.start, children: [
                Center(child: Container(width: 124, height: 124, padding: const EdgeInsets.all(12),
                  decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: const Color(0xFFD5B472))),
                  child: Container(padding: const EdgeInsets.all(14), decoration: BoxDecoration(shape: BoxShape.circle,
                    color: const Color(0xFF153957), border: Border.all(color: const Color(0xFFB88B39))),
                    child: Image.asset('assets/images/taiz-mark.png', fit: BoxFit.contain, excludeFromSemantics: true)))),
                const SizedBox(height: 16),
                const Text('مكتب التربية والتعليم • محافظة تعز', style: TextStyle(color: Color(0xFFF1D692), fontWeight: FontWeight.w700)),
                const SizedBox(height: 8),
                Text('رؤية تعز للتعليم عن بُعد', style: theme.textTheme.headlineSmall?.copyWith(color: Colors.white)),
                const SizedBox(height: 8),
                const Text('منصة المدارس الرقمية للتعليم الأساسي والثانوي في محافظة تعز.',
                  style: TextStyle(color: Color(0xFFF1E4CA), height: 1.7)),
              ],
            )),
          ),
          const SizedBox(height: 16),
          FilledButton.icon(style: FilledButton.styleFrom(backgroundColor: const Color(0xFFF1D692), foregroundColor: const Color(0xFF0C2542)), onPressed: onLogin, icon: const Icon(Icons.login_rounded),
            label: const Text('الدخول إلى حسابي')),
          if (connected)
            OutlinedButton.icon(onPressed: () => Navigator.push(context, MaterialPageRoute<void>(
              builder: (_) => const PublicDirectory(apiBase: api))),
              icon: const Icon(Icons.search_rounded), label: const Text('ابحث عن مدرستك')),
          const SizedBox(height: 24),
          Text('دليل البوابات', style: theme.textTheme.titleLarge),
          const SizedBox(height: 4),
          const Text('اختر صفتك للاطلاع على الخدمات المتاحة بعد تسجيل الدخول.'),
          const SizedBox(height: 12),
          for (final role in roles)
            Card(margin: const EdgeInsets.only(bottom: 8), child: ExpansionTile(
              leading: Container(padding: const EdgeInsets.all(9), decoration: BoxDecoration(color: const Color(0xFFFBF8F0), borderRadius: BorderRadius.circular(10), border: Border.all(color: const Color(0xFFE5D5B3))), child: Icon(role.icon, color: const Color(0xFF153957))),
              title: Text(role.title, style: theme.textTheme.titleMedium),
              expandedCrossAxisAlignment: CrossAxisAlignment.start,
              childrenPadding: const EdgeInsetsDirectional.fromSTEB(16, 0, 16, 16),
              children: [Align(alignment: AlignmentDirectional.centerStart,
                child: Text(role.sections.isEmpty ? 'جدول الحصص، المكتبة المدرسية والواجبات'
                  : role.sections.map((section) => section.title).join('، ')))],
            )),
        ]),
      ))),
    );
  }
}
