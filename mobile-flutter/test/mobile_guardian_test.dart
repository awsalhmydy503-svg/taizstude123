import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:taiz_elearning_mobile/mobile_guardian.dart';

void main() {
  test('guardian relationship and number validation', () {
    expect(validGuardianLink(' 123 ', 'father'), isTrue);
    expect(validGuardianLink('  ', 'mother'), isFalse);
    expect(validGuardianLink('123', 'unknown'), isFalse);
    expect(validGuardianLink(List.filled(51,'x').join(), 'legal_guardian'), isFalse);
  });

  testWidgets('guardian sees only the selected child and sends a link request', (tester) async {
    final calls = <http.Request>[];
    final client = MockClient((request) async {
      calls.add(request);
      expect(request.headers['authorization'], 'Bearer synthetic-token');
      if(request.method=='POST') {
        expect(request.url.path,'/api/v1/guardians/links');
        expect(jsonDecode(request.body),{'studentNumber':'S-42','relationshipType':'father'});
        return http.Response(jsonEncode({'message_ar':'Link submitted'}),200);
      }
      expect(request.url.path,'/api/v1/guardians/my-children');
      return http.Response(jsonEncode([
        {'student_id':'a','full_name_ar':'Child A','attended_lessons_count':3,
          'published_grades':[{'exam_title_ar':'Exam A','final_score':8,'total_marks':10}]},
        {'student_id':'b','full_name_ar':'Child B','attended_lessons_count':4,
          'published_grades':[{'exam_title_ar':'Exam B','final_score':9,'total_marks':10}]}
      ]),200);
    });
    addTearDown(client.close);
    await tester.pumpWidget(MaterialApp(home:Scaffold(body:MobileGuardian(
      apiBase:'https://example.invalid/api/v1',token:'synthetic-token',client:client))));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Child A'));
    await tester.pumpAndSettle();
    expect(find.text('Exam A'),findsOneWidget);
    expect(find.text('Exam B'),findsNothing);
    await tester.tap(find.text('Child B'));
    await tester.pumpAndSettle();
    expect(find.text('Exam A'),findsNothing);
    expect(find.text('Exam B'),findsOneWidget);
    await tester.scrollUntilVisible(find.byType(TextField), 250, scrollable: find.byType(Scrollable).first);
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField),'S-42');
    await tester.pumpAndSettle();
    final submit=find.text('إرسال طلب التحقق للمدرسة');
    await tester.scrollUntilVisible(submit, 200, scrollable: find.byType(Scrollable).first);
    await tester.pumpAndSettle();
    await tester.tap(submit);
    await tester.pumpAndSettle();
    expect(calls.where((r)=>r.method=='POST').length,1);
    await tester.scrollUntilVisible(find.text('Link submitted'), -250, scrollable: find.byType(Scrollable).first);
    expect(find.text('Link submitted'),findsOneWidget);
  });
}
