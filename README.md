# Lo Pro Downloader

Загрузчик видео и музыки для Android со встроенным плеером на движке VLC.

**Разработчик:** Lo Pro  
**Соавтор:** Claude (Anthropic)

Telegram-канал: [t.me/loproprogram](https://t.me/loproprogram)

## Возможности

- Скачивание видео и музыки с YouTube, Instagram, TikTok и сотен других сайтов (на основе yt-dlp)
- Выбор качества (144p, 360p, 720p, 1080p и выше) с примерным размером файла
- Только звук: MP3 или оригинальная дорожка без перекодирования
- Выбор папки для сохранения (по умолчанию «Загрузки/Lo Pro Downloader»)
- «Поделиться» из YouTube → Lo Pro Downloader: ссылка подставляется сама
- Отправка скачанного файла в Telegram, WhatsApp и другие приложения
- Встроенный плеер на LibVLC: почти любые форматы, полный экран, перемотка двойным тапом, скорость 0.5×–2×, режимы кадра, поворот экрана
- Загрузка с YouTube в несколько потоков, скорость видна в статусе
- Автоматическое обновление yt-dlp, если загрузка не удалась
- Экран «О программе» со списком библиотек
- Android 7.0 и новее, поддержка Android 16

## Скачать

Готовый APK — в разделе [Releases](../../releases).

## Что нового

### 1.1
- Новый дизайн: заставка при запуске, новый главный экран, тёмная тема
- Новый плеер: полный экран, двойной тап ±10 с, скорость, режимы кадра, поворот
- Загрузка с YouTube в несколько потоков, скорость в статусе, более быстрый старт загрузки
- Автообновление yt-dlp при ошибке загрузки
- Экран «О программе»
- Поддержка Android 16

### 1.0
- Первая версия: загрузка по ссылке, выбор качества и звука, выбор папки, «Поделиться», встроенный плеер

## Сборка

Нужен Android Studio (AGP 9.x, Gradle 9.x, JDK 21+).

1. Откройте папку проекта в Android Studio (File → Open).
2. Дождитесь синхронизации Gradle.
3. Build → Assemble Project. APK: `app/build/outputs/apk/debug/app-debug.apk`.

На Windows можно запустить `build.bat`.

## Использованные библиотеки

| Библиотека | Назначение | Лицензия |
|---|---|---|
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) | Загрузка видео и аудио | Unlicense |
| [youtubedl-android](https://github.com/yausername/youtubedl-android) | Запуск yt-dlp на Android | GPL-3.0 |
| [FFmpeg](https://ffmpeg.org) | Склейка видео и звука, MP3 | LGPL-2.1+ / GPL |
| [Python](https://www.python.org) | Среда для yt-dlp | PSF License |
| [QuickJS](https://bellard.org/quickjs/) | JavaScript при разборе страниц | MIT |
| [LibVLC](https://code.videolan.org/videolan/vlc-android) | Встроенный плеер | LGPL-2.1 |
| [Jetpack Compose, AndroidX](https://developer.android.com/jetpack) | Интерфейс | Apache-2.0 |
| [Material Design 3](https://m3.material.io) | Компоненты и значки | Apache-2.0 |
| [Kotlin, kotlinx.coroutines](https://kotlinlang.org) | Язык и фоновые задачи | Apache-2.0 |

## Лицензия

Проект распространяется под лицензией [GPL-3.0](LICENSE), так как использует youtubedl-android (GPL-3.0).

Все названия сайтов и сервисов принадлежат их владельцам.

© 2026 Lo Pro
