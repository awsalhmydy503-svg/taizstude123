import 'dart:typed_data';

/// Session-scoped cache. No credentials or private school files are persisted.
class OfflineBook {
  final String id;
  final String title;
  final Uint8List bytes;
  OfflineBook(this.id, this.title, Uint8List data) : bytes = Uint8List.fromList(data);
}
class OfflineBooks {
  static const maxBookBytes = 5 * 1024 * 1024;
  static const maxTotalBytes = 25 * 1024 * 1024;
  final Map<String, OfflineBook> _books = {};
  Iterable<OfflineBook> get books => _books.values;
  int get usedBytes => _books.values.fold(0, (total, b) => total + b.bytes.length);
  bool contains(String id) => _books.containsKey(id);
  void add(String id, String title, Uint8List data) {
    if (data.length < 5 || data.length > maxBookBytes ||
        String.fromCharCodes(data.take(5)) != '%PDF-') {
      throw const FormatException('ملف PDF غير صالح أو يتجاوز 5 ميجابايت');
    }
    if (usedBytes - (_books[id]?.bytes.length ?? 0) + data.length > maxTotalBytes) {
      throw const FormatException('امتلأت مساحة القراءة المؤقتة؛ احذف كتاباً أولاً');
    }
    _books[id] = OfflineBook(id, title, data);
  }
  void remove(String id) => _books.remove(id);
  void clear() => _books.clear();
}
