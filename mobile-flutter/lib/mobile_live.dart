import 'dart:async';
import 'dart:convert';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:permission_handler/permission_handler.dart';
import 'package:webview_flutter/webview_flutter.dart';

/// Match the existing web studio's stream naming exactly.
Uri classroomMediaUri(String roomCode,{required bool teacher,bool lowBandwidth=false,bool rear=true}){
 if(roomCode.trim().isEmpty||roomCode.length>200)throw const FormatException('رمز القاعة غير صالح');
 final room=('taiz_edu_'+roomCode).replaceAll(RegExp(r'[^a-zA-Z0-9_]'),'_');
 final bitrate=lowBandwidth?'350':'1500';
 return Uri.https('vdo.ninja','/',teacher?
  {'room':room,'push':room+'_teacher','outboundvideobitrate':bitrate,'maxvideobitrate':bitrate,'webcam':'','width':'1280','height':'720',if(rear)'facing':'rear'}:
  {'room':room,'view':room+'_teacher','solo':'','autostart':'',if(lowBandwidth)'novideo':'1'});
}
bool trustedMediaUri(Uri? uri)=>uri!=null&&uri.scheme=='https'&&uri.host=='vdo.ninja'&&uri.userInfo.isEmpty&&uri.port==443;

class MobileLive extends StatefulWidget {
 final String apiBase,token;
 final bool teacher;
 const MobileLive({super.key,required this.apiBase,required this.token,required this.teacher});
 @override State<MobileLive> createState()=>_MobileLiveState();
}
class _MobileLiveState extends State<MobileLive>{
 final client=http.Client();
 List<Map<String,dynamic>> sessions=[];
 bool busy=false,loaded=false,stale=false,low=false,rear=true;
 String? error;
 Map<String,String> get headers=>{'Authorization':'Bearer ${widget.token}'};
 @override void initState(){super.initState();refresh();}
 @override void dispose(){client.close();super.dispose();}
 Future<dynamic> request(String path,{bool post=false})async{
  final uri=Uri.parse(widget.apiBase+path);
  final req=http.Request(post?'POST':'GET',uri)..followRedirects=false..headers.addAll(headers);
  final r=await client.send(req).then(http.Response.fromStream).timeout(const Duration(seconds:20));
  if(r.statusCode==401||r.statusCode==403){
   if(mounted)setState((){sessions=[];loaded=false;stale=false;});
   throw const FormatException('انتهت صلاحية الوصول؛ أعد تسجيل الدخول');
  }
  if(r.statusCode<200||r.statusCode>=300)throw const FormatException('تعذر تنفيذ الطلب؛ حدّث جدول الحصص');
  return jsonDecode(utf8.decode(r.bodyBytes));
 }
 Future<void> refresh()async{
  if(busy)return;
  setState((){busy=true;error=null;});
  try{
   final rows=(await request('/classrooms/my-schedule') as List).map((r)=>Map<String,dynamic>.from(r as Map)).toList();
   if(mounted)setState((){sessions=rows;loaded=true;stale=false;});
  }catch(e){if(mounted)setState((){stale=loaded;error=e is FormatException?e.message:'تعذر الاتصال؛ حدّث الجدول قبل الدخول';});}
  finally{if(mounted)setState(()=>busy=false);}
 }
 Future<void> open(Map<String,dynamic> session)async{
  if(busy||stale||!loaded)return;
  if(widget.apiBase!='https://taiz-education-v2-api-preview.onrender.com/api/v1'){setState(()=>error='البث المدمج متاح في بيئة المعاينة المعزولة فقط حتى اعتماد حماية الوسائط');return;}
  if(kIsWeb||defaultTargetPlatform!=TargetPlatform.android){setState(()=>error='البث المدمج مهيأ حالياً لاختبار Android؛ لم تعتمد إعدادات الوسائط للمنصات الأخرى');return;}
  final id=session['session_id']?.toString()??'';
  if(id.isEmpty)return;
  if(!widget.teacher&&session['session_status']!='live')return;
  if(widget.teacher&&!['scheduled','live'].contains(session['session_status']))return;
  setState((){busy=true;error=null;});
  try{
   if(widget.teacher){
    final approved=await showDialog<bool>(context:context,builder:(ctx)=>AlertDialog(title:const Text('فتح استوديو البث'),content:const Text('سيُستخدم مزود الفيديو التجريبي الحالي. لا تعرض أسماء الطلبة أو بياناتهم الشخصية. يلزم إذن الكاميرا والميكروفون، ثم بدء المشاركة داخل نافذة الفيديو.'),actions:[TextButton(onPressed:()=>Navigator.pop(ctx,false),child:const Text('إلغاء')),FilledButton(onPressed:()=>Navigator.pop(ctx,true),child:const Text('متابعة'))]));
    if(approved!=true||!mounted)return;
    final permissions=await [Permission.camera,Permission.microphone].request();
    if(!mounted)return;
    if(permissions[Permission.camera]?.isGranted!=true||permissions[Permission.microphone]?.isGranted!=true)throw const FormatException('لم تُمنح صلاحية الكاميرا والميكروفون');
    if(session['session_status']=='scheduled')await request('/live-sessions/${Uri.encodeComponent(id)}/start',post:true);
   }else{
    final approved=await showDialog<bool>(context:context,builder:(ctx)=>AlertDialog(title:const Text('دخول الحصة'),content:const Text('سيتم تسجيل محاولة دخولك عبر المنصة وفتح مشغل الفيديو التجريبي داخل التطبيق. لن يُطلب تشغيل كاميرتك أو ميكروفونك.'),actions:[TextButton(onPressed:()=>Navigator.pop(ctx,false),child:const Text('إلغاء')),FilledButton(onPressed:()=>Navigator.pop(ctx,true),child:const Text('دخول'))]));
    if(approved!=true||!mounted)return;
   }
   final joined=Map<String,dynamic>.from(await request('/live-sessions/${Uri.encodeComponent(id)}/join?low_bandwidth=$low',post:true) as Map);
   if(joined['session_id']?.toString()!=id||joined['session_status']!='live'||joined['room_code']?.toString()!=session['room_code']?.toString())throw const FormatException('تعذر التحقق من القاعة');
   final media=classroomMediaUri(joined['room_code'].toString(),teacher:widget.teacher,lowBandwidth:low,rear:rear);
   if(!mounted)return;
   await Navigator.of(context).push(MaterialPageRoute<void>(builder:(_)=>_MediaScreen(uri:media,teacher:widget.teacher,title:joined['title_ar']?.toString()??'الحصة',attendance:joined['attendance_recorded']==true)));
   if(mounted){setState(()=>busy=false);await refresh();}
  }catch(e){if(mounted)setState(()=>error=e is FormatException?e.message:'تعذر فتح القاعة؛ تحقق من الاتصال وحالة الجلسة');}
  finally{if(mounted)setState(()=>busy=false);}
 }
 Future<void> end(Map<String,dynamic> session)async{
  if(busy||stale||!widget.teacher||session['session_status']!='live')return;
  if(widget.apiBase!='https://taiz-education-v2-api-preview.onrender.com/api/v1'){setState(()=>error='إدارة البث المدمج متاحة في المعاينة فقط');return;}
  final ok=await showDialog<bool>(context:context,builder:(ctx)=>AlertDialog(title:const Text('إنهاء الحصة'),content:const Text('أغلق نافذة الإرسال أولاً. سيتم إغلاق الجلسة في النظام وحفظ سجل الحضور.'),actions:[TextButton(onPressed:()=>Navigator.pop(ctx,false),child:const Text('إلغاء')),FilledButton(onPressed:()=>Navigator.pop(ctx,true),child:const Text('إنهاء الحصة'))]));
  if(ok!=true||!mounted||busy)return;
  setState(()=>{busy=true,error=null});
  try{await request('/live-sessions/${Uri.encodeComponent(session['session_id'].toString())}/end',post:true);if(mounted)setState(()=>sessions=sessions.where((s)=>s['session_id']!=session['session_id']).toList());}
  catch(e){if(mounted)setState(()=>error=e is FormatException?e.message:'تعذر إنهاء الحصة؛ تحقق من حالتها');}
  finally{if(mounted)setState(()=>busy=false);}
 }
 String clock(dynamic raw){final d=DateTime.tryParse(raw?.toString()??'');if(d==null||!d.isUtc)return 'موعد غير متاح';final y=d.toUtc().add(const Duration(hours:3));return y.toIso8601String().substring(0,16).replaceFirst('T',' • ');}
 @override Widget build(BuildContext context)=>RefreshIndicator(onRefresh:refresh,child:ListView(physics:const AlwaysScrollableScrollPhysics(),padding:const EdgeInsets.all(16),children:[
  Container(padding:const EdgeInsets.all(20),decoration:BoxDecoration(gradient:const LinearGradient(colors:[Color(0xFF071E3D),Color(0xFF16447A)]),borderRadius:BorderRadius.circular(22),border:Border.all(color:const Color(0xFFD4AF37))),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
   Icon(widget.teacher?Icons.videocam_rounded:Icons.live_tv_rounded,color:const Color(0xFFF3D778),size:34),
   const SizedBox(height:8),Text(widget.teacher?'استوديو المعلم':'قاعة التعلم المباشر',style:const TextStyle(fontSize:23,fontWeight:FontWeight.bold,color:Colors.white)),
   Text(widget.teacher?'إدارة الحصص المجدولة والتصوير من الهاتف':'شاهد شرح معلمك من داخل التطبيق',style:const TextStyle(color:Color(0xFFE5EDF8))),
  ])),
  const SizedBox(height:12),OutlinedButton.icon(onPressed:busy?null:refresh,icon:const Icon(Icons.refresh_rounded),label:const Text('تحديث الحصص')),
  SwitchListTile(title:Text(widget.teacher?'تقليل جودة الإرسال':'الصوت فقط'),subtitle:const Text('للإنترنت الضعيف'),value:low,onChanged:busy?null:(v)=>setState(()=>low=v)),
  if(widget.teacher)SwitchListTile(title:const Text('تفضيل الكاميرا الخلفية'),subtitle:const Text('تصوير السبورة أو الدفتر'),value:rear,onChanged:busy?null:(v)=>setState(()=>rear=v)),
  if(busy)const LinearProgressIndicator(),
  if(error!=null)Padding(padding:const EdgeInsets.all(8),child:Text(error!,style:TextStyle(color:Theme.of(context).colorScheme.error))),
  if(stale)const Text('المواعيد قديمة؛ يلزم تحديثها قبل الدخول.'),
  if(loaded&&sessions.isEmpty)const Padding(padding:EdgeInsets.all(18),child:Text('لا توجد حصص مباشرة أو قادمة حالياً.')),
  for(final s in sessions)Card(child:Padding(padding:const EdgeInsets.all(12),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
   Row(children:[Expanded(child:Text(s['title_ar'].toString(),style:const TextStyle(fontWeight:FontWeight.bold,fontSize:17))),Chip(label:Text(s['session_status']=='live'?'مباشرة':'مجدولة'))]),
   Text("${s['section_name']} • ${s['lecturer_name_ar']}"),Text(clock(s['scheduled_start'])+' (اليمن)'),
   const SizedBox(height:10),
   FilledButton.icon(onPressed:busy||stale||(!widget.teacher&&s['session_status']!='live')?null:()=>open(s),icon:Icon(widget.teacher?Icons.videocam_rounded:Icons.play_circle_rounded),label:Text(widget.teacher?'فتح الاستوديو':s['session_status']=='live'?'مشاهدة الحصة':'بانتظار المعلم')),
   if(widget.teacher&&s['session_status']=='live')TextButton(onPressed:busy||stale?null:()=>end(s),child:const Text('إنهاء الحصة')),
  ]))),
  const Text('البث المدمج تجريبي باستخدام مزود الفيديو الحالي؛ لا تُعرض بيانات شخصية حتى اعتماد حماية الوسائط.',style:TextStyle(color:Colors.black54)),
 ]));
}

class _MediaScreen extends StatefulWidget{
 final Uri uri;final bool teacher,attendance;final String title;
 const _MediaScreen({required this.uri,required this.teacher,required this.title,required this.attendance});
 @override State<_MediaScreen> createState()=>_MediaScreenState();
}
class _MediaScreenState extends State<_MediaScreen> with WidgetsBindingObserver{
 late final WebViewController controller;
 bool ready=false,closed=false;String? error;
 @override void initState(){
  super.initState();WidgetsBinding.instance.addObserver(this);
  controller=WebViewController(onPermissionRequest:(request)async{
   if(!widget.teacher||closed||!mounted||request.types.isEmpty||request.types.any((t)=>t!=WebViewPermissionResourceType.camera&&t!=WebViewPermissionResourceType.microphone)){await request.deny();return;}
   final current=Uri.tryParse(await controller.currentUrl()??'');
   if(!mounted||closed||!trustedMediaUri(current)){await request.deny();return;}
   final allowed=await Permission.camera.isGranted&&await Permission.microphone.isGranted;
   if(allowed&&!closed&&mounted)await request.grant();else await request.deny();
  });
  unawaited(setup());
 }
 Future<void> setup()async{
  try{
   if(!trustedMediaUri(widget.uri))throw const FormatException('عنوان وسائط غير معتمد');
   await controller.setJavaScriptMode(JavaScriptMode.unrestricted);
   await controller.setBackgroundColor(const Color(0xFF071E3D));
   await controller.setNavigationDelegate(NavigationDelegate(
    onNavigationRequest:(r)=>(closed&&r.url=='about:blank')||(!closed&&trustedMediaUri(Uri.tryParse(r.url)))?NavigationDecision.navigate:NavigationDecision.prevent,
    onWebResourceError:(e){if(mounted&&!closed&&e.isForMainFrame==true)setState(()=>error='تعذر فتح مشغل الفيديو؛ أعد المحاولة');},
   ));
   if(!mounted||closed)return;
   await controller.loadRequest(widget.uri);
   if(mounted&&!closed)setState(()=>ready=true);
  }catch(_){if(mounted&&!closed)setState(()=>error='تعذر تهيئة مشغل الفيديو');}
 }
 void stop(){if(closed)return;closed=true;unawaited(controller.loadRequest(Uri.parse('about:blank')).catchError((Object _){}));}
 @override void didChangeAppLifecycleState(AppLifecycleState state){if(state==AppLifecycleState.paused||state==AppLifecycleState.detached){stop();if(mounted)Navigator.of(context).maybePop();}}
 @override void dispose(){WidgetsBinding.instance.removeObserver(this);stop();super.dispose();}
 @override Widget build(BuildContext context)=>Scaffold(appBar:AppBar(title:Text(widget.title),actions:[IconButton(tooltip:'إغلاق الفيديو',onPressed:()=>Navigator.pop(context),icon:const Icon(Icons.close_rounded))]),body:Column(children:[
  Padding(padding:const EdgeInsets.all(10),child:Text(widget.teacher?'اختر الكاميرا والميكروفون واضغط بدء المشاركة داخل النافذة. لا يكفي ظهور المعاينة لإثبات وصول البث.':widget.attendance?'تم تأكيد الحضور في سجل المدرسة.':'لم يؤكد الخادم تسجيل الحضور.')),
  if(error!=null)Padding(padding:const EdgeInsets.all(8),child:Text(error!)),
  Expanded(child:ready&&!closed?WebViewWidget(controller:controller):error!=null?Center(child:FilledButton(onPressed:()=>Navigator.pop(context),child:const Text('العودة وإعادة المحاولة'))):const Center(child:CircularProgressIndicator())),
 ]));
}
