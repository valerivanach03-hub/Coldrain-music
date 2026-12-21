# Постоянная подпись Coldrain Music

Используется отдельный PKCS12 ключ, один GitHub Actions secret (JSON) и отдельная несекретная переменная с отпечатком сертификата. Секрет браузера не копируется.

## Однократная настройка (Windows PowerShell, JDK 17)
Выполните в защищённой локальной папке, не внутри git:

```powershell
keytool -genkeypair -v -keystore coldrain-music.p12 -storetype PKCS12 -alias coldrain-music -keyalg RSA -keysize 3072 -validity 36500
keytool -exportcert -keystore coldrain-music.p12 -alias coldrain-music -file coldrain-music.cer
(Get-FileHash .\coldrain-music.cer -Algorithm SHA256).Hash | Set-Clipboard
```

В Settings → Secrets and variables → Actions → Variables создайте MUSIC_CERT_SHA256, вставьте SHA-256 из буфера. Отпечаток сертификата не является секретом.

Затем выполните:

```powershell
$pw = Read-Host "Пароль PKCS12" -AsSecureString
$plain = [System.Net.NetworkCredential]::new("", $pw).Password
@{keystore=[Convert]::ToBase64String([IO.File]::ReadAllBytes((Join-Path $PWD 'coldrain-music.p12'))); password=$plain} | ConvertTo-Json -Compress | Set-Clipboard
Remove-Variable plain,pw
```

В Settings → Secrets and variables → Actions → Secrets создайте один repository secret MUSIC_SIGNING_SECRET, вставьте JSON из буфера и сохраните. Очистите буфер: `Set-Clipboard -Value ' '`. Не отправляйте секрет или пароль в чат. Храните резервную копию .p12 и пароль отдельно в защищённом месте. Не загружайте ключ в репозиторий.

## Выпуск
Actions → Signed release APK → Run workflow (main). Скрипт собирает, выравнивает, подписывает APK и проверяет отпечаток. При несоответствии артефакт не выпускается. После тестирования опубликуйте именно подписанный Coldrain-Music.apk в GitHub Releases с тегом v0.3.0 (для следующих версий обновите тег и versionCode). APK из debug-сборок не является постоянным каналом. Стабильные обновления требуют той же подписи, того же applicationId и более высокого versionCode. Автоматическая публикация пока не включена.
