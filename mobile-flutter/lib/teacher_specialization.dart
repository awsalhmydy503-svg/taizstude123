import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

class TeacherSpecialization extends StatefulWidget {
 final String apiBase,token;
 const TeacherSpecialization({super.key,required this.apiBase,required this.token});
 @override State<TeacherSpecialization> createState()=>_TeacherSpecializationState();
}
class _TeacherSpecializationState extends State<TeacherSpecialization>{
 final _client=http.Client();
 List<Map<String,dynamic>> _grades=[],_subjects=[];
 final _selected=<String,Set<String>>{};
 final _all=<String>{};
 bool _busy=true,_loaded=false;
 String? _message;
 @override void initState(){super.initState();_load();}
 @override void dispose(){_client.close();super.dispose();}
 Future<Map<String,dynamic>> _request(String method,[Map<String,Object>? body])async{
  final req=http.Request(method,Uri.parse('${widget.apiBase}/teacher-specializations/me'))..followRedirects=false..headers.addAll({'Authorization':'Bearer '+widget.token,'Content-Type':'application/json'});
  if(body!=null)req.body=jsonEncode(body);
  final res=await _client.send(req).then(http.Response.fromStream).timeout(const Duration(seconds:25));
  if(res.statusCode!=200)throw const FormatException('لم يؤكد الخادم الطلب');
  final data=jsonDecode(utf8.decode(res.bodyBytes));
  if(data is! Map<String,dynamic>)throw const FormatException('استجابة غير صالحة');
  return data;
 }
 Future<void> _load()async{
  setState(()=>{_busy=true,_message=null});
  try{
   final data=await _request('GET');
   if(!mounted)return;
   _grades=(data['grades'] as List).cast<Map<String,dynamic>>();
   _subjects=(data['subjects'] as List).cast<Map<String,dynamic>>();
   _selected.clear();_all.clear();
   for(final c in (data['choices'] as List).cast<Map<String,dynamic>>()){
    final g=c['grade_id'].toString();
    if(c['all_subjects']==true)_all.add(g);
    else if(c['subject_id']!=null)(_selected[g]??=<String>{}).add(c['subject_id'].toString());
   }
   setState(()=>_loaded=true);
  }catch(_){if(mounted)setState(()=>_message='تعذر تحميل المقررات المعتمدة. أعد المحاولة.');}
  finally{if(mounted)setState(()=>_busy=false);}
 }
 Future<void> _save()async{
  if(_busy)return;
  final choices=<Map<String,Object>>[];
  for(final g in _grades){
   final id=g['id'].toString(),all=_all.contains(id),subjects=_selected[id]??{};
   if(all||subjects.isNotEmpty)choices.add({'gradeId':id,'allSubjects':all,'subjectIds':all?<String>[]:subjects.toList()});
  }
  if(choices.isEmpty){setState(()=>_message='اختر صفاً ومقرراً واحداً على الأقل');return;}
  setState(()=>{_busy=true,_message=null});
  try{final data=await _request('POST',{'choices':choices});if(!mounted)return;if(data['saved']!=true)throw const FormatException('لم يؤكد الحفظ');setState(()=>_message='تم حفظ الاختيارات. إدارة المدرسة تعتمد الإسناد الفعلي.');}
  catch(_){if(mounted)setState(()=>_message='لم يؤكد الخادم حفظ الاختيارات');}
  finally{if(mounted)setState(()=>_busy=false);}
 }
 String stage(String s)=>s=='primary'?'الأساسية (1–6)':s=='middle'?'الإعدادية (7–9)':'الثانوية';
 @override Widget build(BuildContext context)=>Scaffold(appBar:AppBar(title:const Text('اختيار التخصص والمقررات')),body:ListView(padding:const EdgeInsets.all(16),children:[
  const Text('اختر الصفوف والمواد التي تستطيع تدريسها. لا يتيح هذا الطلب دخول شعب غير مسندة إليك.'),
  if(_busy)const LinearProgressIndicator(),
  if(_message!=null)Padding(padding:const EdgeInsets.all(8),child:Text(_message!)),
  if(!_loaded&&!_busy)OutlinedButton(onPressed:_load,child:const Text('إعادة التحميل')),
  for(final g in _grades)Card(child:ExpansionTile(title:Text(g['name_ar'].toString()),subtitle:Text(stage(g['stage'].toString())),children:[
   if(g['allows_all']==true)CheckboxListTile(title:const Text('الجميع — جميع المقررات'),value:_all.contains(g['id'].toString()),onChanged:_busy?null:(v)=>setState((){final id=g['id'].toString();if(v==true){_all.add(id);_selected.remove(id);}else{_all.remove(id);}})),
   for(final s in _subjects.where((s)=>s['grade_id']==g['id']))CheckboxListTile(title:Text(s['name_ar'].toString()),value:_all.contains(g['id'].toString())||(_selected[g['id'].toString()]?.contains(s['id'].toString())??false),onChanged:_busy||_all.contains(g['id'].toString())?null:(v)=>setState((){final values=_selected.putIfAbsent(g['id'].toString(),()=> <String>{});if(v==true)values.add(s['id'].toString());else values.remove(s['id'].toString());})),
  ])),
  if(_loaded)FilledButton(onPressed:_busy?null:_save,child:const Text('حفظ التخصصات')),
 ]));
}
