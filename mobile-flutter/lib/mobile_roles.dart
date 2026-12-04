const roleLabels=<String,String>{
 'student':'الطالب','lecturer':'المعلم','guardian':'ولي الأمر','school_principal':'مدير المدرسة',
 'supervisor':'الموجه التربوي','district_director':'إدارة المديرية','governorate_admin':'مكتب التربية والتعليم',
 'central_ops':'إدارة التعليم الإلكتروني','exam_committee':'لجنة الاختبارات','noc_soc_engineer':'الدعم الفني والعمليات',
};
const reportsRoles={'school_principal','supervisor','district_director','governorate_admin','central_ops'};
const examRoles={'lecturer','school_principal','governorate_admin','exam_committee'};
const centralRoles={'district_director','governorate_admin','central_ops'};
String normalizeMobileUsername(String input){
 var result=input.trim();
 for(var i=0;i<10;i++){result=result.replaceAll('٠١٢٣٤٥٦٧٨٩'[i],i.toString());}
 return result.replaceFirstMapped(RegExp(r'^(?:\+967|00967)(7\d{8})$'),(m)=>m.group(1)!);
}
String approvedApiBase(String configured){
 final value=configured.trim().replaceFirst(RegExp(r'/+$'),'');
 final uri=Uri.tryParse(value);
 if(uri==null||uri.scheme!='https'||uri.host.isEmpty||uri.userInfo.isNotEmpty||uri.hasQuery||uri.hasFragment)throw const FormatException('يلزم إعداد خادم HTTPS معتمد');
 return value=='https://taiz-edu-api.onrender.com'?value+'/api/v1':value;
}
const productionApi='https://taiz-edu-api.onrender.com/api/v1';
const isolatedDemoApi='https://taiz-education-v2-api-preview.onrender.com/api/v1';
bool isDemoUsername(String value)=>value=='demo.taiz'||value=='739386046';
String loginApiBase(String configured,String username){
 final base=approvedApiBase(configured);
 if(base==productionApi&&isDemoUsername(username))return isolatedDemoApi;
 return base;
}
