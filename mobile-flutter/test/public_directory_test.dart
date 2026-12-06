import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:taiz_elearning_mobile/public_directory.dart';

void main() {
  testWidgets('shows active schools and filters by ministry code', (tester) async {
    final client = MockClient((request) async {
      final rows = request.url.path.endsWith('/districts') ? [
        {'id':'d', 'nameAr':'القاهرة'},
      ] : [
        {'nameAr':'مدرسة النور','districtId':'d','ministryCode':'AB12','status':'active'},
        {'nameAr':'مدرسة مغلقة','districtId':'d','ministryCode':'CD','status':'inactive'},
      ];
      return http.Response.bytes(utf8.encode(jsonEncode(rows)), 200);
    });
    await tester.pumpWidget(MaterialApp(home: PublicDirectory(apiBase:'https://example.test', client:client)));
    await tester.pumpAndSettle();
    expect(find.text('مدرسة النور'), findsOneWidget);
    expect(find.text('مدرسة مغلقة'), findsNothing);
    await tester.enterText(find.byType(TextField), 'ab12');
    await tester.pump();
    expect(find.text('مدرسة النور'), findsOneWidget);
    await tester.enterText(find.byType(TextField), 'CD');
    await tester.pump();
    expect(find.text('لا توجد مدارس مطابقة.'), findsOneWidget);
  });
}
