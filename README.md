# Coldrain Music 0.3.0
Android 8.0+ (цель, не проверено), Java/MediaPlayer, нативный MediaSession и foreground playback service. Локальная музыка без рекламы/аналитики. Интернет используется для проверки и скачивания обновлений с GitHub.
## CI
JDK 17, Gradle 8.9, Android SDK 35. Debug APK: app/build/outputs/apk/debug/app-debug.apk. Debug APK не является стабильным каналом обновлений: ключ CI может меняться.
## Подписанные обновления
Один секрет MUSIC_SIGNING_SECRET (JSON с PKCS12 и паролем), независимый отпечаток MUSIC_CERT_SHA256 в Actions Variables. Инструкция: [SIGNING.md](SIGNING.md). Скрипт отдельно подписывает unsigned release APK, проверяет сертификат, zipalign и SHA-256. Публикация только после тестирования. Не используйте debug APK для стабильного канала.
## Статус
0.3.0: debug-сборка и Android Lint прошли в CI №8. Проверка на устройстве и стабильная подпись ещё не выполнены. Медиатека использует MediaStore после разрешения доступа к аудио. Ручной выбор файлов работает отдельно. Эквалайзер запланирован.
