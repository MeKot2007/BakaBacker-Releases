# AGENTS.md — Правила работы с репозиторием Baka Backer

В этом репозитории работают **несколько разработчиков и разные ИИ-агенты** (Windows + Linux). Соблюдай эти правила, чтобы не ломать чужую работу и не плодить конфликты.

## 1. Архитектура (4 модуля Kotlin Multiplatform)

| Модуль | Назначение | Что сюда класть |
| :--- | :--- | :--- |
| `:shared` (`commonMain`) | Чистый KMP без JVM/Android | `expect`-объявления и полностью платформо-независимая логика |
| `:shared` (`jvmSharedMain`) | **Основной общий код Android + Desktop** | `PlayerViewModel`, игры, мессенджер, гача, облачная синхронизация, темы, `AdaptiveLayout`, `PlatformBridge`, `PlayerTransport`, сетевые клиенты |
| `:shared` (`androidMain`) | Android-реализации + **общие ресурсы** | WebView-клиенты стримингов (`YouTubeMusicClient`, `YandexMusicClient`, `SoundCloudClient`), а также `res/drawable*`, `res/raw`, `res/mipmap*` (для Desktop они автоматически собираются задачей `:androidCompat:generateDesktopR`) |
| `:shared` (`desktopMain` + `src/native/cpp`) | Desktop-реализации (Windows / Linux) | `FfmpegDecoder`, JNI-мост `NativeAudioBridge` (ALSA/WASAPI), `StreamingBridge.desktop.kt` |
| `:androidCompat` | Desktop-совместимость Android API | Шим-реализации `android.*`, `coil.*`, `androidx.lifecycle.*` для работы `:shared` на Desktop |
| `:app` | Тонкая Android-оболочка | `MainActivity`, `PlaybackService`, `Media3PlayerTransport`, `AndroidPlatformBridge`, `HiFiAudioEngine`, виджеты, `YouTubeDiagnostics` |
| `:desktopApp` | Точка входа Compose Desktop | Десктопное окно, настройка сборок `.exe`/`.msi`/`.deb`/`.AppImage` |

### Важные границы кода
- **Новый общий код (игры, UI, мессенджер, модели, сетевая логика)** клади в `shared/src/jvmSharedMain/kotlin/com/myplayer/app/`, а не в `:app`.
- **Общие drawable/raw/mipmap-ресурсы** клади в `shared/src/androidMain/res/` (импортируй как `com.myplayer.app.shared.R`). Тогда они сразу появятся и на Android, и на Desktop.
- Если добавляешь в `jvmSharedMain` использование нового `android.*` API — **обязательно проверь сборку Desktop** (`:desktopApp:compileKotlin`). Если класса/метода нет в `:androidCompat`, либо добавь туда реализацию, либо вынеси вызов за `PlatformBridge`.
- Не дублируй версии приложения: при смене релиза обновляй одновременно `app/build.gradle.kts` (`versionCode`, `versionName`) и `desktopApp/build.gradle.kts` (`packageVersion`, `msiPackageVersion`, `exePackageVersion`).

## 2. Командная гигиена Git (3 разработчика)

- **Никогда не коммить:** `.idea/`, `local.properties`, `*.apk`, `*.aab`, `*.jks`, `*.keystore`, папки `build/`, `.gradle/`, `.kotlin/`.
- **Не делай `git push --force` в `main`** и не удаляй чужие ветки/незавершённые фичи (`:desktopApp`, `:androidCompat`, `AdaptiveLayout`, `YouTubeDiagnostics` и т.п.) без явного подтверждения пользователя.
- Перед началом новой задачи проверяй `git status` и актуальность ветки (`git pull --rebase`). Крупные фичи делай в отдельной ветке (`feat/...`, `fix/...`).
- Не меняй переводы строк (`.gitattributes` фиксирует LF для исходников и `gradlew`, CRLF для `.bat`).
- **Не переводи `skipNativeAudio` в `gradle.properties` без причины:** `skipNativeAudio=true` по умолчанию позволяет собирать проект на машинах без C++ компилятора (звук идёт через Java Sound); нативный WASAPI/ALSA мост включается флагом `-PskipNativeAudio=false`.

## 3. Обязательная проверка перед коммитом

Запускай проверку **обеих платформ**, если трогал `:shared` или `:androidCompat`:

```bash
# Android
./gradlew :app:compileDebugKotlin

# Desktop (Windows / Linux)
./gradlew :desktopApp:compileKotlin

# Юнит-тесты
./gradlew :androidCompat:test :shared:desktopTest
./gradlew :app:testDebugUnitTest
```

На Windows с ограниченным файлом подкачки запускай компиляцию и тесты **раздельными командами** с `--no-daemon --max-workers=1`.
