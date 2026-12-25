# Cloudflare R2 storage

New question images, audio, video and avatars use a private R2 bucket through the Spring Boot backend. The Flutter app no longer uses the Appwrite SDK. Existing Appwrite and external URLs remain readable; no Appwrite data is deleted. In the database, new files have stable references such as `r2://qnuquiz/media/42/<uuid>.png`, never expiring signed URLs.

## Setup
Set `S3_ENDPOINT`, `S3_ACCESS_KEY_ID`, `S3_SECRET_ACCESS_KEY`, `S3_BUCKET`, and `S3_REGION=auto` on the server (Render Environment or your local shell). See backend/.env.example for variable names. Do not add credentials to Dart, Gradle, Git, or logs. Use a dedicated R2 bucket and a bucket-scoped Object Read & Write API token in production. Do not enable public bucket access. A shared existing bucket works only if the account owner approves its use and the `qnuquiz/` namespace is reserved; permissions at the token level are still bucket-wide.

Stage the backend and new client together, then coordinate the upgrade before enabling production R2 uploads. Old APKs were written to consume ordinary HTTP URLs directly and do not contain the R2 reference resolver; forward compatibility with r2:// references is unverified and should not be assumed. Do not enable new writes while old clients must display the new media. The old app can still send legacy metadata during the transition. A deployment without R2 settings must not receive new uploads. Verify the production bucket is private and use a dedicated token/bucket. No bucket visibility settings were changed during QA. The API returns fresh signed GET URLs for registered references only: admins, question/exam owners, or students with their own attempt on a published active exam (submitted attempts may be reviewed after close). Drafts, unrelated teachers and students without an attempt are denied. Avatars remain visible to authenticated users for profiles and rankings. Question media upload/delete requires teacher ownership or admin authorization. Avatar replacement is committed before removal of the old R2 object. Legacy Appwrite objects are deliberately never removed.

## Legacy data
Existing URLs are preserved, not bulk-copied by this change. Before any production migration, inventory existing URLs through an authorized database export, download reachable Appwrite blobs, verify size/hash, upload to the reserved R2 namespace, verify readback, and update references in a transactional database migration with a manifest and backup. Do not delete originals. Some old links may already be inaccessible and need Appwrite administrative access. This is separate from enabling new uploads.

## Verification
Run `mvn test` with JDK 21 and `flutter pub get && flutter analyze && flutter test`. The focused R2 live test is opt-in (`QNUQUIZ_R2_LIVE_TEST=true` + the five server environment variables): it writes only a unique tiny PNG under `qnuquiz/media/999999999/`, verifies signed GET bytes/content type, deletes that object and verifies HTTP 404. Never log signed links. Test the question upload/delete and avatar routes against non-production data before deployment.

For local app testing, use flutter run --dart-define=API_BASE_URL=http://10.0.2.2:8080 on an Android emulator (or localhost on desktop). Start a local backend with a test DB and server-side R2 environment first.

## Local QA evidence (25 Dec 2026)
- JDK 21: new R2 focused suite, 4/4 passed (no skips): real R2 upload/signed GET/delete, actual JWT + H2 routes, draft/unrelated teacher/no-attempt denial, invalid media denial, rollback removing newly uploaded objects, avatar replacement and failed replacement preserving the old image.
- Backend full regression (H2 memory): the original e83c4e5 snapshot had exactly 22 failing/error test IDs (17 assertion failures, 5 context errors). The R2 branch had the identical 22 IDs; no new failures in the existing suite. These existing controller test issues are outside storage migration and must not be mistaken for a green whole backend suite.
- Flutter 3.35.7 (same as repository CI): strict flutter analyze reports no issues; 140/140 unit tests pass, including 5 focused R2 client tests.
- Legacy URLs are passed through, with no deletion or rewriting of Appwrite originals. Production legacy file availability has not been audited.

- Android debug APK built successfully with Flutter 3.35.7 / Gradle 8.12. Local artifact 164645701 bytes, SHA-256 1b741e05c7436cbac068efe12f5c22314d966d11ed48a62638bac38376beaca2. ZIP CRC and APK signature verified; exact R2 credential scan of APK entries returned zero. APK is not tracked in Git. No emulator/phone was connected, so device execution and production legacy media playback were not verified.
