import 'package:flutter_test/flutter_test.dart';
import 'package:taiz_elearning_mobile/mobile_live.dart';

void main(){
 test('teacher and student share exactly the same stream identity',(){
   final teacher=classroomMediaUri('ROOM-123',teacher:true);
   final student=classroomMediaUri('ROOM-123',teacher:false);
   expect(teacher.queryParameters['room'],student.queryParameters['room']);
   expect(teacher.queryParameters['push'],student.queryParameters['view']);
   expect(student.queryParameters.containsKey('push'),false);
   expect(teacher.queryParameters.containsKey('view'),false);
   expect(teacher.queryParameters['facing'],'rear');
 });
 test('low bandwidth controls match existing web studio',(){
   expect(classroomMediaUri('ROOM-123',teacher:false,lowBandwidth:true).queryParameters['novideo'],'1');
   expect(classroomMediaUri('ROOM-123',teacher:true,lowBandwidth:true).queryParameters['outboundvideobitrate'],'350');
 });
 test('navigation blocks unsafe or unrelated origins',(){
   expect(trustedMediaUri(Uri.parse('https://vdo.ninja/?view=test')),true);
   for(final raw in ['http://vdo.ninja/','https://vdo.ninja.example.org/','https://user@vdo.ninja/','https://vdo.ninja:444/','javascript:alert(1)']){
    expect(trustedMediaUri(Uri.parse(raw)),false);
   }
   expect(()=>classroomMediaUri('',teacher:false),throwsFormatException);
 });
}
