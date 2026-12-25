import 'dart:io';
import 'package:dio/dio.dart';
import 'package:file_picker/file_picker.dart';
import 'package:path/path.dart' as path;
import 'package:frontend/constants/api_constants.dart';
import 'package:frontend/constants/storage_constants.dart';
import 'package:frontend/services/api_service.dart';

class MediaFileService {
  final ApiService _apiService;
  MediaFileService(this._apiService);
  Dio get _dio => _apiService.dio;

  Future<Map<String, dynamic>> uploadAndSaveMediaFile({
    required File file, required int questionId, String? description,
  }) async {
    final size = await file.length();
    if (size == 0 || size > StorageConstants.maxVideoSize) {
      throw Exception('File must be between 1 byte and 50 MB');
    }
    final response = await _dio.post(
      '${ApiConstants.mediaFiles}/upload',
      data: FormData.fromMap({
        'file': await MultipartFile.fromFile(file.path, filename: path.basename(file.path)),
        'questionId': questionId.toString(),
        if (description != null) 'description': description,
      }),
      options: Options(contentType: 'multipart/form-data', sendTimeout: const Duration(minutes: 3),
          receiveTimeout: const Duration(minutes: 3)),
    );
    return Map<String,dynamic>.from(response.data as Map);
  }

  Future<String> uploadAvatar(File file) async {
    final size = await file.length();
    if (size == 0 || size > StorageConstants.maxAvatarSize) {
      throw Exception('Avatar must be between 1 byte and 5 MB');
    }
    final response = await _dio.post('/api/storage/avatar',
      data: FormData.fromMap({'file': await MultipartFile.fromFile(file.path, filename: path.basename(file.path))}),
      options: Options(contentType: 'multipart/form-data', sendTimeout: const Duration(minutes: 1),
          receiveTimeout: const Duration(minutes: 1)),
    );
    return response.data['avatarUrl'] as String;
  }

  Future<Map<String,dynamic>> uploadMediaFileFromPicker({required int questionId, String? description}) async {
    final result = await FilePicker.platform.pickFiles(type: FileType.custom,
      allowedExtensions: ['jpg','jpeg','png','gif','webp','mp4','webm','mp3','wav']);
    final filePath = result?.files.single.path;
    if (filePath == null) throw Exception('No file selected');
    return uploadAndSaveMediaFile(file: File(filePath),questionId:questionId,description:description);
  }

  Future<List<Map<String,dynamic>>> getMediaFilesByQuestionId(int questionId) async {
    final response = await _dio.get('${ApiConstants.mediaFiles}/question/$questionId');
    return (response.data as List).map((e) => Map<String,dynamic>.from(e as Map)).toList();
  }

  Future<void> deleteMediaFile(int mediaFileId, {String? fileUrl}) async {
    // The backend owns object deletion; never trust a client-supplied storage URL.
    await _dio.delete('${ApiConstants.mediaFiles}/$mediaFileId');
  }
  Future<void> deleteMediaFilesByQuestionId(int questionId) async {
    await _dio.delete('${ApiConstants.mediaFiles}/question/$questionId');
  }
}
