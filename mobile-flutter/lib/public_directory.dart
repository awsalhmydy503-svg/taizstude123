import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

class PublicDirectory extends StatefulWidget {
  final String apiBase;
  final http.Client? client;
  const PublicDirectory({super.key, required this.apiBase, this.client});

  @override
  State<PublicDirectory> createState() => _PublicDirectoryState();
}

class _PublicDirectoryState extends State<PublicDirectory> {
  late final http.Client _client = widget.client ?? http.Client();
  List<Map<String, dynamic>> _schools = [];
  Map<String, String> _districts = {};
  String _query = '', _district = '';
  bool _busy = true;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    if (widget.client == null) _client.close();
    super.dispose();
  }

  Future<List<Map<String, dynamic>>> _read(String path) async {
    final response = await _client.get(Uri.parse('${widget.apiBase}$path')).timeout(const Duration(seconds: 20));
    if (response.statusCode != 200) throw const FormatException();
    return (jsonDecode(utf8.decode(response.bodyBytes)) as List).cast<Map<String, dynamic>>();
  }

  Future<void> _load() async {
    setState(() { _busy = true; _error = null; });
    try {
      final lists = await Future.wait([_read('/districts'), _read('/schools')]);
      if (!mounted) return;
      final districts = {for (final row in lists[0]) row['id'] as String: row['nameAr'] as String};
      final schools = lists[1].where((row) => row['status'] == 'active').toList();
      setState(() { _districts = districts; _schools = schools; });
    } catch (_) {
      if (mounted) setState(() => _error = 'تعذّر تحميل الدليل. تحقق من اتصالك ثم أعد المحاولة.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final term = _query.trim().toLowerCase();
    final schools = _schools.where((s) => (_district.isEmpty || s['districtId'] == _district) &&
      [s['nameAr'], s['ministryCode']].any((v) => v is String && v.toLowerCase().contains(term))).toList();
    return Scaffold(appBar: AppBar(title: const Text('دليل المدارس')), body: SafeArea(
      child: _busy ? const Center(child: CircularProgressIndicator()) :
        _error != null ? Center(child: Padding(padding: const EdgeInsets.all(20), child: Column(
          mainAxisSize: MainAxisSize.min, children: [Text(_error!), TextButton(onPressed: _load, child: const Text('إعادة المحاولة'))],
        ))) : ListView.builder(padding: const EdgeInsets.all(16), itemCount: schools.length + 1, itemBuilder: (context, index) {
          if (index == 0) return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            DropdownButtonFormField<String>(initialValue: _district, isExpanded: true,
              decoration: const InputDecoration(labelText: 'المديرية'),
              items: [const DropdownMenuItem(value: '', child: Text('جميع المديريات')),
                for (final entry in _districts.entries) DropdownMenuItem(value: entry.key, child: Text(entry.value))],
              onChanged: (v) => setState(() => _district = v ?? '')),
            const SizedBox(height: 12),
            TextField(decoration: const InputDecoration(labelText: 'اسم المدرسة أو الرمز الوزاري', prefixIcon: Icon(Icons.search)),
              onChanged: (v) => setState(() => _query = v)),
            Padding(padding: const EdgeInsets.symmetric(vertical: 16), child:
              Text(schools.isEmpty ? 'لا توجد مدارس مطابقة.' : 'المدارس المطابقة (${schools.length})')),
          ]);
          final school = schools[index - 1];
          return Card(margin: const EdgeInsets.only(bottom: 8), child: ListTile(
            leading: const Icon(Icons.school_outlined), title: Text(school['nameAr'] ?? ''),
            subtitle: Text([_districts[school['districtId']], school['ministryCode']].whereType<String>().join(' • ')),
          ));
        }),
    ));
  }
}
