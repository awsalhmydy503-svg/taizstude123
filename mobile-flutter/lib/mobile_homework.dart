import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'homework_draft_store.dart';

class MobileHomework extends StatefulWidget{
 final String apiBase,token,accountId,schoolId;
 const MobileHomework({super.key,required this.apiBase,required this.token,required this.accountId,required this.schoolId});
 @override State<MobileHomework> createState()=>_MobileHomeworkState();
}
class _MobileHomeworkState extends State<MobileHomework>{
 final client=http.Client();
 final answer=TextEditingController();
 List<Map<String,dynamic>> items=[];
 Map<String,String> drafts={};
 HomeworkDraftStore? store;
 String? selected;
 bool busy=false,authorized=false,restored=false;
 String message='';
 Map<String,String> get headers=>{'Authorization':'Bearer ${widget.token}','Content-Type':'application/json'};
 @override void dispose(){client.close();answer.dispose();drafts.clear();super.dispose();}
 void remember(){
   if(selected==null)return;
   final text=answer.text;
   if(text.isEmpty){drafts.remove(selected);}else{drafts[selected!]=text;}
 }
 Future<bool> persist() async{
   try{
     if(store==null||!restored)throw const FormatException('التخزين غير جاهز');
     await store!.save(Map.of(drafts));return true;
   }catch(_){return false;}
 }
 Future<void> refresh() async{
   if(busy)return;
   remember();setState((){busy=true;message='';});
   try{
     final r=await client.get(Uri.parse('${widget.apiBase}/homework'),headers:headers).timeout(const Duration(seconds:20));
     if(!mounted)return;
     if(r.statusCode==401||r.statusCode==403){
       setState((){authorized=false;items=[];drafts={};selected=null;answer.clear();});
       throw const FormatException('انتهت صلاحية الدخول؛ أعد تسجيل الدخول');
     }
     if(r.statusCode!=200)throw const FormatException('تعذر تحديث الواجبات');
     final data=(jsonDecode(utf8.decode(r.bodyBytes)) as List).cast<Map<String,dynamic>>();
     final allowed=data.where((h)=>h['submission_id']==null).map((h)=>h['id'].toString()).toSet();
     String note='';
     try{
       store??=await HomeworkDraftStore.open(widget.apiBase,widget.accountId,widget.schoolId);
       if(!restored){
         final saved=await store!.restore(allowed);
         if(!mounted)return;
         drafts={...saved,...drafts};restored=true;
       }
     }catch(_){note='تعذر استعادة المسودات المشفرة؛ يمكن الكتابة في الذاكرة فقط.';}
     if(!mounted)return;
     drafts.removeWhere((id,_)=>!allowed.contains(id));
     if(selected!=null&&!allowed.contains(selected)){selected=null;answer.clear();}
     else if(selected!=null){answer.text=drafts[selected]??'';}
     if(restored&&!await persist())note='تعذر تحديث المسودات على الجهاز.';
     if(mounted)setState((){items=data;authorized=true;message=note.isEmpty?'تم تحديث الواجبات والتحقق من التسليم':note;});
   }catch(e){if(mounted)setState(()=>message=e is FormatException?e.message:'تعذر الاتصال؛ يمكنك متابعة المسودة المتاحة في الجلسة');}
   finally{if(mounted)setState(()=>busy=false);}
 }
 Future<void> saveDraft() async{
   if(busy||selected==null)return;
   remember();setState(()=>busy=true);
   final ok=await persist();
   if(mounted)setState((){busy=false;message=ok?'حُفظت المسودة مشفرة على الهاتف، ولم تُسلّم للمعلم.':'لم يُؤكد الحفظ على الجهاز؛ النص في الذاكرة فقط.';});
 }
 Future<void> openDraft(String id) async{
   if(busy||!authorized)return;
   remember();
   setState(()=>busy=true);
   final ok=await persist();
   if(mounted)setState((){selected=id;answer.text=drafts[id]??'';busy=false;if(!ok)message='تعذر حفظ المسودات بشكل دائم؛ النص في الذاكرة.';});
 }
 Future<void> submit() async{
   final id=selected;
   if(busy||!authorized||id==null||answer.text.trim().isEmpty)return;
   final agreed=await showDialog<bool>(context:context,builder:(ctx)=>AlertDialog(title:const Text('تسليم نهائي'),content:const Text('سيُرسل الواجب للمعلم ولا يمكن تعديل الإجابة بعد التسليم. لا يُعتبر مسلّماً إلا بتأكيد الخادم.'),actions:[TextButton(onPressed:()=>Navigator.pop(ctx,false),child:const Text('إلغاء')),FilledButton(onPressed:()=>Navigator.pop(ctx,true),child:const Text('تسليم'))]));
   if(agreed!=true||!mounted||busy||selected!=id)return;
   remember();setState(()=>busy=true);
   await persist();
   if(!mounted)return;
   bool confirmed=false;
   try{
     final r=await client.post(Uri.parse('${widget.apiBase}/homework/${Uri.encodeComponent(id)}/submit'),headers:headers,body:jsonEncode({'answer':drafts[id]})).timeout(const Duration(seconds:25));
     if(r.statusCode==200||r.statusCode==201){confirmed=true;}
     else{
       // A response may have been lost after a previous successful submission.
       final check=await client.get(Uri.parse('${widget.apiBase}/homework'),headers:headers).timeout(const Duration(seconds:20));
       if(check.statusCode==200){
         final rows=jsonDecode(utf8.decode(check.bodyBytes)) as List;
         confirmed=rows.any((h)=>h['id'].toString()==id&&h['submission_id']!=null);
       }
       if(!confirmed&&mounted)setState(()=>message='لم يؤكد الخادم التسليم. تحقق من الموعد والصلاحية ثم حدّث الواجبات.');
     }
   }catch(_){if(mounted)setState(()=>message='تعذر تأكيد التسليم؛ المسودة محفوظة إن نجح الحفظ. حدّث القائمة قبل المحاولة مرة أخرى.');}
   if(!mounted)return;
   if(confirmed){
     drafts.remove(id);selected=null;answer.clear();
     await persist();
     if(mounted)setState(()=>message='أكد الخادم تسليم الواجب.');
   }
   if(mounted)setState(()=>busy=false);
   if(confirmed&&mounted)await refresh();
 }
 @override Widget build(BuildContext context){
   final current=items.where((h)=>h['id'].toString()==selected).firstOrNull;
   return ListView(padding:const EdgeInsets.all(16),children:[
     const Text('واجباتي المدرسية',style:TextStyle(fontSize:22,fontWeight:FontWeight.bold)),
     const Text('حدّث الواجبات أثناء الاتصال، ثم اكتب الإجابة واحفظ المسودة عند انقطاع الإنترنت. بعد عودة الاتصال حدّث القائمة وسلّم بنفسك. الصور متاحة حالياً من منصة الويب.'),
     FilledButton.icon(onPressed:busy?null:refresh,icon:const Icon(Icons.refresh),label:const Text('تحديث والتحقق من التسليم')),
     if(busy)const LinearProgressIndicator(),
     if(message.isNotEmpty)Padding(padding:const EdgeInsets.all(8),child:Text(message)),
     for(final h in items)Card(child:ListTile(title:Text(h['title'].toString()),subtitle:Text('${h['course_title']} • ${h['due_at']}\n${h['submission_id']!=null?(h['score']==null?'تم التسليم':'الدرجة: ${h['score']} / ${h['max_score']}'):(drafts.containsKey(h['id'].toString())?'مسودة محلية':'لم يُسلّم')}'),onTap:busy||h['submission_id']!=null?null:()=>openDraft(h['id'].toString()))),
     if(current!=null&&authorized)...[
       const Divider(),Text(current['title'].toString(),style:const TextStyle(fontWeight:FontWeight.bold)),
       Text(current['instructions'].toString()),
       TextField(controller:answer,enabled:!busy,maxLength:8000,minLines:4,maxLines:10,decoration:const InputDecoration(labelText:'الإجابة النصية',border:OutlineInputBorder())),
       OutlinedButton(onPressed:busy?null:saveDraft,child:const Text('حفظ المسودة على الهاتف')),
       FilledButton(onPressed:busy?null:submit,child:const Text('تسليم نهائي عند الاتصال')),
     ],
     if(items.isEmpty)const Text('لا توجد واجبات معروضة؛ حدّث القائمة عند توفر الاتصال.'),
   ]);
 }
}
