import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';
import 'package:cryptography/cryptography.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:path_provider/path_provider.dart';
import 'offline_books.dart';

/// Encrypted, account-scoped snapshot. Open only after online authentication.
class BookVault {
  final File file;
  final SecretKey key;
  final String scope;
  static final cipher=AesGcm.with256bits();
  static const maxEncodedBytes=36*1024*1024;
  BookVault(this.file,this.key,this.scope);

  static Future<BookVault> open(String apiBase,String accountId,String schoolId) async {
    if(accountId.isEmpty||schoolId.isEmpty)throw const FormatException('هوية الحساب أو المدرسة غير متاحة');
    final hash=await Sha256().hash(utf8.encode(jsonEncode([apiBase,accountId,schoolId])));
    final scope=hash.bytes.map((b)=>b.toRadixString(16).padLeft(2,'0')).join();
    final directory=await getApplicationSupportDirectory();
    final folder=Directory('${directory.path}/taiz_books_v2');
    await folder.create(recursive:true);
    final file=File('${folder.path}/$scope.vault');
    const storage=FlutterSecureStorage();
    final name='taiz_books_key_$scope';
    final stored=await storage.read(key:name);
    SecretKey key;
    if(stored==null){
      key=await cipher.newSecretKey();
      await storage.write(key:name,value:base64Encode(await key.extractBytes()));
    }else{
      final bytes=base64Decode(stored);
      if(bytes.length!=32)throw const FormatException('مفتاح التخزين غير صالح');
      key=SecretKey(bytes);
    }
    return BookVault(file,key,scope);
  }
  List<int> get aad=>utf8.encode('taiz-books-v2:$scope');

  Future<void> save(OfflineBooks books) async {
    final plain=utf8.encode(jsonEncode(books.books.map((b)=>{'id':b.id,'title':b.title,'pdf':base64Encode(b.bytes)}).toList()));
    if(plain.length>maxEncodedBytes)throw const FormatException('تجاوز حجم التخزين');
    final box=await cipher.encrypt(plain,secretKey:key,aad:aad);
    final tmp=File('${file.path}.tmp');
    try{
      await tmp.writeAsBytes(box.concatenation(),flush:true);
      await tmp.rename(file.path);
    }finally{if(await tmp.exists())await tmp.delete();}
  }
  Future<OfflineBooks> restore(Set<String> allowed) async {
    final result=OfflineBooks();
    if(!await file.exists())return result;
    if(await file.length()>maxEncodedBytes+64)throw const FormatException('ملف التخزين غير صالح');
    final bytes=await file.readAsBytes();
    final box=SecretBox.fromConcatenation(bytes,nonceLength:12,macLength:16);
    final plain=await cipher.decrypt(box,secretKey:key,aad:aad);
    final items=jsonDecode(utf8.decode(plain)) as List;
    if(items.length>5000)throw const FormatException('ملف التخزين غير صالح');
    for(final item in items){
      final b=item as Map<String,dynamic>;
      final id=b['id'] as String;
      if(allowed.contains(id))result.add(id,b['title'] as String,Uint8List.fromList(base64Decode(b['pdf'] as String)));
    }
    return result;
  }
  Future<void> clear() async {
    if(await file.exists())await file.delete();
    final tmp=File('${file.path}.tmp');
    if(await tmp.exists())await tmp.delete();
  }
}
