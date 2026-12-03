import 'dart:typed_data';
import 'package:flutter_test/flutter_test.dart';
import 'package:taiz_elearning_mobile/offline_books.dart';
Uint8List pdf(int size){final data=Uint8List(size);data.setAll(0,'%PDF-'.codeUnits);return data;}
void main(){
 test('valid books can be read without network and cleared at logout',(){
  final cache=OfflineBooks();final bytes=pdf(128);cache.add('one','كتاب',bytes);bytes[0]=0;
  expect(cache.books.single.bytes[0],37);expect(cache.usedBytes,128);
  cache.remove('one');expect(cache.usedBytes,0);cache.add('two','كتاب آخر',pdf(128));cache.clear();expect(cache.books,isEmpty);
 });
 test('invalid file and size limits rejected',(){
  final cache=OfflineBooks();expect(()=>cache.add('bad','bad',Uint8List(8)),throwsFormatException);
  expect(()=>cache.add('big','big',pdf(OfflineBooks.maxBookBytes+1)),throwsFormatException);
  for(var i=0;i<5;i++)cache.add('$i','book',pdf(OfflineBooks.maxBookBytes));
  expect(()=>cache.add('extra','extra',pdf(128)),throwsFormatException);
  expect(cache.books.length,5);
 });
}
