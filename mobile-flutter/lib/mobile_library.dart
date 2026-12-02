import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:pdfrx/pdfrx.dart';
import 'offline_books.dart';
import 'book_vault.dart';

class MobileLibrary extends StatefulWidget {
  final String apiBase;
  final String token;
  final String accountId;
  final String schoolId;
  const MobileLibrary({super.key, required this.apiBase, required this.token,required this.accountId,required this.schoolId});
  @override
  State<MobileLibrary> createState() => _MobileLibraryState();
}
class _MobileLibraryState extends State<MobileLibrary> {
  OfflineBooks cache = OfflineBooks();
  BookVault? vault;
  bool restored=false;
  final client = http.Client();
  List<Map<String,dynamic>> catalog = [];
  bool busy = false;
  bool loaded = false;
  String message = '';
  Map<String,String> get headers => {'Authorization': 'Bearer ${widget.token}'};
  @override
  void dispose() {client.close(); cache.clear(); super.dispose();}
  Future<void> refresh() async {
    if (busy) return;
    setState(() {busy=true;message='';});
    try {
      final response=await client.get(Uri.parse('${widget.apiBase}/school-library/books'),headers:headers).timeout(const Duration(seconds:20));
      if (response.statusCode==401||response.statusCode==403) {
        cache.clear();catalog=[];loaded=false;
        if(vault!=null)await vault!.clear();
        throw const FormatException('انتهت صلاحية الدخول أو الوصول؛ أعد تسجيل الدخول');
      }
      if(response.statusCode!=200) throw const FormatException('تعذر تحديث المكتبة');
      final list=(jsonDecode(utf8.decode(response.bodyBytes)) as List).cast<Map<String,dynamic>>();
      final allowed=list.map((b)=>b['id'].toString()).toSet();
      if(!mounted)return;
      String storageNote='';
      try{
        vault??=await BookVault.open(widget.apiBase,widget.accountId,widget.schoolId);
        if(!restored){
          final saved=await vault!.restore(allowed);
          if(!mounted)return;
          cache=saved;
          restored=true;
        }
      }catch(_){storageNote='تعذر استعادة التخزين المشفر؛ يمكن استخدام القراءة المؤقتة.';}
      if(!mounted)return;
      for(final b in cache.books.toList()) {if(!allowed.contains(b.id))cache.remove(b.id);}
      if(vault!=null&&restored){try{await vault!.save(cache);}catch(_){storageNote='تعذر تحديث التخزين الدائم؛ الكتب المتاحة الآن في الذاكرة.';}}
      if(mounted)setState((){catalog=list;loaded=true;message=storageNote;});
    } catch(e) {if(mounted)setState(()=>message=e is FormatException?e.message:'تعذر الاتصال؛ يمكنك قراءة الكتب المحفوظة مؤقتاً');}
    finally{if(mounted)setState(()=>busy=false);}
  }
  Future<void> download(Map<String,dynamic> book) async {
    if(busy)return;
    final id=book['id'].toString();
    setState((){busy=true;message='';});
    try{
      final res=await client.get(Uri.parse('${widget.apiBase}/school-library/books/${Uri.encodeComponent(id)}/download'),headers:headers).timeout(const Duration(seconds:40));
      if(res.statusCode==401||res.statusCode==403){cache.clear();catalog=[];loaded=false;if(vault!=null)await vault!.clear();throw const FormatException('أعد تسجيل الدخول للتحقق من الصلاحية');}
      if(res.statusCode!=200)throw const FormatException('الكتاب غير متاح للتنزيل');
      if(!mounted)return;
      cache.add(id,book['title_ar'].toString(),res.bodyBytes);
      if(vault!=null&&restored){
        try{await vault!.save(cache);if(mounted)setState(()=>message='حُفظ الكتاب بصورة مشفرة؛ يمكن استعادته بعد تسجيل الدخول والتحقق من المكتبة.');}
        catch(_){if(mounted)setState(()=>message='الكتاب متاح في الذاكرة فقط؛ تعذر الحفظ الدائم');}
      }else{if(mounted)setState(()=>message='الكتاب جاهز للقراءة دون اتصال خلال الجلسة الحالية فقط');}
    }catch(e){if(mounted)setState(()=>message=e is FormatException?e.message:'لم يكتمل التنزيل؛ حاول مجدداً عند توفر الاتصال');}
    finally{if(mounted)setState(()=>busy=false);}
  }
  Future<void> remove(String id) async {
    if(busy)return;
    setState((){busy=true;cache.remove(id);});
    try{if(vault!=null&&restored)await vault!.save(cache);}
    catch(_){if(mounted)setState(()=>message='تعذر حذف النسخة الدائمة؛ أعد المحاولة عبر حذف جميع التنزيلات.');}
    finally{if(mounted)setState(()=>busy=false);}
  }
  Future<void> clearAll() async {
    if(busy)return;
    setState((){busy=true;cache.clear();});
    try{vault??=await BookVault.open(widget.apiBase,widget.accountId,widget.schoolId);await vault!.clear();restored=true;if(mounted)setState(()=>message='تم حذف التنزيلات المحفوظة لهذا الحساب');}
    catch(_){if(mounted)setState(()=>message='تعذر حذف التخزين الدائم');}
    finally{if(mounted)setState(()=>busy=false);}
  }
  void read(OfflineBook b){
    Navigator.of(context).push(MaterialPageRoute<void>(builder:(_)=>Scaffold(
      appBar:AppBar(title:Text(b.title)),
      body:PdfViewer.data(b.bytes,sourceName:'school-book-${b.id}'),
    )));
  }
  @override
  Widget build(BuildContext context){
    return ListView(padding:const EdgeInsets.all(16),children:[
      const Text('مكتبتي المدرسية',style:TextStyle(fontSize:22,fontWeight:FontWeight.bold)),
      const Text('نزّل الكتاب أثناء الاتصال واقرأه دون إنترنت. بعد إعادة تشغيل التطبيق، سجل الدخول وحدّث المكتبة لاستعادة الكتب المشفرة دون إعادة تنزيلها.'),
      const SizedBox(height:12),
      FilledButton.icon(onPressed:busy?null:refresh,icon:const Icon(Icons.refresh),label:const Text('تحديث كتب المدرسة')),
      TextButton(onPressed:busy?null:clearAll,child:const Text('حذف جميع تنزيلات هذا الحساب')),
      if(busy)const LinearProgressIndicator(),
      if(message.isNotEmpty)Padding(padding:const EdgeInsets.symmetric(vertical:8),child:Text(message)),
      Text('الكتب المتاحة للقراءة — ${(cache.usedBytes/(1024*1024)).toStringAsFixed(1)} / 25 ميجابايت'),
      for(final b in cache.books)Card(child:ListTile(leading:const Icon(Icons.picture_as_pdf),title:Text(b.title),subtitle:const Text('متاح دون اتصال في الجلسة'),onTap:()=>read(b),trailing:IconButton(tooltip:'إزالة الكتاب',onPressed:busy?null:()=>remove(b.id),icon:const Icon(Icons.delete_outline)))),
      if(cache.books.isEmpty)const Text('لا توجد كتب متاحة في هذه الجلسة. حدّث المكتبة لاستعادة التنزيلات السابقة.'),
      const Divider(),
      const Text('كتب المدرسة المتاحة',style:TextStyle(fontWeight:FontWeight.bold)),
      if(!loaded)const Text('اتصل بالإنترنت وحدّث المكتبة لعرض الكتب.'),
      if(loaded&&catalog.isEmpty)const Text('لا توجد كتب معروضة.'),
      for(final b in catalog)Card(child:ListTile(title:Text(b['title_ar'].toString()),subtitle:Text('${b['subject_ar']} • ${b['grade_code']} • الفصل ${b['semester']}'),trailing:TextButton(onPressed:busy||cache.contains(b['id'].toString())?null:()=>download(b),child:Text(cache.contains(b['id'].toString())?'تم التنزيل':'تنزيل')))),
    ]);
  }
}
