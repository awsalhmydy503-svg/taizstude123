import 'package:flutter_test/flutter_test.dart';
import 'package:taiz_elearning_mobile/mobile_roles.dart';
import 'package:taiz_elearning_mobile/mobile_role_workspace.dart';

void main(){
 test('all ten account roles have role-specific workspace sections',(){
  expect(roleLabels.length,10);
  for(final role in roleLabels.keys){expect(roleSections(role),isNotEmpty,reason:role);}
  expect(roleSections('unknown'),isEmpty);
 });
 test('students and guardians never receive administrative report endpoints',(){
  for(final role in ['student','guardian']){
   final paths=roleSections(role).map((s)=>s.path);
   expect(paths, isNot(contains('/official-exams')));
   expect(paths, isNot(contains('/control-center/overview')));
   expect(paths, isNot(contains('/learning-reports/schools')));
   expect(paths, isNot(contains('/ops/dashboard')));
  }
 });
 test('each administrative role receives only authorized reporting sections',(){
  expect(roleSections('exam_committee').map((s)=>s.path),['/official-exams']);
  expect(roleSections('noc_soc_engineer').map((s)=>s.path),['/ops/dashboard','/support-tickets']);
  expect(roleSections('supervisor').map((s)=>s.path),isNot(contains('/enrollment-requests')));
 });
 test('production demo credentials route only to isolated API',(){
  expect(loginApiBase(productionApi,normalizeMobileUsername('٠٠٩٦٧٧٣٩٣٨٦٠٤٦')),isolatedDemoApi);
  expect(loginApiBase(productionApi,'demo.taiz'),isolatedDemoApi);
  expect(loginApiBase(productionApi,'teacher.normal'),productionApi);
  expect(approvedApiBase('https://taiz-edu-api.onrender.com/'),productionApi);
  expect(()=>approvedApiBase('http://example.org'),throwsFormatException);
 });
}
