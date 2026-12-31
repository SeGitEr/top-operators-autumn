# Мастер Замер

Android 6.0+ — замеры окон, дверей, балконов и лоджий по адресам и комнатам. Работает локально, без аккаунта. Эскизы не являются производственными чертежами: размеры и направления открывания проверяет мастер.

## Скачать
После первого подписанного релиза: https://github.com/SeGitEr/top-operators-autumn/releases/latest/download/Master-Zamer.apk

## Сборка
- GitHub Actions → Android APK → Run workflow (main).
- Для постоянной подписи добавить в Settings → Secrets and variables → Actions два repository secret: MASTER_ZAMER_KEYSTORE_B64 (base64 PKCS12), MASTER_ZAMER_SIGNING_PASSWORD (пароль). Alias: masterzamer. Сохранять один ключ для всех выпусков; никогда не публиковать его.
- Без секретов workflow собирает отдельный тестовый APK с суффиксом .preview, в Artifacts и отдельном предварительном релизе (TEST). Подпись TEST может меняться; экспортируйте замеры перед переустановкой. TEST не обновляет основное приложение.
- После настройки секретов workflow публикует подписанный Master-Zamer.apk в Releases. Версии 0.1.N, versionCode N. Установка поверх сохраняет localStorage при неизменной подписи и applicationId; предварительно сохранить JSON-копию.
- Не размещать клиентские замеры или резервные копии в GitHub.

## Локальная сборка
Android SDK 35, JDK 17, Gradle 8.9. gradle :app:assembleDebug — тестовая сборка. Релиз: SIGNING_KEYSTORE, SIGNING_PASSWORD, BUILD_NUMBER.

## Возможности
Объекты, контакты, комнаты, эскизы с открываниями, размеры секций и проёмов, подоконники, отливы, откосы, сетки, комментарии, фото, резервные копии, системная печать/PDF, переход к обновлениям.

## История
Содержимое прежнего конкурса сохранено в ветке archive/autumn-contest-2026. Основная ветка main используется для Мастер Замер.
