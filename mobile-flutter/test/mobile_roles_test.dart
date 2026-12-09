import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:taiz_elearning_mobile/main.dart';
import 'package:taiz_elearning_mobile/mobile_roles.dart';
import 'package:taiz_elearning_mobile/native_actions.dart';

void main() {
  test('normalize phone login and isolate the demo account', () {
    expect(normalizeTaizLogin('٠٠٩٦٧٧٣٩٣٨٦٠٤٦'), '739386046');
    expect(normalizeTaizLogin('+967739386046'), '739386046');
    expect(normalizeTaizLogin('۱۲۳۴۵۶'), '123456');
    expect(taizLoginApi(taizProductionApi, '739386046'), taizPreviewApi);
    expect(taizLoginApi(taizProductionApi, 'demo.taiz'), taizPreviewApi);
    expect(taizLoginApi(taizProductionApi, 'teacher.normal'), taizProductionApi);
    expect(taizLoginApi('https://taiz-edu-api.onrender.com/', 'teacher.normal'), taizProductionApi);
  });

  test('Known non-student roles have only fixed scoped read routes', () {
    expect(mobileRoles.keys.toSet(), {
      'lecturer','school_principal','guardian','supervisor','governorate_admin',
      'central_ops','district_director','exam_committee','noc_soc_engineer',
    });
    for (final role in mobileRoles.values) {
      expect(role.sections, isNotEmpty);
      for (final section in role.sections) {
        expect(section.endpoint, startsWith('/'));
        expect(section.endpoint, isNot(contains('://')));
        expect(section.titleKeys, isNotEmpty);
      }
    }
    expect(mobileRoles['guardian']!.sections.map((s)=>s.endpoint),
      ['/guardians/my-children','/learning-alerts']);
    expect(mobileRoles['exam_committee']!.sections.map((s)=>s.endpoint),
      ['/exams']);
    expect(mobileRoles.containsKey('unknown'), isFalse);
  });

  test('student and staff native services cover core presentation routes', () {
    expect(studentAdditionalSections.map((s)=>s.endpoint), containsAll(['/exams','/results','/study-guide','/users/me/education-card','/lesson-videos']));
    expect(mobileRoles['school_principal']!.sections.map((s)=>s.endpoint), containsAll(['/schools/me/management','/school-platforms/me','/guardians/school-links']));
    expect(nativeActionsFor('noc_soc_engineer').single.path, '/support-tickets');
    expect(nativeActionsFor('student'), isEmpty);
  });

  for (final entry in mobileRoles.entries) {
    testWidgets('Arabic dashboard renders for ${entry.key}', (tester) async {
      tester.view.physicalSize = const Size(360, 800);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      await tester.pumpWidget(MaterialApp(
        locale: const Locale('ar','YE'),
        supportedLocales: const [Locale('ar','YE')],
        localizationsDelegates: GlobalMaterialLocalizations.delegates,
        theme: TaizMobileDesign.theme(),
        home: RoleMobileHome(role: entry.key, fullName: 'حساب اختبار',
          token: 'synthetic-only', apiBase: 'https://example.invalid/api/v1',
          onLogout: () {}),
      ));
      await tester.pumpAndSettle();
      expect(find.text(entry.value.title), findsOneWidget);
      expect(find.text('مرحباً، حساب اختبار'), findsOneWidget);
      expect(find.byType(NavigationBar), findsOneWidget);
      for (final section in entry.value.sections) {
        final item = find.text(section.title);
        await tester.scrollUntilVisible(item, 180, scrollable: find.byType(Scrollable).first);
        expect(item, findsOneWidget);
      }
      expect(tester.takeException(), isNull);
    });
  }
}
