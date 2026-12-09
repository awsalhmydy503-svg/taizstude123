import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

class RecordAction {
 final String title,path;
 final Map<String,Object> fixed;
 final Map<String,String> fields;
 final Map<String,List<String>> choices;
 final Set<String> numeric;
 const RecordAction(this.title,this.path,{this.fixed=const {},this.fields=const {},this.choices=const {},this.numeric=const {}});
}
List<RecordAction> actionsForRecord(String role,String endpoint,Map<String,dynamic> row,String accountId){
 final id=row['id']?.toString()??'';
 if(!RegExp(r'^[0-9a-fA-F-]{36}$').hasMatch(id))return [];
 final status=row['status'];
 final revision=row['revision'];
 return [
  if(endpoint=='/support-tickets'&&['noc_soc_engineer','governorate_admin','central_ops'].contains(role)&&revision is int)
   for(final next in const <String,List<String>>{'open':['assigned','escalated'],'assigned':['escalated','resolved'],'escalated':['assigned','resolved'],'resolved':['assigned','closed']}[status]??[])
    RecordAction('تحديث البلاغ: '+next,'/support-tickets/$id/transition',fixed:{'status':next,'expectedRevision':revision},fields:{'notes':'ملاحظات الإجراء'}),
  if(endpoint=='/control-center/overview'&&role=='governorate_admin'&&status=='pending')
   RecordAction('اعتماد المدرسة','/control-center/schools/$id/approve'),
  if(endpoint=='/exams'&&status=='under_review'&&row['created_by']?.toString()!=accountId&&((role=='governorate_admin'&&row['exam_scope']=='central')||(role=='school_principal'&&row['exam_scope']=='school')))
   RecordAction('اعتماد الاختبار','/exams/$id/approve'),
  if(endpoint=='/inspection-followups'&&revision is int&&role=='school_principal'&&['pending','returned'].contains(row['state']))
   RecordAction('رفع إجراء المتابعة','/inspection-followups/$id/submit',fixed:{'expectedRevision':revision},fields:{'actionTaken':'الإجراء المتخذ','evidenceNotes':'الأدلة'}),
  if(endpoint=='/inspection-followups'&&revision is int&&role=='supervisor'&&row['state']=='submitted')
   RecordAction('مراجعة المتابعة','/inspection-followups/$id/review',fixed:{'expectedRevision':revision},fields:{'notes':'ملاحظات المراجعة'},choices:{'decision':['verified','returned']}),
  if(endpoint.startsWith('/homework/')&&endpoint.endsWith('/submissions')&&role=='lecturer')
   if(row['score']==null)
    RecordAction('تصحيح الواجب','$endpoint/$id/grade',fields:{'score':'الدرجة','feedback':'التغذية الراجعة'},numeric:{'score'})
   else if(row['grade_revision'] is int)
    RecordAction('مراجعة الدرجة','$endpoint/$id/revise',fixed:{'expectedRevision':row['grade_revision'] as int},fields:{'score':'الدرجة','feedback':'التغذية الراجعة','reason':'سبب التعديل'},numeric:{'score'}),
 ];
}

Future<bool> showRecordAction(BuildContext context,RecordAction action,String base,String token) async {
 final controllers={for(final key in action.fields.keys)key:TextEditingController()};
 final selected=<String,String>{};
 final payload=await showDialog<Map<String,Object>>(context:context,builder:(ctx)=>StatefulBuilder(builder:(ctx,update)=>AlertDialog(
  title:Text(action.title),content:SingleChildScrollView(child:Column(mainAxisSize:MainAxisSize.min,children:[
   const Text('سيُرسل هذا الإجراء إلى الخادم ضمن صلاحيات حسابك.'),
   for(final field in action.fields.entries) TextField(controller:controllers[field.key],decoration:InputDecoration(labelText:field.value),maxLength:1000,keyboardType:action.numeric.contains(field.key)?TextInputType.number:TextInputType.text),
   for(final field in action.choices.entries) DropdownButtonFormField<String>(decoration:InputDecoration(labelText:field.key),items:field.value.map((v)=>DropdownMenuItem(value:v,child:Text(v=='verified'?'اعتماد':'إعادة للاستكمال'))).toList(),onChanged:(v)=>update(()=>selected[field.key]=v??'')),
  ])),actions:[TextButton(onPressed:()=>Navigator.pop(ctx),child:const Text('إلغاء')),FilledButton(onPressed:(){
   final data=<String,Object>{...action.fixed};
   for(final e in controllers.entries){final val=e.value.text.trim();if(val.isEmpty)return;
    if(action.numeric.contains(e.key)){final n=int.tryParse(val);if(n==null||n<0||n>100)return;data[e.key]=n;}else{data[e.key]=val;}}
   for(final e in action.choices.entries){if(!e.value.contains(selected[e.key]))return;data[e.key]=selected[e.key]!;}
   Navigator.pop(ctx,data);
  },child:const Text('تأكيد'))]))));
 for(final c in controllers.values)c.dispose();
 if(payload==null||!context.mounted)return false;
 final client=http.Client();
 try{
  final req=http.Request('POST',Uri.parse(base+action.path))..followRedirects=false..headers.addAll({'Authorization':'Bearer '+token,'Content-Type':'application/json'})..body=jsonEncode(payload);
  final res=await client.send(req).then(http.Response.fromStream).timeout(const Duration(seconds:25));
  final ok=res.statusCode>=200&&res.statusCode<300;
  String? msg;
  try{final body=jsonDecode(utf8.decode(res.bodyBytes));if(body is Map&&body['message_ar'] is String)msg=body['message_ar'];}catch(_){}
  if(context.mounted)ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:Text(msg??(ok?'تم تنفيذ الإجراء':'لم يؤكد الخادم تنفيذ الإجراء'))));
  return ok;
 }catch(_){if(context.mounted)ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content:Text('تعذر تأكيد التنفيذ؛ حدّث السجلات قبل إعادة الطلب.')));return false;}
 finally{client.close();}
}
