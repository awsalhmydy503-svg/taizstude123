import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:taiz_elearning_mobile/mobile_practice.dart';

void main() {
  testWidgets('uncertain submission retrieves saved result without duplicate POST', (tester) async {
    tester.view.physicalSize = const Size(900, 1400);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    var posts = 0;
    var resultReads = 0;
    final quiz = {'id':'q1','title':'تدريب الرياضيات','course_title':'رياضيات','total':1,'score':null};
    final question = {'id':'item1','prompt':'كم حاصل الجمع؟','options':['اثنان','ثلاثة']};
    http.Response jsonResponse(Object value) => http.Response.bytes(utf8.encode(jsonEncode(value)), 200, headers: {'content-type':'application/json; charset=utf-8'});
    final client = MockClient((request) async {
      expect(request.headers.entries.singleWhere((entry)=>entry.key.toLowerCase()=='authorization').value, 'Bearer synthetic-only');
      final path = request.url.path;
      if(path.endsWith('/submit')) {
        posts++;
        expect(jsonDecode(request.body), {'answers':{'item1':0}});
        return http.Response('temporarily unavailable', 503);
      }
      if(path.endsWith('/result')) {
        resultReads++;
        return jsonResponse({'score':1,'total':1,'review':[]});
      }
      if(path.endsWith('/quizzes/q1')) {
        return jsonResponse([question]);
      }
      return jsonResponse([quiz]);
    });
    await tester.pumpWidget(MaterialApp(home:Scaffold(body:MobilePractice(
      apiBase:'https://example.invalid/api/v1',token:'synthetic-only',client:client))));
    await tester.pumpAndSettle();
    expect(find.text('تدريب الرياضيات'), findsOneWidget);
    await tester.tap(find.text('تدريب الرياضيات'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('اثنان'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('تسليم وتصحيح التدريب'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('تسليم'));
    await tester.pumpAndSettle();
    expect(posts,1);
    final submitButton = tester.widget<FilledButton>(find.widgetWithText(FilledButton,'تسليم وتصحيح التدريب'));
    expect(submitButton.onPressed,isNull);
    await tester.tap(find.text('استرجاع النتيجة المحفوظة'));
    await tester.pumpAndSettle();
    expect(resultReads,1);
    expect(posts,1);
    expect(find.text('نتيجتك: 1 / 1'),findsOneWidget);
    expect(tester.takeException(),isNull);
  });
}
