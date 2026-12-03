import 'dart:io';
import 'dart:typed_data';
import 'package:cryptography/cryptography.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:taiz_elearning_mobile/book_vault.dart';
import 'package:taiz_elearning_mobile/offline_books.dart';
void main(){
 test('encrypted snapshot restores only allowed books and rejects wrong scope',() async{
  final dir=await Directory.systemTemp.createTemp('taiz-vault-test');
  try{
   final key=await BookVault.cipher.newSecretKey();
   final file=File('${dir.path}/test.vault');
   final vault=BookVault(file,key,'account-a');
   final books=OfflineBooks();
   books.add('a','كتاب أول',Uint8List.fromList('%PDF-first'.codeUnits));
   books.add('b','كتاب ثان',Uint8List.fromList('%PDF-second'.codeUnits));
   await vault.save(books);
   final restored=await BookVault(file,key,'account-a').restore({'a'});
   expect(restored.books.single.id,'a');
   expect(restored.books.single.bytes,books.books.first.bytes);
   await expectLater(BookVault(file,key,'account-b').restore({'a'}),throwsA(anything));
   final wrong=await BookVault.cipher.newSecretKey();
   await expectLater(BookVault(file,wrong,'account-a').restore({'a'}),throwsA(anything));
   final damaged=await file.readAsBytes();damaged[20]^=1;await file.writeAsBytes(damaged);
   await expectLater(vault.restore({'a'}),throwsA(anything));
   await vault.clear();expect(await file.exists(),isFalse);
  }finally{await dir.delete(recursive:true);}
 });
}
