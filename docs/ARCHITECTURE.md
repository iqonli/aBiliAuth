# Architecture

Single Android application module. Kotlin and Material Design 2.

| Package | Responsibility |
|---|---|
| data | DTOs, transactional account repository, plaintext AtomicFile, legacy encrypted migration, backup merging |
| network | Retrofit transport, shared OkHttp pool, independent login Cookie jars, upstream signing, common credential validation |
| login | Existing QR/password/SMS/captcha/risk orchestration and compatibility imports |
| web | Isolated WebView process, popup views, QQ control assist, state-checked OAuth return |
| transfer | Pinned BiliPai RSA/AES encrypted QR reception |
| authorization | Adapted BiliPai check/scene/confirm transaction and selected credential binding |
| scanner | Binary Eye source adaptation, CameraX, native ZXing-C++ frame and image decode |
| ui | MD2 account list, grouped add flow, shared login forms, account/HD/TV/WEB tabs, field/JSON editor, dedicated backups |

AccountRepository is the sole writer. LoginEngine never reads the active account. The homepage routes account list rows to AccountDataActivity; no second account detail implementation remains.

Same platform + accessToken identifies an APP credential for merge. Re-login and backup merge preserve the existing credential ID, alias and default binding. WEB histories distinguish both Cookies and refresh credentials. Updating Cookies to a different session without new refresh material clears the old refresh token.

Network connection pooling does not share Cookie jars. Each login has an independent jar. Account writes commit to disk before StateFlow updates. Revision checks protect asynchronous operations and credential edits.

Offline save is explicit and requires an account UID; it never calls validation APIs. Raw JSON and direct editing remain available. Parsing and record consistency checks remain to keep data readable.

QqPageAssist only restyles and clicks existing page controls on the QQ login hosts. No synthetic OAuth request, changed redirect URI or captured authorization-code replay is added. Official HTTPS routing still depends on Android and browser settings.

## Upstream updates

Use NOTICE.md's pinned commits as the comparison base. Compare upstream login/signing/captcha/risk and authorization files first. Apply relevant upstream changes without importing video/player/plugins. Keep UI and account repository changes separate from protocol changes. Update NOTICE.md with the new commit and adaptation list.

GitHub Actions checks compilation, unit tests, lint and signed packaging. Protocol endpoint changes still require one real account flow on a device. An upstream update does not update the installed app automatically.

## Frontend 0.4.1

AuthApp owns the account list, add chooser/form and About routes. Components.kt contains shared MD2 list rows, section labels and status messages; LoginForms.kt calls the original AuthViewModel entry points. AuthViewModel adds only a forwarding method for the existing repository.move operation.

AccountDataActivity without a mid opens backups. With a mid it opens account info, HD Token, TV Token and WEB Cookie tabs. The credential-completion page can silently acquire WEB/TV credentials from an Android-family APP token and bili_jct, or open an existing login flow bound to the account UID. Back from a login form cancels the existing login task and returns to the chooser. Passwords, tokens and raw imports stay in memory, outside saved UI state.

QrAuthorizationActivity keeps the existing check/scene/confirm operation methods. Its confirmation dialog uses the prepared request; the service's account revision binding remains intact. Account selection is restored before choosing a default credential after repository load.


## Frontend 0.4.5

AccountDataActivity now owns the UID row and account-level actions, including adding credentials; the account-detail toolbar has no right-side actions. WEB session labels are derived from `capturedAt` order while repository indices remain the operation keys. Cookie validation and import still call the existing validators and repository methods.

Floating Material 2 Snackbar presentation is shared by account, backup, browser and authorization screens. The WebView address bar and UA controls are presentation/navigation changes; OAuthReturnPolicy and QqPageAssist remain the source of callback validation and QQ page matching. Cookie availability detection reuses `validateCandidate` and requires an explicit user choice before reading.

The Android applicationId is `com.iqonli.abiliauth`; Kotlin namespace and source package remain `io.github.iqonli.abiliauth`. AccountState and AccountBackup serialization are unchanged. The new applicationId has a separate Android private data directory, so moving existing local data requires the existing public JSON backup/restore path.


Long dialog content now shares a bounded, IME-aware scroll container. Cookie previews use a bounded lazy list so large cookie collections remain top-aligned and scroll predictably.


Credential completion is isolated in `authorization/CredentialCompletionService.kt`. It generates a WEB or TV login request, signs the confirmation with the selected Android-family APP credential, then polls the target platform and validates the returned UID before repository merge. The service requires an existing Android-family access token and `bili_jct`; it does not require SESSDATA for APP authorization confirmation. It does not derive HD credentials from TV or WEB materials.

`BiliAccount.webSessionAlias` and `webCapturedAt` identify the active WEB session. `WebSession.alias` and `capturedAt` identify archived sessions. The repository assigns a name when a session is first stored and carries that name through replacement and switching. Old records with blank names receive a one-time chronological migration. The backup JSON version remains 1 and the added fields have defaults.

The account-detail UI has four tabs: account info, HD Token, TV Token and WEB Cookie. The "get more credentials" page displays existing and missing types and supports multi-select for currently satisfiable WEB/TV completion paths. Login flows launched from that page are bound to the existing UID.
