import 'dart:convert';
import 'dart:io';
import 'package:cryptography/cryptography.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:path_provider/path_provider.dart';

class HomeworkDraftStore {
  final File file;
  final SecretKey key;
  final String scope;
  static final cipher=AesGcm.with256bits();
  static const maxDrafts=30;
  static const maxBytes=1024*1024;
  HomeworkDraftStore(this.file,this.key,this.scope);
  static Future<HomeworkDraftStore> open(String api,String user,String school) async {
    if(user.isEmpty||school.isEmpty)throw const FormatException('هوية الحساب غير متاحة');
    final h=await Sha256().hash(utf8.encode(jsonEncode([api,user,school])));
    final scope=h.bytes.map((b)=>b.toRadixString(16).padLeft(2,'0')).join();
    final dir=Directory('${(await getApplicationSupportDirectory()).path}/taiz_homework_v1');
    await dir.create(recursive:true);
    const storage=FlutterSecureStorage();
    final name='taiz_homework_key_$scope';
    final saved=await storage.read(key:name);
    final SecretKey key;
    if(saved==null){
      key=await cipher.newSecretKey();
      await storage.write(key:name,value:base64Encode(await key.extractBytes()));
    }else{
      final bytes=base64Decode(saved);
      if(bytes.length!=32)throw const FormatException('مفتاح غير صالح');
      key=SecretKey(bytes);
    }
    return HomeworkDraftStore(File('${dir.path}/$scope.vault'),key,scope);
  }
  List<int> get aad=>utf8.encode('taiz-homework-v1:$scope');
  static void validate(Map<String,String> drafts){
    if(drafts.length>maxDrafts||drafts.entries.any((e)=>e.key.length>64||e.value.length>8000))
      throw const FormatException('الحد 30 مسودة و8000 حرف لكل واجب');
  }
  Future<void> save(Map<String,String> drafts) async{
    validate(drafts);
    final plain=utf8.encode(jsonEncode(drafts));
    if(plain.length>maxBytes)throw const FormatException('تجاوز حجم المسودات');
    final encrypted=await cipher.encrypt(plain,secretKey:key,aad:aad);
    final tmp=File('${file.path}.tmp');
    try{await tmp.writeAsBytes(encrypted.concatenation(),flush:true);await tmp.rename(file.path);}
    finally{if(await tmp.exists())await tmp.delete();}
  }
  Future<Map<String,String>> restore(Set<String> allowed) async{
    if(!await file.exists())return {};
    if(await file.length()>maxBytes+64)throw const FormatException('ملف مسودات غير صالح');
    final box=SecretBox.fromConcatenation(await file.readAsBytes(),nonceLength:12,macLength:16);
    final plain=await cipher.decrypt(box,secretKey:key,aad:aad);
    final decoded=(jsonDecode(utf8.decode(plain)) as Map).cast<String,String>();
    validate(decoded);
    return Map.fromEntries(decoded.entries.where((e)=>allowed.contains(e.key)));
  }
  Future<void> clear() async{
    if(await file.exists())await file.delete();
    final tmp=File('${file.path}.tmp');
    if(await tmp.exists())await tmp.delete();
  }
}
