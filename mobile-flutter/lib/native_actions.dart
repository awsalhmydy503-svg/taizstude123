import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

class NativeAction {
  final String title, path;
  final List<String> labels;
  final Map<String,List<String>> options;
  final List<String> keys;
  const NativeAction(this.title,this.path,this.keys,this.labels,{this.options=const {}});
}
const _ticket = NativeAction('فتح بلاغ دعم فني','/support-tickets',['category','priority','subjectAr'],['الفئة','الأولوية','عنوان البلاغ'],options:{'category':['school_network','streaming_quality','exam_session','account_access','other'],'priority':['P1','P2','P3','P4']});
List<NativeAction> nativeActionsFor(String role) => [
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
  bool _busy=false;
  String? _message;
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
        ..body=jsonEncode(_values);
      final result=await _client.send(request).then(http.Response.fromStream).timeout(const Duration(seconds:25));
      if(!mounted)return;
      String? message;
      try{final data=jsonDecode(utf8.decode(result.bodyBytes)); if(data is Map && data['message_ar'] is String)message=data['message_ar'] as String;}catch(_){}
      setState(()=>_message=message??(result.statusCode>=200&&result.statusCode<300?'تم حفظ الطلب':'لم يتم تأكيد الحفظ — تحقق من الصلاحية والاتصال'));
    }catch(_){if(mounted)setState(()=>_message='تعذر تأكيد الحفظ. راجع قائمة السجلات قبل إعادة الإرسال.');}
    finally{if(mounted)setState(()=>_busy=false);}
  }
  static const labels={'school_network':'شبكة المدرسة','streaming_quality':'جودة البث','exam_session':'جلسة اختبار','account_access':'دخول الحساب','other':'أخرى'};
  @override
  Widget build(BuildContext context)=>Scaffold(
    appBar:AppBar(title:Text(widget.action.title)),
    body:Form(key:_form,child:ListView(padding:const EdgeInsets.all(16),children:[
      if(widget.apiBase=='https://taiz-education-v2-api-preview.onrender.com/api/v1')const Text('بيانات عرض تجريبية فقط.'),
      for(int i=0;i<widget.action.keys.length;i++) Padding(padding:const EdgeInsets.only(bottom:12),child:
        widget.action.options.containsKey(widget.action.keys[i])?
          DropdownButtonFormField<String>(
            decoration:InputDecoration(labelText:widget.action.labels[i]),
            items:widget.action.options[widget.action.keys[i]]!.map((v)=>DropdownMenuItem(value:v,child:Text(labels[v]??v))).toList(),
            onChanged:_busy?null:(_){},
            validator:(v)=>v==null?'اختر قيمة':null,
            onSaved:(v)=>_values[widget.action.keys[i]]=v!):
          TextFormField(decoration:InputDecoration(labelText:widget.action.labels[i]),enabled:!_busy,maxLength:250,
            validator:(v)=>v==null||v.trim().isEmpty?'هذا الحقل مطلوب':null,onSaved:(v)=>_values[widget.action.keys[i]]=v!.trim())),
      FilledButton(onPressed:_busy?null:_save,child:Text(_busy?'جارٍ الحفظ…':'إرسال')),
      if(_message!=null)Padding(padding:const EdgeInsets.all(12),child:Text(_message!)),
    ])));
}
