import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:pdfrx/pdfrx.dart';
import 'offline_books.dart';

class MobileLibrary extends StatefulWidget {
  final String apiBase;
  final String token;
  const MobileLibrary({super.key, required this.apiBase, required this.token});
  @override
  State<MobileLibrary> createState() => _MobileLibraryState();
}
class _MobileLibraryState extends State<MobileLibrary> {
  final cache = OfflineBooks();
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
        throw const FormatException('انتهت صلاحية الدخول أو الوصول؛ أعد تسجيل الدخول');
      }
      if(response.statusCode!=200) throw const FormatException('تعذر تحديث المكتبة');
      final list=(jsonDecode(utf8.decode(response.bodyBytes)) as List).cast<Map<String,dynamic>>();
      final allowed=list.map((b)=>b['id'].toString()).toSet();
      for(final b in cache.books.toList()) {if(!allowed.contains(b.id))cache.remove(b.id);}
      if(mounted)setState((){catalog=list;loaded=true;});
    } catch(e) {if(mounted)setState(()=>message=e is FormatException?e.message:'تعذر الاتصال؛ يمكنك قراءة الكتب المحفوظة مؤقتاً');}
    finally{if(mounted)setState(()=>busy=false);}
  }
  Future<void> download(Map<String,dynamic> book) async {
    if(busy)return;
    final id=book['id'].toString();
    setState((){busy=true;message='';});
    try{
      final res=await client.get(Uri.parse('${widget.apiBase}/school-library/books/${Uri.encodeComponent(id)}/download'),headers:headers).timeout(const Duration(seconds:40));
      if(res.statusCode==401||res.statusCode==403){cache.clear();catalog=[];loaded=false;throw const FormatException('أعد تسجيل الدخول للتحقق من الصلاحية');}
      if(res.statusCode!=200)throw const FormatException('الكتاب غير متاح للتنزيل');
      if(!mounted)return;
      cache.add(id,book['title_ar'].toString(),res.bodyBytes);
      setState(()=>message='الكتاب جاهز للقراءة دون اتصال خلال الجلسة الحالية');
    }catch(e){if(mounted)setState(()=>message=e is FormatException?e.message:'لم يكتمل التنزيل؛ حاول مجدداً عند توفر الاتصال');}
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
      const Text('نزّل الكتاب أثناء الاتصال واقرأه عند انقطاع الإنترنت. التنزيل مؤقت في الذاكرة حتى إغلاق التطبيق أو تسجيل الخروج.'),
      const SizedBox(height:12),
      FilledButton.icon(onPressed:busy?null:refresh,icon:const Icon(Icons.refresh),label:const Text('تحديث كتب المدرسة')),
      if(busy)const LinearProgressIndicator(),
      if(message.isNotEmpty)Padding(padding:const EdgeInsets.symmetric(vertical:8),child:Text(message)),
      Text('الكتب المحفوظة مؤقتاً — ${(cache.usedBytes/(1024*1024)).toStringAsFixed(1)} / 25 ميجابايت'),
      for(final b in cache.books)Card(child:ListTile(leading:const Icon(Icons.picture_as_pdf),title:Text(b.title),subtitle:const Text('متاح دون اتصال في الجلسة'),onTap:()=>read(b),trailing:IconButton(tooltip:'إزالة الكتاب',onPressed:busy?null:()=>setState(()=>cache.remove(b.id)),icon:const Icon(Icons.delete_outline)))),
      if(cache.books.isEmpty)const Text('لا توجد كتب محفوظة في هذه الجلسة.'),
      const Divider(),
      const Text('كتب المدرسة المتاحة',style:TextStyle(fontWeight:FontWeight.bold)),
      if(!loaded)const Text('اتصل بالإنترنت وحدّث المكتبة لعرض الكتب.'),
      if(loaded&&catalog.isEmpty)const Text('لا توجد كتب معروضة.'),
      for(final b in catalog)Card(child:ListTile(title:Text(b['title_ar'].toString()),subtitle:Text('${b['subject_ar']} • ${b['grade_code']} • الفصل ${b['semester']}'),trailing:TextButton(onPressed:busy||cache.contains(b['id'].toString())?null:()=>download(b),child:Text(cache.contains(b['id'].toString())?'تم التنزيل':'تنزيل')))),
    ]);
  }
}
