import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

const guardianRelationships = {'father':'أب','mother':'أم','legal_guardian':'ولي أمر شرعي'};
bool validGuardianLink(String number, String relationship) =>
    number.trim().isNotEmpty && number.trim().length <= 50 && guardianRelationships.containsKey(relationship);

class MobileGuardian extends StatefulWidget {
  final String apiBase, token;
  final http.Client? client;
  const MobileGuardian({super.key, required this.apiBase, required this.token, this.client});
  @override
  State<MobileGuardian> createState() => _MobileGuardianState();
}

class _MobileGuardianState extends State<MobileGuardian> {
  late final http.Client _client = widget.client ?? http.Client();
  final _number = TextEditingController();
  List<Map<String,dynamic>> _children = [];
  String? _selected, _error, _notice;
  String _relationship = 'father';
  bool _loading = false, _sending = false, _ready = false;
  static const _blue = Color(0xFF2457A7);
  static const _green = Color(0xFF15966B);

  @override
  void initState() { super.initState(); _load(); }
  @override
  void dispose() { _number.dispose(); if(widget.client==null) _client.close(); super.dispose(); }

  Future<http.Response> _request(String method, String path, [Map<String,dynamic>? body]) async {
    final request = http.Request(method, Uri.parse(widget.apiBase+path))
      ..followRedirects = false
      ..headers['Authorization'] = 'Bearer '+widget.token;
    if (body != null) {
      request.headers['Content-Type'] = 'application/json';
      request.body = jsonEncode(body);
    }
    return _client.send(request).then(http.Response.fromStream).timeout(const Duration(seconds:20));
  }

  Future<void> _load() async {
    if (_loading || _sending) return;
    setState(() { _loading=true; _ready=false; _children=[]; _error=null; });
    try {
      final r = await _request('GET','/guardians/my-children');
      if (!mounted) return;
      if(r.statusCode != 200) {
        setState(()=>_error = r.statusCode==401 || r.statusCode==403
          ? 'انتهت صلاحية الوصول. أعد تسجيل الدخول.' : 'تعذر تحميل بيانات الأبناء.');
        return;
      }
      final raw = jsonDecode(utf8.decode(r.bodyBytes));
      if(raw is! List || raw.any((v)=>v is! Map<String,dynamic> || v['student_id'] is! String)) {
        throw const FormatException('Unexpected child records');
      }
      final rows = raw.cast<Map<String,dynamic>>();
      setState(() {
        _children=rows; _ready=true;
        if(!rows.any((v)=>v['student_id']==_selected)) _selected=null;
      });
    } catch (_) {
      if(mounted) setState(()=>_error='تعذر الاتصال أو قراءة بيانات الأبناء.');
    } finally {
      if(mounted) setState(()=>_loading=false);
    }
  }

  Future<void> _link() async {
    if(!_ready || _loading || _sending || !validGuardianLink(_number.text,_relationship)) return;
    setState(() { _sending=true; _notice=null; _error=null; });
    try {
      final r = await _request('POST','/guardians/links', {
        'studentNumber':_number.text.trim(), 'relationshipType':_relationship,
      });
      if(!mounted) return;
      if(r.statusCode==401 || r.statusCode==403) {
        setState(() { _ready=false; _children=[]; _selected=null; _error='انتهت صلاحية الوصول. أعد تسجيل الدخول.'; });
        return;
      }
      final raw = jsonDecode(utf8.decode(r.bodyBytes));
      if(r.statusCode<200 || r.statusCode>=300) {
        setState(()=>_error=raw is Map && raw['message_ar'] is String ? raw['message_ar'] as String : 'تعذر إرسال الطلب.');
        return;
      }
      setState(() {
        _notice=raw is Map && raw['message_ar'] is String ? raw['message_ar'] as String : 'تم إرسال الطلب للتحقق من المدرسة.';
        _number.clear();
      });
    } catch (_) {
      if(mounted) setState(()=>_error='تعذر تأكيد الطلب. تحقق من المدرسة قبل إعادة الإرسال.');
    } finally {
      if(mounted) setState(()=>_sending=false);
    }
  }

  String _value(dynamic v) => v is String || v is num ? v.toString() : '—';
  List<Map<String,dynamic>> _records(dynamic v) => v is List ? v.whereType<Map<String,dynamic>>().toList() : [];
  Widget _panel(String title, IconData icon, List<Widget> children) => Card(child: Padding(
    padding: const EdgeInsets.all(16), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children:[
      Row(children:[Icon(icon,color:_blue),const SizedBox(width:8),Expanded(child:Text(title,style:Theme.of(context).textTheme.titleMedium))]),
      const SizedBox(height:12), ...children,
    ]),
  ));

  Widget _record(String title, String detail, {String? note}) => Padding(
    padding: const EdgeInsets.only(bottom:10), child: ListTile(
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
      tileColor: const Color(0xFFF3F5F8),
      title: Text(title,style:const TextStyle(fontWeight:FontWeight.w700)),
      subtitle: Text(note==null?detail:'$detail\n$note'),
    ));

  @override
  Widget build(BuildContext context) {
    Map<String,dynamic>? selected;
    for(final child in _children) { if(child['student_id']==_selected) selected=child; }
    final child=selected;
    final grades=_records(child?['published_grades']);
    final homework=_records(child?['homework']);
    final practice=_records(child?['practice']);
    return RefreshIndicator(onRefresh:_load,child:ListView(
      physics:const AlwaysScrollableScrollPhysics(),padding:const EdgeInsets.all(16),
      children:[
        Text('متابعة الأبناء',style:Theme.of(context).textTheme.headlineSmall),
        const Text('البيانات الموثقة لدى المدرسة فقط'),
        const SizedBox(height:12),
        if(_loading)const LinearProgressIndicator(),
        if(_error!=null) Padding(padding:const EdgeInsets.only(bottom:12),child:Text(_error!,style:const TextStyle(color:Color(0xFFB3261E)))),
        if(_notice!=null) Padding(padding:const EdgeInsets.only(bottom:12),child:Text(_notice!,style:const TextStyle(color:Color(0xFF08704D)))),
        OutlinedButton.icon(onPressed:_loading||_sending?null:_load,icon:const Icon(Icons.refresh_rounded),label:const Text('تحديث بيانات الأبناء')),
        if(_ready && _children.isEmpty)const Padding(padding:EdgeInsets.all(12),child:Text('لا توجد روابط موثقة حالياً.')),
        for(final row in _children) Padding(padding:const EdgeInsets.only(top:10),child:Card(child:ListTile(
          selected:_selected==row['student_id'],selectedColor:_blue,
          leading:const CircleAvatar(backgroundColor:Color(0xFFEAF1FC),child:Icon(Icons.school_rounded,color:_blue)),
          title:Text(_value(row['full_name_ar']),style:const TextStyle(fontWeight:FontWeight.w700)),
          subtitle:Text(_value(row['school_name_ar'])+' • '+_value(row['grade_name_ar'])),
          trailing:const Icon(Icons.chevron_left_rounded),
          onTap:()=>setState(()=>_selected=row['student_id'] as String),
        ))),
        if(_ready && child!=null)...[
          const SizedBox(height:16),
          _panel('الحضور المدرسي',Icons.calendar_month_rounded,[
            Text(_value(child['attended_lessons_count']),style:const TextStyle(fontSize:30,fontWeight:FontWeight.w800,color:_green)),
            const Text('الحصص المسجلة بحالة حاضر خلال العام الحالي'),
          ]),
          const SizedBox(height:12),
          _panel('النتائج المنشورة',Icons.emoji_events_rounded,[
            if(grades.isEmpty)const Text('لا توجد نتائج منشورة معروضة.'),
            for(final g in grades)_record(_value(g['exam_title_ar']),_value(g['final_score'])+' / '+_value(g['total_marks'])),
          ]),
          const SizedBox(height:12),
          _panel('الواجبات المنزلية',Icons.assignment_rounded,[
            if(homework.isEmpty)const Text('لا توجد واجبات معروضة.'),
            for(final h in homework)_record(_value(h['title'])+' — '+_value(h['subject']),
              const {'graded':'تم التصحيح','submitted':'تم التسليم','overdue':'انتهى الموعد دون تسليم','open':'متاح للتسليم'}[h['status']]??'الحالة غير متاحة',
              note:[if(h['score'] is num) _value(h['score'])+' / '+_value(h['max_score']),if(h['feedback'] is String) _value(h['feedback'])].join(' • ')),
          ]),
          const SizedBox(height:12),
          _panel('نتائج التدريبات غير الرسمية',Icons.insights_rounded,[
            if(practice.isEmpty)const Text('لا توجد تدريبات معروضة.'),
            for(final p in practice)_record(_value(p['title'])+' — '+_value(p['subject']),_value(p['score'])+' / '+_value(p['total'])),
          ]),
        ],
        const SizedBox(height:16),
        _panel('ربط ابن أو ابنة',Icons.person_add_alt_1_rounded,[
          const Text('يرسل الطلب إلى المدرسة للتحقق والاعتماد.'),
          const SizedBox(height:12),
          TextField(controller:_number,enabled:_ready&&!_sending,maxLength:50,
            onChanged:(_)=>setState((){}),decoration:const InputDecoration(labelText:'الرقم المدرسي للطالب')),
          const SizedBox(height:8),
          DropdownButtonFormField<String>(initialValue:_relationship,
            decoration:const InputDecoration(labelText:'صلة القرابة'),
            items:guardianRelationships.entries.map((e)=>DropdownMenuItem(value:e.key,child:Text(e.value))).toList(),
            onChanged:_ready&&!_sending?(v)=>setState(()=>_relationship=v!):null),
          const SizedBox(height:12),
          SizedBox(width:double.infinity,child:FilledButton.icon(
            onPressed:_ready&&!_sending&&validGuardianLink(_number.text,_relationship)?_link:null,
            icon:const Icon(Icons.send_rounded),label:Text(_sending?'جارٍ الإرسال...':'إرسال طلب التحقق للمدرسة'))),
        ]),
      ],
    ));
  }
}
