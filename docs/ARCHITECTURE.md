# Architecture

Single Android application module. Kotlin and Material 2 only.

- `data`: account DTOs, serialized repository transactions, encrypted AtomicFile persistence.
- `network`: Retrofit Passport transport, per-login OkHttp cookie jar, URL-aware cookies and upstream signing.
- `login`: QR, password, SMS, risk verification, candidate validation and compatibility imports.
- `web`: isolated desktop login browser and captcha activities.
- `transfer`: BiliPai RSA/AES encrypted, signed QR transport reception.
- `ui`: account list, detail and login forms backed by StateFlow.

AccountRepository is the sole account-state writer. LoginEngine has no dependency on the active account.
MainActivity holds the UI destinations; browser and captcha are Activity Result child flows. No player navigation stack is imported.
All account persistence and network operations execute on Dispatchers.IO.

A response can update cookies only for its original MID and credential revision. Deleted/re-authenticated accounts reject stale responses.
A failed read blocks writes. Failed persistence does not update observable state.

Existing BiliPai encrypted preferences cannot be decrypted by a different Android package. Compatibility is through JSON/session migration and the pinned BiliPai transfer protocol.
