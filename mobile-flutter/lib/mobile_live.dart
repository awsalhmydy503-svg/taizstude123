import 'dart:async';
import 'dart:convert';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:permission_handler/permission_handler.dart';
import 'package:livekit_client/livekit_client.dart';

bool trustedNativeMediaUri(Uri? uri)=>uri!=null&&uri.scheme=='wss'&&uri.host.isNotEmpty&&uri.userInfo.isEmpty&&!uri.hasQuery&&!uri.hasFragment;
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
   final readiness=await request('/native-media/readiness');
   if(!mounted)return;
   if(readiness is! Map||readiness['configured']!=true)throw const FormatException('خادم البث الأصلي غير مهيأ بعد؛ لم تُفتح الحصة ولم يُسجل حضور.');
   if(widget.teacher){
    final approved=await showDialog<bool>(context:context,builder:(ctx)=>AlertDialog(title:const Text('فتح استوديو البث'),content:const Text('سيُستخدم استوديو الهاتف الأصلي. لا تعرض بيانات شخصية في بيئة العرض. يلزم إذن الكاميرا والميكروفون.'),actions:[TextButton(onPressed:()=>Navigator.pop(ctx,false),child:const Text('إلغاء')),FilledButton(onPressed:()=>Navigator.pop(ctx,true),child:const Text('متابعة'))]));
    if(approved!=true||!mounted)return;
    final permissions=await [Permission.camera,Permission.microphone].request();
    if(!mounted)return;
    if(permissions[Permission.camera]?.isGranted!=true||permissions[Permission.microphone]?.isGranted!=true)throw const FormatException('لم تُمنح صلاحية الكاميرا والميكروفون');
    if(session['session_status']=='scheduled')await request('/live-sessions/${Uri.encodeComponent(id)}/start',post:true);
   }else{
    final approved=await showDialog<bool>(context:context,builder:(ctx)=>AlertDialog(title:const Text('دخول الحصة'),content:const Text('سيتم الاتصال بقاعة البث الأصلية داخل التطبيق دون تشغيل كاميرتك أو ميكروفونك. يسجل الحضور بعد اتصال الوسائط.'),actions:[TextButton(onPressed:()=>Navigator.pop(ctx,false),child:const Text('إلغاء')),FilledButton(onPressed:()=>Navigator.pop(ctx,true),child:const Text('دخول'))]));
    if(approved!=true||!mounted)return;
   }
   final grant=await request('/live-sessions/${Uri.encodeComponent(id)}/native-media',post:true);
   if(grant is! Map||grant['participant_token'] is! String||grant['server_url'] is! String||!trustedNativeMediaUri(Uri.tryParse(grant['server_url'] as String)))throw const FormatException('لم يؤكد الخادم صلاحية الوسائط');
   if(!mounted)return;
   await Navigator.of(context).push(MaterialPageRoute<void>(builder:(_)=>_MediaScreen(url:grant['server_url'] as String,mediaToken:grant['participant_token'] as String,teacher:widget.teacher,low:low,rear:rear,title:session['title_ar']?.toString()??'الحصة',onConnected:()async{
      final joined=await request('/live-sessions/${Uri.encodeComponent(id)}/join?low_bandwidth=$low',post:true);
      if(joined is! Map||joined['session_id']?.toString()!=id||joined['session_status']!='live')throw const FormatException('تعذر تأكيد جلسة الحصة');
      return joined['attendance_recorded']==true;
   })));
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
  const Text('البث الأصلي عبر WebRTC يتطلب خادم وسائط مهيأ. لا تُعرض بيانات شخصية في بيئة العرض.',style:TextStyle(color:Colors.black54)),
 ]));
}

class _MediaScreen extends StatefulWidget{
 final String url,mediaToken,title;final bool teacher,low,rear;
 final Future<bool> Function() onConnected;
 const _MediaScreen({required this.url,required this.mediaToken,required this.teacher,required this.low,required this.rear,required this.title,required this.onConnected});
 @override State<_MediaScreen> createState()=>_MediaScreenState();
}
class _MediaScreenState extends State<_MediaScreen> with WidgetsBindingObserver{
 late final Room room;
 bool ready=false,closed=false,mic=true,cam=true,attendance=false;
 String? error;
 Timer? tick;
 @override void initState(){
  super.initState();WidgetsBinding.instance.addObserver(this);
  room=Room();room.addListener(_changed);
  unawaited(setup());
 }
 void _changed(){if(mounted&&!closed)setState((){});}
 Future<void> setup()async{
  try{
   if(!trustedNativeMediaUri(Uri.tryParse(widget.url)))throw const FormatException('عنوان غير معتمد');
   await room.connect(widget.url,widget.mediaToken,connectOptions:ConnectOptions(autoSubscribe:!widget.low||widget.teacher),roomOptions:const RoomOptions(adaptiveStream:true,dynacast:true)).timeout(const Duration(seconds:30));
   if(closed)return;
   if(widget.teacher){
    final local=room.localParticipant;
    if(local==null)throw const FormatException('تعذر فتح الاستوديو');
    await local.setMicrophoneEnabled(true);
    await local.setCameraEnabled(true,cameraCaptureOptions:CameraCaptureOptions(cameraPosition:widget.rear?CameraPosition.back:CameraPosition.front,params:widget.low?VideoParametersPresets.h360_169:VideoParametersPresets.h720_169));
   }else if(widget.low){
    await subscribeAudio();
    tick=Timer.periodic(const Duration(seconds:3),(_)=>unawaited(subscribeAudio()));
   }
   if(closed)return;
   final confirmed=await widget.onConnected();
   if(mounted&&!closed)setState(()=>{ready=true,attendance=confirmed});
  }catch(_){if(mounted&&!closed)setState(()=>error='تعذر إنشاء اتصال الوسائط الأصلي أو تأكيد الحصة.');await stop();}
 }
 Future<void> subscribeAudio()async{
  if(closed)return;
  try{for(final p in room.remoteParticipants.values){for(final pub in p.audioTrackPublications){if(!pub.subscribed)await pub.subscribe();}}}catch(_){}
 }
 Future<void> stop()async{if(closed)return;closed=true;tick?.cancel();room.removeListener(_changed);try{await room.disconnect();}catch(_){}await room.dispose();}
 @override void didChangeAppLifecycleState(AppLifecycleState state){if(state==AppLifecycleState.paused||state==AppLifecycleState.detached){unawaited(stop());if(mounted)Navigator.of(context).maybePop();}}
 @override void dispose(){WidgetsBinding.instance.removeObserver(this);unawaited(stop());super.dispose();}
 VideoTrack? get video {
  if(widget.teacher){for(final pub in room.localParticipant?.videoTrackPublications??[]){final track=pub.track;if(track is VideoTrack)return track;}}
  else if(!widget.low){for(final p in room.remoteParticipants.values){for(final pub in p.videoTrackPublications){final track=pub.track;if(track is VideoTrack)return track;}}}
  return null;
 }
 Future<void> toggle(bool camera)async{
  try{final local=room.localParticipant;if(local==null||closed)return;
   if(camera){await local.setCameraEnabled(!cam);if(mounted)setState(()=>cam=!cam);}
   else{await local.setMicrophoneEnabled(!mic);if(mounted)setState(()=>mic=!mic);}
  }catch(_){if(mounted)setState(()=>error='تعذر تغيير إعداد الوسائط');}
 }
 @override Widget build(BuildContext context){
  final track=ready&&!closed?video:null;
  return Scaffold(appBar:AppBar(title:Text(widget.title)),body:Column(children:[
   if(error!=null)Padding(padding:const EdgeInsets.all(12),child:Text(error!)),
   if(!ready&&!closed&&error==null)const LinearProgressIndicator(),
   Padding(padding:const EdgeInsets.all(12),child:Text(widget.teacher?'استوديو أصلي — لا يكفي ظهور الكاميرا لإثبات وصول البث':attendance?'أكد الخادم تسجيل الحضور':'بانتظار تأكيد الحضور')),
   Expanded(child:ColoredBox(color:const Color(0xFF102E4A),child:Center(child:track==null?Text(widget.low&&!widget.teacher?'وضع الصوت فقط':'بانتظار مسار الفيديو',style:const TextStyle(color:Colors.white)):VideoTrackRenderer(track)))),
   if(widget.teacher&&ready&&!closed)Wrap(children:[TextButton.icon(onPressed:()=>toggle(false),icon:Icon(mic?Icons.mic:Icons.mic_off),label:Text(mic?'كتم':'تشغيل الصوت')),TextButton.icon(onPressed:()=>toggle(true),icon:Icon(cam?Icons.videocam:Icons.videocam_off),label:Text(cam?'إيقاف الكاميرا':'تشغيل الكاميرا'))]),
   FilledButton(onPressed:()=>Navigator.pop(context),child:const Text('مغادرة القاعة')),
  ]));
 }
}
