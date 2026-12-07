import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

const schoolDays = ['saturday','sunday','monday','tuesday','wednesday','thursday'];
const schoolDayLabels = ['السبت','الأحد','الاثنين','الثلاثاء','الأربعاء','الخميس'];

/// Yemen has a fixed UTC+03:00 offset.
int yemenWeekday(DateTime instant) => instant.toUtc().add(const Duration(hours:3)).weekday;

class TimetableSlot {
  final String id, day, start, end, subject, teacher, section, grade;
  final int period;
  const TimetableSlot({required this.id,required this.day,required this.start,required this.end,required this.subject,required this.teacher,required this.section,required this.grade,required this.period});
  factory TimetableSlot.fromJson(Map<String,dynamic> row) {
    String value(String key)=>row[key]?.toString()??'';
    String clock(String key){final raw=value(key);if(!RegExp(r'^([01][0-9]|2[0-3]):[0-5][0-9]').hasMatch(raw))throw const FormatException('Invalid time');return raw.substring(0,5);}
    final period=int.tryParse(value('period_number'));
    final start=clock('start_time'),end=clock('end_time');
    if(value('id').isEmpty||!schoolDays.contains(value('day_of_week'))||period==null||period<1||period>8||start.compareTo(end)>=0)throw const FormatException('Invalid timetable');
    return TimetableSlot(id:value('id'),day:value('day_of_week'),start:start,end:end,subject:value('course_title_ar'),teacher:value('teacher_name_ar'),section:value('section_name'),grade:value('grade_name_ar'),period:period);
  }
}

List<TimetableSlot> slotsForDay(List<TimetableSlot> slots,String day) =>
    slots.where((s)=>s.day==day).toList()..sort((a,b){final n=a.period.compareTo(b.period);return n==0?a.start.compareTo(b.start):n;});

class MobileTimetable extends StatefulWidget {
  final String apiBase,token;
  final bool teacher;
  const MobileTimetable({super.key,required this.apiBase,required this.token,this.teacher=false});
  @override State<MobileTimetable> createState()=>_MobileTimetableState();
}
class _MobileTimetableState extends State<MobileTimetable>{
  final client=http.Client();
  List<TimetableSlot> slots=[];
  bool busy=false,loaded=false,stale=false;
  String? error;
  int day=0;
  @override void initState(){super.initState();final weekday=yemenWeekday(DateTime.now());day=weekday>=6?weekday-6:weekday==5?0:weekday+1;refresh();}
  @override void dispose(){client.close();super.dispose();}
  Future<void> refresh() async{
    if(busy)return;
    setState(()=>{busy=true,error=null});
    try{
      final req=http.Request('GET',Uri.parse('${widget.apiBase}/schools/me/my-timetable'))..followRedirects=false..headers['Authorization']='Bearer ${widget.token}';
      final res=await client.send(req).then(http.Response.fromStream).timeout(const Duration(seconds:20));
      if(!mounted)return;
      if(res.statusCode==401||res.statusCode==403){setState(()=>{slots=[],loaded=false,stale=false,error='انتهت صلاحية الدخول؛ أعد تسجيل الدخول'});return;}
      if(res.statusCode!=200)throw const FormatException('تعذر تحميل الجدول');
      final data=(jsonDecode(utf8.decode(res.bodyBytes)) as List).map((r)=>TimetableSlot.fromJson(Map<String,dynamic>.from(r as Map))).toList();
      if(mounted)setState(()=>{slots=data,loaded=true,stale=false});
    }catch(_){if(mounted)setState(()=>{stale=loaded,error='تعذر تحديث الجدول. تحقق من الاتصال ثم حاول مجدداً.'});}
    finally{if(mounted)setState(()=>busy=false);}
  }
  @override Widget build(BuildContext context){
    final entries=slotsForDay(slots,schoolDays[day]);
    return RefreshIndicator(onRefresh:refresh,child:ListView(
      physics:const AlwaysScrollableScrollPhysics(),padding:const EdgeInsets.all(16),
      children:[
        Container(padding:const EdgeInsets.all(18),decoration:BoxDecoration(gradient:const LinearGradient(colors:[Color(0xFF071E3D),Color(0xFF16447A)]),borderRadius:BorderRadius.circular(20),border:Border.all(color:const Color(0xFFD4AF37))),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
          Text(widget.teacher?'جدول تدريسي الأسبوعي':'جدول حصصي الأسبوعي',style:const TextStyle(color:Colors.white,fontSize:22,fontWeight:FontWeight.bold)),
          const SizedBox(height:6),const Text('السبت – الخميس • توقيت اليمن',style:TextStyle(color:Color(0xFFF3D778))),
          if(loaded)Padding(padding:const EdgeInsets.only(top:12),child:Text('${slots.length} حصة أسبوعياً',style:const TextStyle(color:Colors.white,fontWeight:FontWeight.bold))),
        ])),
        const SizedBox(height:12),
        OutlinedButton.icon(onPressed:busy?null:refresh,icon:const Icon(Icons.refresh),label:const Text('تحديث الجدول')),
        if(busy)const LinearProgressIndicator(),
        if(error!=null)Padding(padding:const EdgeInsets.symmetric(vertical:8),child:Text(error!,style:TextStyle(color:Theme.of(context).colorScheme.error))),
        if(stale)const Text('آخر جدول مسترجع في هذه الجلسة؛ قد تكون المواعيد تغيرت.'),
        const SizedBox(height:8),
        Wrap(spacing:6,runSpacing:4,children:List.generate(schoolDays.length,(i)=>ChoiceChip(label:Text(schoolDayLabels[i]),selected:day==i,onSelected:(_)=>setState(()=>day=i)))),
        const SizedBox(height:16),
        if(loaded)Text('${schoolDayLabels[day]} • ${entries.length} حصص',style:Theme.of(context).textTheme.titleMedium),
        if(loaded&&entries.isEmpty)const Padding(padding:EdgeInsets.all(20),child:Center(child:Text('لا توجد حصص مجدولة لهذا اليوم'))),
        for(final slot in entries)Card(child:ListTile(
          leading:CircleAvatar(backgroundColor:const Color(0xFFE8EFF7),child:Text('${slot.period}',style:const TextStyle(color:Color(0xFF0B2D5B),fontWeight:FontWeight.bold))),
          title:Text(slot.subject,style:const TextStyle(fontWeight:FontWeight.bold)),
          subtitle:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[Text('${slot.grade} • ${slot.section}'),Text(slot.teacher),Text('${slot.start} – ${slot.end}',textDirection:TextDirection.ltr)]),
          isThreeLine:true,
        )),
        const SizedBox(height:12),
        const Text('يُعرض موعد البث الفعلي في تبويب البث المباشر. الجدول لا يشغّل الحصة تلقائياً.',style:TextStyle(color:Colors.black54)),
      ],
    ));
  }
}
