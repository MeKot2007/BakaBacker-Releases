# Командная разработка Baka Backer (шпаргалка для команды)

В проекте работают несколько разработчиков (Windows + Linux) и разные ИИ-агенты. Ниже — короткий свод правил, чтобы не ломать друг другу ветки и сборки.

## Как начинать работу над задачей

1. Обновись с сервера перед началом:
   ```bash
   git checkout main
   git pull --rebase
   ```
2. Создай отдельную ветку под свою задачу (не правь `main` напрямую, если задача больше пары строк):
   ```bash
   git checkout -b feat/my-feature
   ```
3. Если просишь нейросеть поработать с проектом — она автоматически подхватит правила из [`AGENTS.md`](./AGENTS.md). Если агент не читает `AGENTS.md` сам, просто напиши в первом сообщении: *«Прочитай `AGENTS.md` перед работой»*.

## Куда складывать новый код

- **Общий код (плеер, игры, мессенджер, гача, темы, сетка, сеть):** `shared/src/jvmSharedMain/kotlin/com/myplayer/app/`
- **Картинки, иконки, звуки (`drawable`, `raw`, `mipmap`):** `shared/src/androidMain/res/`
- **Только Android (сервис воспроизведения, виджеты, Media3, Activity):** `app/src/main/java/com/myplayer/app/`
- **Только Desktop (FFmpeg, WASAPI/ALSA, десктопное окно):** `shared/src/desktopMain/`, `desktopApp/`, `androidCompat/`

## Что никогда не коммитить

- Папку `.idea/` (настройки Android Studio — у каждого свои пути и JDK)
- `local.properties` (путь к Android SDK)
- Собранные `.apk`, `.aab`, ключи подписи (`.jks`, `.keystore`)

Всё это уже добавлено в `.gitignore`.

## Проверка сборки перед пушем

Linux / macOS:
```bash
./gradlew :app:compileDebugKotlin
./gradlew :desktopApp:compileKotlin
./gradlew :androidCompat:test :shared:desktopTest
./gradlew :app:testDebugUnitTest
```

Windows (PowerShell):
```powershell
.\gradlew.bat :app:compileDebugKotlin --no-daemon --max-workers=1
.\gradlew.bat :desktopApp:compileKotlin --no-daemon --max-workers=1
.\gradlew.bat :androidCompat:test :shared:desktopTest --no-daemon --max-workers=1
```

> **Про нативный звук на ПК:** в `gradle.properties` стоит `skipNativeAudio=true`, чтобы проект собирался без MSVC / clang++ / ALSA headers (через Java Sound). Чтобы собрать нативный WASAPI/ALSA мост, добавь `-PskipNativeAudio=false`.
