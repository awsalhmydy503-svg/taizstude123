import 'dart:async';
import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

/// The server is the source of truth for the official exam deadline and answers.
class NativeExamPage extends StatefulWidget{
 final String apiBase,token,examId,title;
 const NativeExamPage({super.key,required this.apiBase,required this.token,required this.examId,required this.title});
 @override State<NativeExamPage> createState()=>_NativeExamPageState();
}
class _NativeExamPageState extends State<NativeExamPage> with WidgetsBindingObserver{
 final _client=http.Client();
 final _answers=<String,String>{};
 List<Map<String,dynamic>> _questions=[];
 Timer? _timer;
 final _clock=Stopwatch();
 int _serverSeconds=0;
 bool _busy=false,_started=false,_done=false,_confirmed=false;
 String? _message;
 int get _remaining=>(_serverSeconds-_clock.elapsed.inSeconds).clamp(0,86400).toInt();
 @override void initState(){super.initState();WidgetsBinding.instance.addObserver(this);_timer=Timer.periodic(const Duration(seconds:1),(_){if(!mounted||!_started||_done)return;setState((){});if(!_busy&&_clock.elapsed.inSeconds>=15&&_remaining>0)unawaited(_save(false));});}
 @override void didChangeAppLifecycleState(AppLifecycleState state){if(state==AppLifecycleState.resumed&&_started&&!_done&&!_busy)unawaited(_save(false));}
 @override void dispose(){WidgetsBinding.instance.removeObserver(this);_timer?.cancel();_client.close();super.dispose();}
 Future<Map<String,dynamic>> _post(String suffix,Map<String,Object> body)async{
  final request=http.Request('POST',Uri.parse('${widget.apiBase}/exams/${Uri.encodeComponent(widget.examId)}$suffix'))..followRedirects=false..headers.addAll({'Authorization':'Bearer '+widget.token,'Content-Type':'application/json'})..body=jsonEncode(body);
  final res=await _client.send(request).then(http.Response.fromStream).timeout(const Duration(seconds:20));
  dynamic result;try{result=jsonDecode(utf8.decode(res.bodyBytes));}catch(_){}
  if(res.statusCode!=200||result is! Map<String,dynamic>)throw FormatException(result is Map&&result['message_ar'] is String?result['message_ar'] as String:'تعذر تأكيد الطلب من الخادم');
  return result;
 }
 void _setTime(dynamic value){if(value is! num||value<0)throw const FormatException('وقت الاختبار غير صالح');_serverSeconds=value.toInt();_clock.reset();_clock.start();}
 Future<void> _start()async{
  if(_busy)return;
  setState(()=>{_busy=true,_message=null});
  try{
   final r=await _post('/start',{});
   if(!mounted)return;
   if(r['exam_id']?.toString()!=widget.examId||r['questions'] is! List||r['saved_answers'] is! Map)throw const FormatException('ورقة غير صالحة');
   final items=(r['questions'] as List).map((q)=>Map<String,dynamic>.from(q as Map)).toList();
   if(items.isEmpty||items.any((q)=>q['question_version_id'] is! String||q['options'] is! List))throw const FormatException('ورقة غير صالحة');
   _setTime(r['remaining_seconds']);
   _answers.clear();for(final e in (r['saved_answers'] as Map).entries){if(e.key is String&&e.value is String)_answers[e.key as String]=e.value as String;}
   setState(()=>{_questions=items,_started=true,_confirmed=true,_message='تم فتح ورقة الاختبار من الخادم'});
  }catch(e){if(mounted)setState(()=>_message=e is FormatException?e.message:'تعذر فتح الاختبار');}
  finally{if(mounted)setState(()=>_busy=false);}
 }
 List<Map<String,String>> get _payload=>[for(final e in _answers.entries){'questionVersionId':e.key,'selectedOption':e.value}];
 Future<void> _save(bool submit)async{
  if(_busy||!_started||_done)return;
  setState(()=>{_busy=true,_confirmed=false});
  try{
   final data=await _post(submit?'/submit':'/sessions/heartbeat',{'answers':_remaining>0?_payload:<Map<String,String>>[]});
   if(!mounted)return;
   if(submit){setState(()=>{_done=true,_confirmed=true,_message=data['message_ar']?.toString()??'تم التسليم'});_clock.stop();}
   else{_setTime(data['remaining_seconds']);setState(()=>{_confirmed=true,_message='حفظ الخادم الإجابات'});}
  }catch(e){if(mounted)setState(()=>_message=e is FormatException?e.message:'لم يؤكد الخادم الحفظ؛ لا تغادر قبل التحقق');}
  finally{if(mounted)setState(()=>_busy=false);}
 }
 Future<void> _confirmSubmit()async{
  final ok=await showDialog<bool>(context:context,builder:(ctx)=>AlertDialog(title:const Text('تسليم الاختبار'),content:const Text('التسليم نهائي، وعند انتهاء الوقت يعتمد الخادم الإجابات المحفوظة سابقاً.'),actions:[TextButton(onPressed:()=>Navigator.pop(ctx,false),child:const Text('إلغاء')),FilledButton(onPressed:()=>Navigator.pop(ctx,true),child:const Text('تسليم'))]));
  if(ok==true&&mounted)await _save(true);
 }
 @override Widget build(BuildContext context)=>Scaffold(appBar:AppBar(title:Text(widget.title)),body:ListView(padding:const EdgeInsets.all(16),children:[
  if(_busy)const LinearProgressIndicator(),
  if(_message!=null)Padding(padding:const EdgeInsets.all(8),child:Text(_message!)),
  if(!_started)FilledButton(onPressed:_busy?null:_start,child:const Text('بدء الاختبار / استئناف')),
  if(_started&&!_done)...[
   Text('الوقت المتبقي: ${_remaining~/60}:${(_remaining%60).toString().padLeft(2,'0')}',style:Theme.of(context).textTheme.titleLarge),
   Text(_confirmed?'الحفظ مؤكد من الخادم':'الحفظ لم يؤكد بعد'),
   for(final q in _questions)Card(child:Padding(padding:const EdgeInsets.all(12),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
    Text(q['question_body']?.toString()??'سؤال'),
    for(final opt in (q['options'] as List).whereType<Map>())
     ListTile(leading:Icon(_answers[q['question_version_id']]==opt['key']?Icons.radio_button_checked:Icons.radio_button_unchecked),title:Text(opt['text']?.toString()??''),onTap:_busy||_remaining==0?null:(){setState(()=>{_answers[q['question_version_id'] as String]=opt['key'].toString(),_confirmed=false});}),
   ]))),
   OutlinedButton(onPressed:_busy||_remaining==0?null:()=>_save(false),child:const Text('حفظ الإجابات')),
   FilledButton(onPressed:_busy?null:_confirmSubmit,child:const Text('تسليم الاختبار')),
  ],
  if(_done)FilledButton(onPressed:()=>Navigator.pop(context),child:const Text('عودة إلى الاختبارات')),
 ]));
}
