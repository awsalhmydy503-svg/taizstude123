import 'package:flutter/material.dart';
import 'package:webview_flutter/webview_flutter.dart';

const donorPortalHost = 'frontend-aws-041c.vercel.app';
const donorPortalLogin = 'https://$donorPortalHost/login';

/// Do not pass native access tokens, passwords, or bridge messages into the web view.
bool isDonorPortalNavigationAllowed(String value) {
  final uri = Uri.tryParse(value);
  return uri != null && uri.scheme == 'https' && uri.host == donorPortalHost &&
      uri.userInfo.isEmpty && (!uri.hasPort || uri.port == 443);
}

void openDonorWebPortal(BuildContext context) {
  Navigator.of(context).push(MaterialPageRoute<void>(
    builder: (_) => const DonorWebPortal()));
}

class DonorWebPortal extends StatefulWidget {
  const DonorWebPortal({super.key});
  @override
  State<DonorWebPortal> createState() => _DonorWebPortalState();
}

class _DonorWebPortalState extends State<DonorWebPortal> {
  late final WebViewController _controller;
  int _progress = 0;
  String? _error;
  @override
  void initState() {
    super.initState();
    _controller = WebViewController()
      ..setJavaScriptMode(JavaScriptMode.unrestricted)
      ..setNavigationDelegate(NavigationDelegate(
        onNavigationRequest: (request) => isDonorPortalNavigationAllowed(request.url)
            ? NavigationDecision.navigate : NavigationDecision.prevent,
        onProgress: (progress) { if (mounted) setState(() => _progress=progress); },
        onPageStarted: (_) { if (mounted) setState(() => _error=null); },
        onWebResourceError: (error) {
          if (mounted && error.isForMainFrame == true) {
            setState(() => _error='تعذر فتح واجهة العرض. تحقق من الاتصال ثم أعد المحاولة.');
          }
        },
      ))
      ..loadRequest(Uri.parse(donorPortalLogin));
  }
  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('جميع بوابات المنصة — عرض الويب'),
      actions: [IconButton(tooltip:'إعادة تحميل', icon: const Icon(Icons.refresh), onPressed: () => _controller.reload())]),
    body: Column(children: [
      const Padding(padding: EdgeInsets.all(8), child: Text(
        'عرض متصل بالإنترنت. استخدم الحساب التجريبي فقط؛ تسجيل الدخول مستقل عن التطبيق.',
        textAlign: TextAlign.center)),
      if (_progress < 100) LinearProgressIndicator(value: _progress / 100),
      if (_error != null) Padding(padding: const EdgeInsets.all(8), child: Text(_error!)),
      Expanded(child: WebViewWidget(controller: _controller)),
    ]),
  );
}
