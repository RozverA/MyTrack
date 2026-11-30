# HobbyTrack

Спецификация: docs/SPEC.md — читать перед любой задачей.
Не изобретать свою архитектуру, следовать SPEC.

## Ограничения
- minSdk/targetSdk/compileSdk = 36. Не понижать.
- Только русский язык UI. Комментарии в коде — русские.
- Никаких новых зависимостей без явного согласования.
- Не менять веса утреннего ритуала и пороги токенов — они в SPEC.
- Виджеты: bitmap рисовать один раз в provideGlance, RGB_565, размер по виджету.
- Кнопки уведомлений пишут в БД из ресивера, НЕ запускают Activity.
- Вибрация будильника: Vibrator + VibrationAttributes.USAGE_ALARM, не канал.
- Foreground service будильника: type systemExempted.
- TileService: startActivityAndCollapse(PendingIntent), не Intent.

## Режим работы
approval-mode: auto-edit (правки автоматом, shell-команды с подтверждением).
Коммиты по вехам из SPEC, теги v0.1-stageN.
Перед коммитом: ./gradlew assembleDebug должен проходить.

## Секреты
Ключ сервисного аккаунта, keystore, refresh-токен — вне git.
