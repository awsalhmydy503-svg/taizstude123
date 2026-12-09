import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

class NativeLookup {
  final String endpoint, titleKey, valueKey;
  final String? collection;
  const NativeLookup(this.endpoint,this.titleKey,{this.valueKey='id',this.collection});
}
class NativeAction {
  final String title, path;
  final List<String> labels;
  final Map<String,List<String>> options;
  final List<String> keys;
  final Map<String,NativeLookup> lookups;
  final Set<String> integers;
  const NativeAction(this.title,this.path,this.keys,this.labels,{this.options=const {},this.lookups=const {},this.integers=const {} });
}
const _ticket = NativeAction('فتح بلاغ دعم فني','/support-tickets',['category','priority','subjectAr'],['الفئة','الأولوية','عنوان البلاغ'],options:{'category':['school_network','streaming_quality','exam_session','account_access','other'],'priority':['P1','P2','P3','P4']});
const _school = NativeAction('إنشاء مدرسة','/schools',['districtId','ministryCode','nameAr','schoolType','educationStage'],['المديرية','رمز المدرسة','اسم المدرسة','نوع المدرسة','المرحلة'],lookups:{'districtId':NativeLookup('/control-center/overview','name_ar',collection:'districts')},options:{'schoolType':['public','private','model'],'educationStage':['basic','secondary','combined']});
const _section = NativeAction('إنشاء شعبة دراسية','/schools/me/sections',['gradeCode','sectionName'],['الصف','اسم الشعبة'],lookups:{'gradeCode':NativeLookup('/schools/me/management','name_ar',collection:'grades',valueKey:'code')});
const _course = NativeAction('إنشاء مقرر','/schools/me/management/courses',['sectionId','subjectId'],['الشعبة','المادة'],lookups:{'sectionId':NativeLookup('/schools/me/management','section_name',collection:'sections'),'subjectId':NativeLookup('/schools/me/management','name_ar',collection:'subjects')});
const _assignment = NativeAction('إسناد مقرر للمعلم','/schools/me/management/assignments',['courseId','teacherId'],['المقرر','المعلم'],lookups:{'courseId':NativeLookup('/schools/me/management','title_ar',collection:'courses'),'teacherId':NativeLookup('/schools/me/management','full_name_ar',collection:'teachers')});
const _homework = NativeAction('إنشاء واجب','/homework',['courseId','title','instructions','maxScore','dueAt'],['المقرر','عنوان الواجب','التعليمات','الدرجة (1–100)','مدة التسليم بالأيام (1–180)'],lookups:{'courseId':NativeLookup('/homework/courses','title_ar')},integers:{'maxScore','dueAt'});
List<NativeAction> nativeActionsFor(String role) => [
  if (['governorate_admin','central_ops','district_director'].contains(role)) _school,
  if (role=='school_principal') ...[_section,_course,_assignment],
  if (role=='lecturer') _homework,
  if (['noc_soc_engineer','school_principal','governorate_admin','central_ops'].contains(role)) _ticket,
];

class NativeActionPage extends StatefulWidget {
  final NativeAction action;
  final String apiBase,token;
  const NativeActionPage({super.key,required this.action,required this.apiBase,required this.token});
  @override
  State<NativeActionPage> createState()=>_NativeActionPageState();
}
class _NativeActionPageState extends State<NativeActionPage>{
  final _form=GlobalKey<FormState>();
  final _client=http.Client();
  final _values=<String,String>{};
  bool _busy=false, _loading=false;
  String? _message;
  final _choices=<String,List<Map<String,dynamic>>>{};
  @override
  void initState(){super.initState();if(widget.action.lookups.isNotEmpty)_load();}
  Future<void> _load() async {
    setState((){_loading=true;_message=null;});
    try{
      for(final entry in widget.action.lookups.entries){
        final spec=entry.value;
        final request=http.Request('GET',Uri.parse(widget.apiBase+spec.endpoint))..followRedirects=false..headers['Authorization']='Bearer '+widget.token;
        final result=await _client.send(request).then(http.Response.fromStream).timeout(const Duration(seconds:25));
        if(result.statusCode!=200)throw const FormatException('Lookup unavailable');
        final data=jsonDecode(utf8.decode(result.bodyBytes));
        final rows=spec.collection==null?data:(data is Map?data[spec.collection]:null);
        if(rows is! List)throw const FormatException('Invalid lookup');
        _choices[entry.key]=rows.whereType<Map>().map((r)=>Map<String,dynamic>.from(r)).where((r)=>r[spec.valueKey]!=null&&(entry.key!='teacherId'||r['eligible_for_assignment']==true)).toList();
      }
    }catch(_){if(mounted)setState(()=>_message='تعذر تحميل الخيارات المعتمدة. أعد المحاولة.');}
    finally{if(mounted)setState(()=>_loading=false);}
  }
  @override
  void dispose(){_client.close();super.dispose();}
  Future<void> _save() async {
    if(_busy || !(_form.currentState?.validate()??false))return;
    _form.currentState!.save();
    setState((){_busy=true;_message=null;});
    try{
      final request=http.Request('POST',Uri.parse(widget.apiBase+widget.action.path))
        ..followRedirects=false
        ..headers.addAll({'Authorization':'Bearer '+widget.token,'Content-Type':'application/json'})
        ..body=jsonEncode({for(final e in _values.entries)e.key:
          e.key=='dueAt'?DateTime.now().toUtc().add(Duration(days:int.parse(e.value))).toIso8601String():
          widget.action.integers.contains(e.key)?int.parse(e.value):e.value});
      final result=await _client.send(request).then(http.Response.fromStream).timeout(const Duration(seconds:25));
      if(!mounted)return;
      String? message;
      try{final data=jsonDecode(utf8.decode(result.bodyBytes)); if(data is Map && data['message_ar'] is String)message=data['message_ar'] as String;}catch(_){}
      setState(()=>_message=message??(result.statusCode>=200&&result.statusCode<300?'تم حفظ الطلب':'لم يتم تأكيد الحفظ — تحقق من الصلاحية والاتصال'));
    }catch(_){if(mounted)setState(()=>_message='تعذر تأكيد الحفظ. راجع قائمة السجلات قبل إعادة الإرسال.');}
    finally{if(mounted)setState(()=>_busy=false);}
  }
  static const labels={'public':'حكومية','private':'أهلية','model':'نموذجية','basic':'أساسي','secondary':'ثانوي','combined':'أساسي وثانوي','school_network':'شبكة المدرسة','streaming_quality':'جودة البث','exam_session':'جلسة اختبار','account_access':'دخول الحساب','other':'أخرى'};
  @override
  Widget build(BuildContext context)=>Scaffold(
    appBar:AppBar(title:Text(widget.action.title)),
    body:Form(key:_form,child:ListView(padding:const EdgeInsets.all(16),children:[
      if(widget.apiBase=='https://taiz-education-v2-api-preview.onrender.com/api/v1')const Text('بيانات عرض تجريبية فقط.'),
      if(_loading)const LinearProgressIndicator(),
      if(widget.action.lookups.isNotEmpty&&!_loading&&_choices.length!=widget.action.lookups.length)TextButton(onPressed:_load,child:const Text('إعادة تحميل الخيارات')),
      for(int i=0;i<widget.action.keys.length;i++) Padding(padding:const EdgeInsets.only(bottom:12),child:
        widget.action.lookups.containsKey(widget.action.keys[i])?
          DropdownButtonFormField<String>(
            decoration:InputDecoration(labelText:widget.action.labels[i]),
            isExpanded:true,
            items:(_choices[widget.action.keys[i]]??[]).map((r){
              final spec=widget.action.lookups[widget.action.keys[i]]!;
              return DropdownMenuItem<String>(value:r[spec.valueKey].toString(),child:Text((r[spec.titleKey]??'سجل').toString(),overflow:TextOverflow.ellipsis));}).toList(),
            onChanged:_busy||_loading?null:(_){},
            validator:(v)=>v==null?'اختر قيمة':null,onSaved:(v)=>_values[widget.action.keys[i]]=v!):
        widget.action.options.containsKey(widget.action.keys[i])?
          DropdownButtonFormField<String>(
            decoration:InputDecoration(labelText:widget.action.labels[i]),
            items:widget.action.options[widget.action.keys[i]]!.map((v)=>DropdownMenuItem(value:v,child:Text(labels[v]??v))).toList(),
            onChanged:_busy?null:(_){},
            validator:(v)=>v==null?'اختر قيمة':null,
            onSaved:(v)=>_values[widget.action.keys[i]]=v!):
          TextFormField(decoration:InputDecoration(labelText:widget.action.labels[i]),enabled:!_busy,maxLength:250,
            keyboardType:widget.action.integers.contains(widget.action.keys[i])?TextInputType.number:TextInputType.text,
            validator:(v){if(v==null||v.trim().isEmpty)return 'هذا الحقل مطلوب';final key=widget.action.keys[i];if(widget.action.integers.contains(key)){final n=int.tryParse(v.trim());if(n==null||n<1||n>(key=='dueAt'?180:100))return 'أدخل رقماً ضمن النطاق';}return null;},onSaved:(v)=>_values[widget.action.keys[i]]=v!.trim())),
      FilledButton(onPressed:_busy||_loading?null:_save,child:Text(_busy?'جارٍ الحفظ…':'إرسال')),
      if(_message!=null)Padding(padding:const EdgeInsets.all(12),child:Text(_message!)),
    ])));
}
