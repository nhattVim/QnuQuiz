import 'package:frontend/services/api_service.dart';

/// Database references are durable; download URLs are short-lived and never persisted.
class StorageUrl {
  static bool isR2(String? value) => value?.startsWith('r2://') ?? false;

  static Future<String> resolve(String value, {ApiService? apiService}) async {
    if (!isR2(value)) return value; // Legacy Appwrite/external URLs remain readable.
    final response = await (apiService ?? ApiService()).dio.get(
      '/api/storage/url',
      queryParameters: {'ref': value},
    );
    final result = response.data['url'] as String;
    final uri = Uri.parse(result);
    if (uri.scheme != 'https' || !uri.host.endsWith('.r2.cloudflarestorage.com')) {
      throw StateError('Invalid media download URL');
    }
    return result;
  }
}
