import 'package:flutter_test/flutter_test.dart';
import 'package:taiz_elearning_mobile/mobile_live.dart';
void main(){
 test('native media only permits secure WebSocket server endpoints',(){
  expect(trustedNativeMediaUri(Uri.parse('wss://media.example.org')),true);
  for(final url in ['ws://media.example.org','https://media.example.org','wss://user@media.example.org','wss://media.example.org/?token=secret','wss://media.example.org/#fragment','file:///tmp/room']){
   expect(trustedNativeMediaUri(Uri.parse(url)),false);
  }
 });
}
