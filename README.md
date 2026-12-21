# Coldrain Music 0.3.0
Android 8.0+ (цель, не проверено), Java/MediaPlayer, нативный MediaSession и foreground playback service. Локальная музыка без рекламы/аналитики. Интернет используется для проверки и скачивания обновлений с GitHub.
## CI
JDK 17, Gradle 8.9, Android SDK 35. Debug APK: app/build/outputs/apk/debug/app-debug.apk. Debug APK не является стабильным каналом обновлений: ключ CI может меняться.
## Подписанные обновления
Создайте отдельный приватный release keystore и резервную копию вне репозитория. Для сборки release задайте MUSIC_KEYSTORE (абсолютный путь), MUSIC_STORE_PASSWORD, MUSIC_KEY_ALIAS, MUSIC_KEY_PASSWORD в защищённом окружении; gradle :app:assembleRelease. Увеличивайте versionCode и versionName. После тестирования загрузите подписанный APK в GitHub Release (тег v0.2.0 и т. д., файл Coldrain-Music.apk). Не публикуйте debug APK как стабильный выпуск. Обновления принимаются только с тем же package id, более высоким versionCode и той же подписью. Пользователь подтверждает скачивание и системную установку. Установка поверх чужой подписи невозможна. Ключи не хранить в git.
## Статус
Исходники 0.2.0 не проверены на устройстве. Медиатека использует MediaStore после разрешения доступа к аудио. Ручной выбор файлов работает отдельно. Эквалайзер запланирован.
