import 'dart:io';
import 'package:flutter_test/flutter_test.dart';
import 'package:taiz_elearning_mobile/homework_draft_store.dart';
void main(){
 test('draft snapshot is encrypted and scoped, and reconciled with server list',() async{
  final dir=await Directory.systemTemp.createTemp('homework-test');
  try{
   final key=await HomeworkDraftStore.cipher.newSecretKey();
   final file=File('${dir.path}/draft.vault');
   final store=HomeworkDraftStore(file,key,'student-a');
   await store.save({'one':'إجابة الطالب','two':'مسودة'});
   expect(await store.restore({'one'}),{'one':'إجابة الطالب'});
   await expectLater(HomeworkDraftStore(file,key,'student-b').restore({'one'}),throwsA(anything));
   final damaged=await file.readAsBytes();damaged[15]^=1;await file.writeAsBytes(damaged);
   await expectLater(store.restore({'one'}),throwsA(anything));
   await store.clear();expect(await file.exists(),isFalse);
  }finally{await dir.delete(recursive:true);}
 });
 test('oversized draft is rejected',(){
  expect(()=>HomeworkDraftStore.validate({'one':List.filled(8001,'a').join()}),throwsFormatException);
 });
}
