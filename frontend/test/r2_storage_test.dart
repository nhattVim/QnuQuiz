import 'dart:io';
import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:frontend/services/api_service.dart';
import 'package:frontend/services/media_file_service.dart';
import 'package:frontend/services/storage_url.dart';
import 'package:mocktail/mocktail.dart';

class MockApi extends Mock implements ApiService {}
class MockDio extends Mock implements Dio {}

void main() {
  late MockApi api;
  late MockDio dio;
  const ref = 'r2://qnuquiz/media/1/00000000-0000-0000-0000-000000000001.png';
  setUpAll(() { registerFallbackValue(Options()); });
  setUp(() { api=MockApi(); dio=MockDio(); when(()=>api.dio).thenReturn(dio); });
  test('legacy URL unchanged; no new server request', () async {
    const legacy='https://legacy.example.invalid/file.png';
    expect(await StorageUrl.resolve(legacy,apiService:api),legacy);
    verifyNever(()=>api.dio);
  });
  test('R2 resolves fresh GET URL using backend and durable ref', () async {
    const url='https://example.r2.cloudflarestorage.com/bucket/file?test=1';
    when(()=>dio.get('/api/storage/url',queryParameters:{'ref':ref})).thenAnswer((_) async =>
      Response(requestOptions:RequestOptions(path:'/api/storage/url'),data:{'url':url},statusCode:200));
    expect(await StorageUrl.resolve(ref,apiService:api),url);
    verify(()=>dio.get('/api/storage/url',queryParameters:{'ref':ref})).called(1);
  });
  test('reject non R2 signed destination',() async {
    when(()=>dio.get('/api/storage/url',queryParameters:{'ref':ref})).thenAnswer((_) async =>
      Response(requestOptions:RequestOptions(path:'dummy'),data:{'url':'https://untrusted.example/file'},statusCode:200));
    await expectLater(StorageUrl.resolve(ref,apiService:api),throwsStateError);
  });
  test('multipart media goes only to authenticated backend',() async {
    final dir=await Directory.systemTemp.createTemp('qnuquiz-r2-qa');
    try {
      final file=await File('${dir.path}/sample.png').writeAsBytes([1,2,3]);
      when(()=>dio.post('/api/media-files/upload',data:any(named:'data'),options:any(named:'options'))).thenAnswer((invocation) async {
        final form=invocation.namedArguments[#data] as FormData;
        expect(Map<String,String>.fromEntries(form.fields)['questionId'],'1');
        expect(form.files.single.key,'file');
        expect(form.files.single.value.filename,'sample.png');
        return Response(requestOptions:RequestOptions(path:'dummy'),data:{'id':1,'fileUrl':ref},statusCode:201);
      });
      final result=await MediaFileService(api).uploadAndSaveMediaFile(file:file,questionId:1);
      expect(result['fileUrl'],ref);
    } finally { await dir.delete(recursive:true); }
  });
  test('delete delegates only ID, never trusts a supplied fileUrl',() async {
    when(()=>dio.delete('/api/media-files/1')).thenAnswer((_)async=>Response(requestOptions:RequestOptions(path:'dummy'),statusCode:204));
    await MediaFileService(api).deleteMediaFile(1,fileUrl:'https://legacy.invalid/');
    verify(()=>dio.delete('/api/media-files/1')).called(1);
  });
}
