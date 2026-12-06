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
            decoration: BoxDecoration(color: const Color(0xFF102E4A),
              borderRadius: BorderRadius.circular(22)),
            child: Padding(padding: const EdgeInsets.all(24), child: Column(
              crossAxisAlignment: CrossAxisAlignment.start, children: [
                Image.asset('assets/images/taiz-mark.png', height: 72, excludeFromSemantics: true),
                const SizedBox(height: 16),
                Text('رؤية تعز للتعليم عن بُعد', style: theme.textTheme.headlineSmall?.copyWith(color: Colors.white)),
                const SizedBox(height: 8),
                const Text('منصة المدارس الرقمية للتعليم الأساسي والثانوي في محافظة تعز.',
                  style: TextStyle(color: Color(0xFFF1E4CA), height: 1.7)),
              ],
            )),
          ),
          const SizedBox(height: 16),
          FilledButton.icon(onPressed: onLogin, icon: const Icon(Icons.login_rounded),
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
              leading: Icon(role.icon),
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
