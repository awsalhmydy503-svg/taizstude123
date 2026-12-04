import 'package:flutter_test/flutter_test.dart';
import 'package:taiz_elearning_mobile/mobile_timetable.dart';

Map<String,dynamic> row(int period,{String day='saturday',String start='08:00:00',String end='08:45:00'}) => {
  'id':'slot-$period','day_of_week':day,'period_number':period,'start_time':start,'end_time':end,
  'course_title_ar':'الرياضيات','teacher_name_ar':'معلم','section_name':'أ','grade_name_ar':'الأول',
};
void main(){
 test('Yemen local weekday is independent of device timezone',(){
   expect(yemenWeekday(DateTime.utc(2026,12,4,21)),DateTime.saturday);
   expect(yemenWeekday(DateTime.utc(2026,12,5,20,59)),DateTime.saturday);
 });
 test('parse valid schedule and legacy eighth period',(){
   final slot=TimetableSlot.fromJson(row(8,start:'14:00:00',end:'14:45:00'));
   expect(slot.start,'14:00');expect(slot.end,'14:45');expect(slot.period,8);
 });
 test('invalid day, time or period rejected',(){
   expect(()=>TimetableSlot.fromJson(row(1,day:'friday')),throwsFormatException);
   expect(()=>TimetableSlot.fromJson(row(1,start:'25:00')),throwsFormatException);
   expect(()=>TimetableSlot.fromJson(row(1,start:'09:00',end:'08:00')),throwsFormatException);
   expect(()=>TimetableSlot.fromJson(row(9)),throwsFormatException);
 });
 test('filter and sort lessons by day and period',(){
   final slots=[TimetableSlot.fromJson(row(3,start:'09:30',end:'10:15')),TimetableSlot.fromJson(row(1)),TimetableSlot.fromJson(row(2,day:'sunday'))];
   expect(slotsForDay(slots,'saturday').map((s)=>s.period),[1,3]);
   expect(slotsForDay(slots,'monday'),isEmpty);
 });
}
