# OmniTerm

Универсальный планировщик семестра для студентов на **Android** (Jetpack Compose Material 3 Expressive) и **iOS 17+** (нативный SwiftUI в стиле Apple HIG + iOS 26 Liquid Glass) на общем ядре **Kotlin Multiplatform (KMP)**.

**Ключевая идея:** минимум ручной рутины и максимум точности. Ты просто обновляешь данные в один тап или делаешь «Вброс» (голосом, текстом, скриншотом, ссылкой или файлом `.ics`/`.html`/`.xlsx`/`.pdf`), а OmniTerm сам обновляет курсы, ведомости, Telegram-чаты и строит честный план на ближайшие дни.

## Возможности

- **ИИ-разбор ведомостей по обезличенному куску группы:** из Google Таблиц (включая многолистовые ведомости и формулы `<f>`, даже со сломанным `#REF!`) локально вырезается только обезличенный фрагмент твоей группы (`>>> Я <<<` и `Студент 1..N`, без фамилий одногруппников) и передаётся твоей единой ИИ-модели для честного расчёта баллов, медианы и перцентиля (с кэшем по хэшу — 0 токенов при неизменной таблице).
- **Универсальный мультимодальный «Вброс»:** текст, непрерывная голосовая диктовка, фото/скриншоты, аудио, файлы (`.ics`, `.html`, `.xlsx`, `.csv`, `.pdf`, `.docx`) и веб-ссылки. В первую очередь меняет настройки предметов, импортирует расписание и подключает источники, а живые вбросы студента имеют высший приоритет над устаревшими таблицами.
- **Импорт расписания:** Google Таблицы, **HTML-страницы** расписаний вузов (детерминированный парсер + ИИ-фолбэк) и локальные файлы.
- **Read-only интеграция с Telegram (TDLib):** сканирует выбранную учебную папку и топики форумов, никогда не отбрасывает сообщения администраторов/преподавателей (даже короткие), рекурсивно вытягивает полные цепочки `reply` и отдаёт преподавателям высший приоритет перед вопросами студентов.
- **Работа ИИ в фоне:** `dataSync` Foreground Service удерживает сетевые запросы при сворачивании приложения, а уведомление о готовности приходит только если ты вне приложения и автоматически исчезает при возврате.
- **Единая ИИ-модель для всего:** **DeepSeek**, **Custom OpenAI-compatible** или локальный **Pixel AICore (Gemini Nano)** (отображается только на поддерживаемых устройствах).
- **Проверка обновлений из GitHub Releases:** автоматически проверяет новые релизы и подбирает APK под архитектуру устройства (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`).
- **Бэкап и перенос:** экспорт/импорт профиля, предметов, правил и ссылок в JSON и Markdown (API-ключи шифруются в `AndroidKeyStore` и не попадают в бэкап).

## Архитектура

```text
:app            → Android: Koin DI, OmniTermApplication, MainActivity, ABI splits, ProGuard, Signing
:presentation   → Android: Jetpack Compose Material 3 Expressive (Dashboard, Subjects, SubjectDetail, Info, Settings)
:design-system  → Android: Material 3 тема, иконки предметов, выразительные карточки и графики
:shared         → KMP iOS-фасад: OmniTermShared.xcframework + Touchlab SKIE (async/await, AsyncSequence)
iosApp/         → iOS 17+: нативный SwiftUI (Apple HIG + iOS 26 Liquid Glass, SFSpeechRecognizer, XcodeGen)
:domain         → KMP commonMain: модели, промпт-билдеры, Telegram-фильтр, UseCases
:data           → KMP (Android + iOS): Room KMP, DataStore, Keystore/Keychain, Ktor (OkHttp/Darwin), Ksoup, XLSX/CSV/PDF/TDLib
:core           → KMP commonMain: FuzzyNameMatcher, MojibakeRepairer, PromptAnonymizer, SemVerComparator, TokenEstimator, SHA-256
```

## Локальная сборка и тесты

```bash
./gradlew :core:jvmTest :domain:jvmTest :data:testAndroidHostTest :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

Сборка Android автоматически разделяется на отдельные APK по архитектурам (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`).

## Сборка iOS (`.ipa`)

iOS-приложение собирается автоматически в GitHub Actions на раннере `macos-15` (`:shared:assembleOmniTermSharedReleaseXCFramework` → `xcodegen generate` → `xcodebuild`). В релизах публикуется `OmniTerm-<version>-ios-unsigned.ipa`, который можно установить на iPhone через **AltStore**, **SideStore**, **Sideloadly** или **TrollStore**.

## Авторелизы в GitHub Actions

Workflow `.github/workflows/release.yml` при пуше тега `v*` параллельно собирает Android per-ABI APK (`OmniTerm-<version>-<abi>.apk`), `.aab` и iOS `OmniTerm-<version>-ios-unsigned.ipa` и публикует их вместе в **GitHub Releases**.

Для постоянной подписи релизов (чтобы обновления ставились поверх без переустановки) используются 4 секрета репозитория в **Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`
