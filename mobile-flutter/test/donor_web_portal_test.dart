import 'package:flutter_test/flutter_test.dart';
import 'package:taiz_elearning_mobile/donor_web_portal.dart';
import 'package:taiz_elearning_mobile/mobile_roles.dart';

void main() {
  test('donor web view permits only the official HTTPS portal', () {
    expect(isDonorPortalNavigationAllowed(donorPortalLogin), isTrue);
    expect(isDonorPortalNavigationAllowed('https://frontend-aws-041c.vercel.app/dashboard/student'), isTrue);
    for (final url in [
      'http://frontend-aws-041c.vercel.app/login',
      'https://frontend-aws-041c.vercel.app.evil.example/login',
      'https://evil.example/login',
      'https://frontend-aws-041c.vercel.app:8443/login',
      'https://user@frontend-aws-041c.vercel.app/login',
      'javascript:alert(1)', 'file:///tmp/page',
    ]) {
      expect(isDonorPortalNavigationAllowed(url), isFalse, reason:url);
    }
  });

  test('ten supported roles retain isolated demo routing', () {
    expect({'student', ...mobileRoles.keys}.length, 10);
    for (final username in ['739386046','demo.taiz']) {
      expect(taizLoginApi(taizProductionApi, username), taizPreviewApi);
      expect(taizLoginApi(taizPreviewApi, username), taizPreviewApi);
    }
    expect(taizLoginApi(taizProductionApi,'normal.account'), taizProductionApi);
  });
}
