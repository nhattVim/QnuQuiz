class ApiConstants {
  static String get baseUrl {
    const value = String.fromEnvironment('API_BASE_URL');
    final uri = Uri.tryParse(value);
    if (uri == null ||
        !uri.hasAuthority ||
        uri.host.isEmpty ||
        (uri.scheme != 'https' && uri.scheme != 'http') ||
        uri.hasQuery ||
        uri.hasFragment ||
        uri.userInfo.isNotEmpty) {
      throw StateError(
        'Set API_BASE_URL using --dart-define when building QnuQuiz.',
      );
    }
    return value.replaceFirst(RegExp(r'/+$'), '');
  }

  static const String health = '/actuator/health';
  static const String auth = '/api/auth';
  static const String users = '/api/users';
  static const String exams = '/api/exams';
  static const String questions = '/api/questions';
  static const String students = '/api/students';
  static const String teachers = '/api/teachers';
  static const String analytics = '/api/analytics';
  static const String feedbacks = '/api/feedbacks';
  static const String notifications = '/api/notifications';
  static const String announcements = '/api/announcements';
  static const String mediaFiles = '/api/media-files';
  static const String faqs = '/api/faqs';
}
