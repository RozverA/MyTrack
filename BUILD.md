# HobbyTrack — сборка и установка

## Вариант 1: готовый APK из репозитория

В корне лежит `hobbytrack-v0.1-stage0.apk` (debug-сборка, ~38 МБ).
Скачать с GitHub: страница коммита/tag `v0.1-apk` → файл → Download.

Установка на Nothing Phone (3a) Lite:

```bash
adb connect 192.168.x.x:5555      # Wi-Fi отладка: Настройки → Система → Для разработчиков → Отладка по Wi-Fi
adb install -r hobbytrack-v0.1-stage0.apk
```

Или просто скинуть файл на телефон и открыть через «Файлы» (разрешить установку из неизвестных источников).

**Важно:** debug-APK подписан отладочным ключом Android Studio. По ТЗ нужен свой ключ подписи — см. вариант 2, шаг «подпись».

## Вариант 2: сборка в Android Studio (Windows)

Требования: Android Studio Ladybug+ (LATEST), JDK 17 (идёт в комплекте Studio).

### Шаг 1. Клонируй репозиторий

```
git clone <URL репозитория>
```

Если gradle wrapper не хватает скриптов, в папке проекта выполни один раз:

```
gradle wrapper --gradle-version 8.9
```

(нужен установленный Gradle в PATH, либо просто открой проект в Studio — она предложит свой.)

### Шаг 2. Открой проект

Android Studio → Open → выбрать папку проекта → дождаться синхронизации Gradle (первый раз скачает зависимости, ~10 минут).

SDK: нужен **compileSdk 36 / targetSdk 36 / minSdk 36** — Studio сама предложит скачать Android SDK Platform 36 при первой синхронизации. Не понижать.

### Шаг 3. Собери debug APK

Меню: **Build → Build Bundle(s)/APK(s) → Build APK(s)**.

Готовый файл: `app/build/outputs/apk/debug/app-debug.apk`.

Или из командной строки в папке проекта:

```
.\gradlew assembleDebug
```

### Шаг 4. Свой ключ подписи (для release, по ТЗ)

```
keytool -genkeypair -v -keystore hobbytrack.keystore -alias hobbytrack ^
  -keyalg RSA -keysize 2048 -validity 10000
```

Хранить keystore **вне git** (в `.gitignore` уже исключён). Затем в `app/build.gradle.kts` добавить signingConfig или подписать вручную:

```
apksigner sign --ks hobbytrack.keystore --ks-key-alias hobbytrack app-release-unsigned.apk
```

### Шаг 5. Установка по Wi-Fi adb

1. Телефон: Настройки → О телефоне → тапнуть «Номер сборки» 7 раз → Для разработчиков.
2. Для разработчиков → **Отладка по Wi-Fi** → включить, запомнить IP:порт.
3. ПК в той же сети: `adb pair IP:PORT` (однократно, нужен код спаривания), затем `adb connect IP:PORT`.
4. `adb install -r app-debug.apk`

### Проверка после установки (этап 0 по SPEC)

- Иконка HobbyTrack появилась на телефоне.
- Приложение открывается, тёмная тема, русский UI.
- Вкладка «Настройки»: проверка разрешения полноэкранного будильника, тумблеры.
