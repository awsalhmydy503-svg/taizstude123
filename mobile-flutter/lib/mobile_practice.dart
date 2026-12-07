import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

class MobilePractice extends StatefulWidget {
 final String apiBase,token;
 final http.Client? client;
 const MobilePractice({super.key,required this.apiBase,required this.token,this.client});
 @override State<MobilePractice> createState()=>_MobilePracticeState();
}
class _MobilePracticeState extends State<MobilePractice>{
 late final client=widget.client??http.Client();
 List<Map<String,dynamic>> quizzes=[],questions=[];
 Map<String,int> answers={};
 Map<String,dynamic>? result;
 String? active,error;
 String filter='all';
 bool busy=false,loaded=false,submitted=false,submissionUncertain=false;
 @override void initState(){super.initState();refresh();}
 Map<String,String> get headers=>{'Authorization':'Bearer ${widget.token}','Content-Type':'application/json'};
 @override void dispose(){client.close();answers.clear();super.dispose();}
 Future<dynamic> request(String path,{Map<String,dynamic>? body}) async{
  final uri=Uri.parse('${widget.apiBase}/practice/$path');
  final req=http.Request(body==null?'GET':'POST',uri)..followRedirects=false..headers.addAll(headers);
  if(body!=null)req.body=jsonEncode(body);
  final r=await client.send(req).then(http.Response.fromStream).timeout(const Duration(seconds:25));
  if(r.statusCode==401||r.statusCode==403){
   if(mounted)setState((){quizzes=[];questions=[];answers={};result=null;active=null;loaded=false;submitted=false;submissionUncertain=false;});
   throw const FormatException('انتهت صلاحية الدخول أو الوصول؛ أعد تسجيل الدخول');
  }
  if(r.statusCode<200||r.statusCode>=300)throw const FormatException('تعذر تنفيذ الطلب؛ حدّث القائمة للتحقق من الحالة');
  return jsonDecode(utf8.decode(r.bodyBytes));
 }
 List<Map<String,dynamic>> rows(dynamic data)=>(data as List).map((r)=>Map<String,dynamic>.from(r as Map)).toList();
 Future<void> run(Future<void> Function() task) async{
  if(busy)return;
  setState((){busy=true;error=null;});
  try{await task();}catch(e){if(mounted)setState(()=>error=e is FormatException?e.message:'تعذر الاتصال بالخادم؛ أعد المحاولة');}
  finally{if(mounted)setState(()=>busy=false);}
 }
 Future<void> refresh()=>run(() async{final data=rows(await request('quizzes'));if(mounted)setState((){quizzes=data;loaded=true;});});
 Future<void> open(Map<String,dynamic> q) async{
  if(busy)return;
  if(submissionUncertain){setState(()=>error='تحقق من نتيجة التسليم السابق أولاً قبل فتح تدريب آخر.');return;}
  if(questions.isNotEmpty&&answers.isNotEmpty){
   final ok=await showDialog<bool>(context:context,builder:(ctx)=>AlertDialog(title:const Text('فتح تدريب آخر'),content:const Text('ستفقد الإجابات غير المسلّمة في التدريب الحالي.'),actions:[TextButton(onPressed:()=>Navigator.pop(ctx,false),child:const Text('إلغاء')),FilledButton(onPressed:()=>Navigator.pop(ctx,true),child:const Text('متابعة'))]));
   if(ok!=true||!mounted||busy)return;
  }
  final id=q['id'].toString();
  await run(() async{
   setState((){active=id;answers={};questions=[];result=null;submitted=false;submissionUncertain=false;});
   if(q['score']!=null){
    final data=Map<String,dynamic>.from(await request('quizzes/${Uri.encodeComponent(id)}/result') as Map);
    if(mounted)setState(()=>result=data);
   }else{
    final data=rows(await request('quizzes/${Uri.encodeComponent(id)}'));
    if(mounted)setState(()=>questions=data);
   }
  });
 }
 Future<void> submit() async{
  final id=active;
  if(busy||submitted||submissionUncertain||id==null||questions.isEmpty||questions.any((q)=>!answers.containsKey(q['id'].toString())))return;
  final ok=await showDialog<bool>(context:context,builder:(ctx)=>AlertDialog(title:const Text('تسليم التدريب'),content:const Text('محاولة واحدة؛ ستظهر النتيجة بعد تأكيد الخادم.'),actions:[TextButton(onPressed:()=>Navigator.pop(ctx,false),child:const Text('إلغاء')),FilledButton(onPressed:()=>Navigator.pop(ctx,true),child:const Text('تسليم'))]));
  if(ok!=true||!mounted||busy||active!=id)return;
  await run(() async{
   final path='quizzes/${Uri.encodeComponent(id)}';
   setState(()=>submissionUncertain=true);
   await request('$path/submit',body:{'answers':Map<String,int>.of(answers)});
   if(!mounted)return;
   setState((){questions=[];answers={};submitted=true;submissionUncertain=false;});
   final data=Map<String,dynamic>.from(await request('$path/result') as Map);
   if(mounted)setState(()=>result=data);
   final list=rows(await request('quizzes'));
   if(mounted)setState(()=>quizzes=list);
  });
 }
 Future<void> recoverResult() async {
  final id=active;
  if(busy||id==null)return;
  await run(() async {
   final saved=Map<String,dynamic>.from(await request('quizzes/${Uri.encodeComponent(id)}/result') as Map);
   if(!mounted)return;
   setState((){result=saved;questions=[];answers={};submitted=true;submissionUncertain=false;});
   final list=rows(await request('quizzes'));
   if(mounted)setState(()=>quizzes=list);
  });
 }
 @override Widget build(BuildContext context){
  final shown=quizzes.where((q)=>filter=='all'||(filter=='done'?q['score']!=null:q['score']==null)).toList();
  final answered=questions.where((q)=>answers.containsKey(q['id'].toString())).length;
  return ListView(padding:const EdgeInsets.all(16),children:[
   Text('تدرب واختبر معلوماتك',style:Theme.of(context).textTheme.headlineSmall?.copyWith(fontWeight:FontWeight.bold,color:const Color(0xFF0B2D5B))),
   const Text('تدريبات مستقلة عن درجات الاختبارات الرسمية. يلزم الاتصال للتصحيح والتسليم.'),
   OutlinedButton.icon(onPressed:busy?null:refresh,icon:const Icon(Icons.refresh),label:const Text('تحديث التدريبات')),
   if(busy)const LinearProgressIndicator(),
   if(error!=null)Padding(padding:const EdgeInsets.all(8),child:Text(error!,style:TextStyle(color:Theme.of(context).colorScheme.error))),
   Wrap(spacing:8,children:[for(final item in const [('all','الكل'),('todo','متاحة'),('done','مكتملة')]) ChoiceChip(label:Text(item.$2),selected:filter==item.$1,onSelected:(_)=>setState(()=>filter=item.$1))]),
   if(loaded&&shown.isEmpty)const Padding(padding:EdgeInsets.all(12),child:Text('لا توجد تدريبات مطابقة.')),
   for(final q in shown)Card(child:ListTile(title:Text(q['title'].toString(),style:const TextStyle(fontWeight:FontWeight.bold)),subtitle:Text("${q['course_title']} • ${q['total']} سؤال"),trailing:Text(q['score']==null?'ابدأ':'النتيجة'),onTap:busy?null:()=>open(q))),
   if(active!=null&&result==null&&(submitted||submissionUncertain))...[
    Text(submitted?'أكد الخادم التسليم. استرجع النتيجة دون إعادة التسليم.':'لم يتأكد التسليم بعد. تحقق من النتيجة قبل أي محاولة أخرى.'),
    OutlinedButton.icon(onPressed:busy?null:recoverResult,icon:const Icon(Icons.sync),label:const Text('استرجاع النتيجة المحفوظة')),
   ],
   if(questions.isNotEmpty)...[
    const SizedBox(height:12),Text('الإجابات: $answered / ${questions.length}'),LinearProgressIndicator(value:answered/questions.length),
    for(final q in questions)Card(child:Padding(padding:const EdgeInsets.all(12),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
      Text(q['prompt'].toString(),style:const TextStyle(fontWeight:FontWeight.bold)),
      for(int i=0;i<(q['options'] as List).length;i++) ListTile(contentPadding:EdgeInsets.zero,leading:Icon(answers[q['id'].toString()]==i?Icons.radio_button_checked:Icons.radio_button_unchecked),title:Text(q['options'][i].toString()),onTap:busy||submissionUncertain?null:()=>setState(()=>answers[q['id'].toString()]=i),selected:answers[q['id'].toString()]==i),
    ]))),
    FilledButton(onPressed:busy||submitted||submissionUncertain||answered!=questions.length?null:submit,child:const Text('تسليم وتصحيح التدريب')),
   ],
   if(result!=null)...[
    const SizedBox(height:12),Text("نتيجتك: ${result!['score']} / ${result!['total']}",style:Theme.of(context).textTheme.titleLarge),
    for(final q in rows(result!['review']))Card(child:Padding(padding:const EdgeInsets.all(12),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
     Text(q['prompt'].toString(),style:const TextStyle(fontWeight:FontWeight.bold)),
     Text('إجابتك: '+optionText(q,q['selected_index'])),
     Text('الإجابة الصحيحة: '+optionText(q,q['correct_index']),style:const TextStyle(color:Color(0xFF087568),fontWeight:FontWeight.bold)),
     if((q['explanation']??'').toString().isNotEmpty)Text(q['explanation'].toString()),
    ]))),
   ],
   const SizedBox(height:16),const Text('الإجابات المؤقتة تحفظ في ذاكرة الجلسة فقط، ولا تعد مسلّمة إلا بتأكيد الخادم.'),
  ]);
 }
 String optionText(Map<String,dynamic> q,dynamic index){final options=q['options'];return options is List&&index is int&&index>=0&&index<options.length?options[index].toString():'غير متاحة';}
}
