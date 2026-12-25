class ApiConstants {
  // static const String baseUrl = 'http://localhost:8080';
  static const String baseUrl = String.fromEnvironment('API_BASE_URL', defaultValue: 'https://qnuquiz-bs3o.onrender.com');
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
