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
| ui | MD2 route enum, account center, login forms, field/JSON editor, backups |

AccountRepository is the sole writer. LoginEngine never reads the active account. The homepage routes account cards to AccountDataActivity; no second account detail implementation remains.

Same platform + accessToken identifies an APP credential for merge. Re-login and backup merge preserve the existing credential ID, alias and default binding. WEB histories distinguish both Cookies and refresh credentials. Updating Cookies to a different session without new refresh material clears the old refresh token.

Network connection pooling does not share Cookie jars. Each login has an independent jar. Account writes commit to disk before StateFlow updates. Revision checks protect asynchronous operations and credential edits.

Offline save is explicit and requires an account UID; it never calls validation APIs. Raw JSON and direct editing remain available. Parsing and record consistency checks remain to keep data readable.

QqPageAssist only restyles and clicks existing page controls on the QQ login hosts. No synthetic OAuth request, changed redirect URI or captured authorization-code replay is added. Official HTTPS routing still depends on Android and browser settings.

## Upstream updates

Use NOTICE.md's pinned commits as the comparison base. Compare upstream login/signing/captcha/risk and authorization files first. Apply relevant upstream changes without importing video/player/plugins. Keep UI and account repository changes separate from protocol changes. Update NOTICE.md with the new commit and adaptation list.

GitHub Actions checks compilation, unit tests, lint and signed packaging. Protocol endpoint changes still require one real account flow on a device. An upstream update does not update the installed app automatically.
