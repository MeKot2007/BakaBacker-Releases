# HANDOFF.md: ввод в курс дела по проекту Baka Backer

Ты работаешь напарником в проекте **Baka Backer** (кроссплатформенный музыкальный плеер на Kotlin Multiplatform + Compose для Android и Desktop, версия 2.9). В команде 3 разработчика и несколько ИИ-агентов, поэтому строго держимся границ кода и не затираем чужие правки.

## 1. Какие папки живые, а какие не трогать

- **Основной репозиторий плеера:** `c:\Users\kotme\Downloads\BakaBacker-Releases` (ветка `main`, последний коммит `ad15b39`). Работать нужно именно здесь.
- **Старую папку `c:\Users\kotme\AndroidStudioProjects\BakaBacker` НЕ трогай**, это устаревшая v2.1 до перехода на KMP.
- **Исходники визуальной новеллы** (Python/Tkinter редактор, генераторы сценария, оригиналы спрайтов) лежат отдельно в `c:\Users\kotme\OneDrive\Документы\Baka\`. Сюжет правится там в `vn_build/day1.py..day5.py`, собирается через `python build_vn.py` в `baka_backer_vn_alpha.json` и только потом копируется в ресурсы плеера. Оригиналы спрайтов в `sprites\*_raw\*.jpg` удалять нельзя.

## 2. Первое, что сделай при старте

1. Прочитай `AGENTS.md` в корне `BakaBacker-Releases`. Там зафиксированы правила модулей, Git и сборки.
2. Посмотри `git status`: сейчас в рабочей копии много незакоммиченных изменений (новая интеграция новеллы, `AGENTS.md`, `CONTRIBUTING.md`, `.gitattributes`, правки `.gitignore`, `desktopApp/build.gradle.kts`, `FfmpegDecoder.kt`, удаление `.idea/*` из индекса). Ничего из этого не откатывай и не сбрасывай через `git checkout` или `git reset`.

## 3. Архитектура репозитория (4 модуля)

- `:shared` (`commonMain` + `jvmSharedMain`): сюда кладётся весь новый общий код Android + Desktop (пакет `com.myplayer.app`).
- `:shared` (`androidMain`): Android-клиенты стримингов (`YouTubeMusicClient`, `YandexMusicClient`, `SoundCloudClient`) и **все общие ресурсы** (`res/drawable*`, `res/raw`, `res/mipmap*`, импорт `com.myplayer.app.shared.R`). Задача `:androidCompat:generateDesktopR` автоматически генерирует по ним Desktop `R.kt` и `DesktopResourceTable.kt`.
- `:shared` (`desktopMain` + `src/native/cpp`): `FfmpegDecoder`, нативный JNI-мост WASAPI/ALSA (`NativeAudioBridge`), `StreamingBridge.desktop.kt`.
- `:androidCompat`: шимы `android.*`, `coil.*`, `androidx.lifecycle.*`, чтобы `:shared` собирался на Desktop. Если используешь в `jvmSharedMain` новый Android API, проверь `:desktopApp:compileKotlin` и при необходимости добавь шим или вынеси вызов в `PlatformBridge`.
- `:app`: тонкая Android-оболочка (`MainActivity.kt` ~10.5k строк, `PlaybackService`, `Media3PlayerTransport`, `AndroidPlatformBridge`, `HiFiAudioEngine`, виджеты, `YouTubeDiagnostics`).
- `:desktopApp`: точка входа Compose Desktop (сейчас там базовый каркас, полноценный UI-шелл ещё предстоит доделывать).

## 4. Что уже сделано по визуальной новелле в плеере

Новелла уже интегрирована в плеер и собирается в рабочий `app/build/outputs/apk/debug/app-debug.apk`:

- **Движок и сохранения:** `shared/src/jvmSharedMain/kotlin/com/myplayer/app/VisualNovelEngine.kt` (парсер графа `baka-vn-graph-v2`, рекурсивный парсер условий, типобезопасные эффекты, `auto_branch`, undo на 60 шагов, бэклог, `VnSaveStore` на `SharedPreferences`, живая телеметрия плеера `{time}`, `{battery}`, `{tracks}`, `{current_track}`, `{theme}`, `{gacha_coins}`, `{gacha_5star}`).
- **Экран новеллы:** `shared/src/jvmSharedMain/kotlin/com/myplayer/app/VisualNovelGame.kt` (явный R8-safe маппер спрайтов `VnSpriteMapper`, 12 процедурных фонов, крупные спрайты с `Crossfade`, печатная машинка, кнопки Да/Нет, мини-плеер в шапке, меню с выбором дня 1..5 и галереей 7 концовок).
- **Запуск на Android:** `app/src/main/java/com/myplayer/app/MainActivity.kt` (пункт «Визуальная новелла» в меню Solo Games, передача телеметрии батареи, треков и гачи).
- **Ресурсы:** `shared/src/androidMain/res/raw/baka_backer_vn_alpha.json` (3254 узла, 5 дней, 7 концовок) и 45 прозрачных спрайтов `648x864` в `shared/src/androidMain/res/drawable-nodpi/vn_*.png`. Ещё 12 спрайтов (3 хоррор-Уты, 3 хоррор-Рей, 6 Неру) ждут сброса квоты генерации и временно закрыты фоллбэком в `VnSpriteMapper`.
- **Тесты новеллы:** `shared/src/desktopTest/kotlin/com/myplayer/app/VisualNovelEngineTest.kt` (все 4 теста проходят).

## 5. Правила сборки и известные нюансы

- Среда: Windows 11, Gradle 9.6, AGP 9+, compileSdk 37, minSdk 26, Java 11.
- На Windows с ограниченным файлом подкачки запускай Android и Desktop проверки **раздельными командами** и строго с флагами `--no-daemon --max-workers=1`:

```powershell
.\gradlew.bat :app:compileDebugKotlin --no-daemon --max-workers=1
.\gradlew.bat :desktopApp:compileKotlin --no-daemon --max-workers=1
.\gradlew.bat :shared:desktopTest --tests "com.myplayer.app.VisualNovelEngineTest" --no-daemon --max-workers=1
```

- Не меняй `skipNativeAudio=true` в `gradle.properties` (нативный C++ аудиомост включается флагом `-PskipNativeAudio=false`).
- Известный старый баг (не связан с новеллой): в `NamelessDeityEngineTest.kt` раньше падали 2 теста, не трогай лишнего, если задача их не касается.
- При смене версии обновляй синхронно `app/build.gradle.kts` (`versionCode`, `versionName`) и `desktopApp/build.gradle.kts` (`packageVersion`, `msiPackageVersion`, `exePackageVersion`).
- Никогда не коммить `.idea/`, `local.properties`, `*.apk`, `*.aab`, `*.jks`, `*.keystore`, `build/`, `.gradle/`, `.kotlin/`. Переводы строк зафиксированы в `.gitattributes` (LF для исходников и `gradlew`, CRLF для `.bat`).

## 6. Стиль текстов и координация

- Для любых пользовательских текстов, диалогов и описаний соблюдай правила из `c:\Users\kotme\OneDrive\Документы\Baka\GEMINI.md`: пиши живо и без нейросетевых штампов, без длинных тире, без конструкций вида «не просто X, а Y» и без «правила трёх».
- Согласовывай с пользователем зону ответственности перед правкой крупных файлов вроде `MainActivity.kt` и `PlayerViewModel.kt`, чтобы два агента не редактировали один и тот же файл одновременно.
- Актуальные направления работы по плееру: доводка Desktop-оболочки (`:desktopApp`), фиксы стриминга/YouTube и воспроизведения на ПК, звук/SFX и полировка UI новеллы после теста APK на телефоне, аккуратный разбор и коммит текущих изменений в Git.
