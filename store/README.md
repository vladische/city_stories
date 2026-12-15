# Страница «Городских историй» в Google Play

Язык страницы — русский (ru-RU). Идентификатор приложения — `ru.city_stories`. [Политика конфиденциальности](https://vladische.github.io/city_stories/) открывается без авторизации.

## Что показываем

[Название](listing/title.txt) · [Краткое описание](listing/short.txt) · [Полное описание](listing/full.txt) · [Изменения в 0.2.1](listing/release-0.2.1.txt)

[Значок 512 × 512](ru-RU/icon.png) получен из векторного ресурса Android. [Плакат 1024 × 500](ru-RU/feature.png) — художественная иллюстрация. [Оригинал и описание генерации](art/README.md).

| Карта | Рассказ | Прогулка | Избранное | Выбор места |
|---|---|---|---|---|
| ![Карта Петербурга](ru-RU/phone/01-map.png) | ![Первый трамвай](ru-RU/phone/02-tram.png) | ![Пять историй](ru-RU/phone/03-walk.png) | ![Колонна на Дворцовой](ru-RU/phone/04-column.png) | ![Точка в Кронштадте](ru-RU/phone/05-place.png) |

Снимки интерфейса 1080 × 1920 получены в Robolectric из работающих компонентов Compose. В них нет имитации системной строки уведомлений. Для загрузки в Google Play PNG сохранены в RGB. В папке `phone` файлы пронумерованы в порядке показа.

## Как обновить скриншоты

Из корня проекта в PowerShell с JDK 17, Android SDK 36 и FFmpeg выполните команды ниже. Результаты сначала сохраняются в `build/store-raw`. Перед заменой материалов сравните их с текущими экранами.

```powershell
New-Item -ItemType Directory -Force build/store-raw | Out-Null
$env:WALK_SCREENSHOTS = (Resolve-Path build/store-raw).Path
.\gradlew.bat "-Pkotlin.compiler.execution.strategy=in-process" :app:testDebugUnitTest --tests "*WalkTest.storeListing" --rerun-tasks
if ($LASTEXITCODE -ne 0) { throw 'Проверьте отчёт тестов' }
foreach ($name in 'map','tram','walk','column','place') {
    ffmpeg -n -i "build/store-raw/play-$name.png" -pix_fmt rgb24 -frames:v 1 "build/store-raw/$name-rgb.png"
}
```

[Требования Google к ресурсам](https://support.google.com/googleplay/android-developer/answer/9866151?hl=ru) и [ограничения текстовых полей](https://support.google.com/googleplay/android-developer/answer/9859152?hl=ru).
