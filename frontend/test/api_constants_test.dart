import 'package:flutter_test/flutter_test.dart';
import 'package:frontend/constants/api_constants.dart';
import 'package:frontend/services/api_service.dart';

void main() {
  test('backend URL comes from the build environment, with no fallback', () {
    const configured = String.fromEnvironment('API_BASE_URL');
    if (configured.isEmpty) {
      expect(() => ApiService(), throwsStateError);
    } else {
      final expected = configured.replaceFirst(RegExp(r'/+$'), '');
      final dio = ApiService().dio;
      addTearDown(dio.close);
      expect(ApiConstants.baseUrl, expected);
      expect(dio.options.baseUrl, expected);
    }
  });
}
