# Upstream notices

aBiliAuth is distributed under GPL-3.0-only. The full license is in LICENSE.

BiliPai: https://github.com/jay3-yy/BiliPai
Pinned commit: 1df2f37e78d8c64a4238fecf0f6eb38934241d8b
Copyright remains with the original BiliPai contributors.

Adapted files:
- core-data/.../core/network/AppSignUtils.kt -> app/.../network/AppSignUtils.kt
- app/.../feature/login/LoginAppAuthPolicy.kt -> app/.../login/LoginAppAuthPolicy.kt
- app/.../feature/login/PiliPlusLoginIdentityStore.kt -> app/.../login/IdentityStore.kt
- app/.../feature/login/PiliPlusLoginIdentityPolicy.kt -> app/.../login/Identity.kt
- app/.../feature/login/BiliPaiTransferCrypto.kt -> app/.../transfer/BiliPaiTransferCrypto.kt
- app/.../feature/login/BiliPaiTransferChunks.kt -> app/.../transfer/BiliPaiTransferChunks.kt
- app/.../feature/login/QrTransferModels.kt -> app/.../transfer/TransferModels.kt (account transport subset)

LoginEngine, CredentialImport and CaptchaActivity implement the Kotlin integration using the upstream Passport contracts. UI, persistence and account orchestration are aBiliAuth implementations. Account data is never read from BiliPai's private application directory.

PiliPlus: https://github.com/bggRGjQaUbCoE/PiliPlus
Pinned commit: 217fb54f51f6764176319bbdedab2a7522d75401
Design/protocol references: lib/pages/login/controller.dart, lib/http/login.dart,
lib/utils/accounts.dart, lib/utils/accounts/account.dart.
No Flutter/Dart source is included in this Android application.

Changes include: independent application package, Material 2 interface, store-only login,
per-login network sessions, multi-platform credentials, plaintext atomic persistence with a legacy encrypted reader,
desktop WebView capture, and account-only transfer reception.

Third-party libraries keep their own licenses. Their Maven coordinates are in app/build.gradle.kts.

0.2.1 additionally adapts BiliPai OfficialQrAuthorizationService.kt, BilibiliLoginQr.kt and TvQrConfirmationPolicy.kt at the same pinned commit. Endpoint sequence and signed form fields are retained. Changes: selected-account callback, complete credential matching, multi-platform signing dispatch, concise messages, and a Retrofit JSON adapter.

Binary Eye source integration (0.2.3)
Repository: https://github.com/markusfisch/BinaryEye
Commit: f04caa75ec682974d32dbd5c24215121a9a35fea
Copyright (c) Markus Fisch. MIT license: third_party/binaryeye/LICENSE.
BinaryEyeDecoder adapts CameraActivity.analyzeImage and ReaderOptions. CameraX preview/lifecycle binding follows the same CameraActivity implementation. The exact upstream CameraActivity is retained at third_party/binaryeye/CameraActivity.kt.upstream. Adaptations: full-frame QR scanning, local Activity result, MD2 controls; preferences, history, network forwarding and automatic URL actions omitted.
ZXing-C++ Android wrapper: com.github.markusfisch:zxing-cpp:v3.0.2.0, Apache-2.0. This compatible version is pinned for compileSdk 35. No Binary Eye installation is required.

Compatibility fix:
ZXing-C++ Android dependency pinned to v3.0.2.0.
Repository: https://github.com/markusfisch/zxing-cpp
Tag object: b1aa062d05c4168afa65ae10f1b63676224b32c9
QR enum adapted to BarcodeFormat.QR_CODE.
Binary Eye source integration remains unchanged.

0.3.0: browser window/callback integration and credential selection are aBiliAuth integration code. BiliPai login, CAPTCHA, password risk verification and OfficialQrAuthorizationService request sequence are retained; Binary Eye decoder provenance and license above remain applicable.

0.4.0: MD2 account center, field/JSON credential editor, optional offline import, QQ page control assist and credential merge fixes are aBiliAuth code. Network connection pools are shared; Cookie jars remain per login. LoginEngine, captcha/risk protocols, transfer crypto and official QR authorization protocol files are unchanged. Coil Compose 2.7.0 (Apache-2.0, https://github.com/coil-kt/coil) loads account avatars.

0.4.1: account list, grouped add flow, credential tabs, dedicated backup screen and QR authorization selection/confirmation UI are aBiliAuth code using Compose Material 2. UI style reference only: https://github.com/iqonli/ezBPM at 525f047ca408b6c8641aa17ed09add84615d705e (system Material toolbar, lists and buttons). No ezBPM source or resources were copied. All pinned protocol adaptations and third-party licenses above are retained unchanged.


0.4.3 UI refinement
The account-detail navigation, cookie status controls, credential action layout, stable WEB session labels, floating messages, export dialog behavior and WebView controls are aBiliAuth UI changes. MusicCardX was consulted as a visual reference for short bottom messages; no Flutter/Dart source, assets or dependencies were copied. Login, signing, CAPTCHA/risk, authorization and persistence protocols were not rewritten.

Android applicationId changes from io.github.iqonli.abiliauth to com.iqonli.abiliauth. The Kotlin namespace and source package remain io.github.iqonli.abiliauth. The account JSON and backup schemas remain unchanged. Android treats the new applicationId as a separate app; users can move data through the existing public JSON backup/restore flow.

0.4.4: the account-detail toolbar action cluster was removed and its add-credential action moved into the account tab. Dialog scrolling and keyboard avoidance refinements are aBiliAuth Compose UI changes; long Cookie previews use a lazy list. No third-party code or assets were copied. Authentication, signing, authorization, persistence, backup schemas and the existing upstream adaptations remain unchanged.


0.4.5: CredentialCompletionService is an aBiliAuth Kotlin implementation of WEB/TV APP-credential authorization request orchestration. Protocol research reference: https://github.com/bggRGjQaUbCoE/PiliPlus/issues/2933. No Flutter/Dart source or third-party implementation files were copied. Persistent WEB session names, account-detail tabs, credential completion UI and UID-bound add flow are aBiliAuth changes. Existing pinned upstream adaptations and third_party licenses are unchanged.


0.4.6: fixes the Kotlin package import for the aBiliAuth LoginCandidate model in CredentialCompletionService. No third-party code, protocol behavior, or assets changed in this patch.

0.4.8: UID-map import normalization, per-entry import UI, native WebView display fallback, R8/resource shrinking and ABI packaging are aBiliAuth changes. Existing upstream licenses and protocol attribution remain applicable.
