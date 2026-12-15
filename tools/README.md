# Подготовка данных для версии 0.2.0

Обычная сборка Android берёт готовые файлы из app/src/main. Эти инструменты нужны только для обновления данных. Сборка проходит на компьютере, генерации на телефоне нет.

## Карта Петербурга

Выгрузка [OSMLab RU-SPE](https://www.osmlab.ru/regions/RU-SPE.pbf) обновляется по тому же адресу. Использован снимок от 14.12.2026 с контрольной суммой SHA-256 `78e85fe3c733f40675d57b805e5394125fd5dc74e5a43fbc9fe5264edd7881af`. Карта и адресный индекс доступны по [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/), © [участники OpenStreetMap](https://www.openstreetmap.org/copyright?locale=ru).

Использовались Python 3.9, osmium 4.0.2, Shapely 2.0.7, NumPy 1.23.2. Из корня проекта в PowerShell с установленными зависимостями и загруженным файлом RU-SPE.pbf выполните

```powershell
python tools/map/extract.py RU-SPE.pbf "$env:TEMP/saint.features"
python tools/map/pack.py "$env:TEMP/saint.features" app/src/main/assets
```

Второй скрипт читает временный файл pickle, созданный первым скриптом на этом компьютере. Не открывайте файлы pickle из внешних источников.

Уровни детализации используют одну проекцию с картой прогулки. Для города берутся крупные дороги, вода, зелёные зоны и населённые пункты. При приближении появляются улицы, дома и номера. Файл spb.city содержит оглавление SPB1 и отдельно сжатые участки. Индекс places.idx содержит записи в формате TSV с gzip-сжатием. Поиск по координатам принимает широту и долготу в десятичных градусах. Точки поиска по улице без номера дома приблизительные. Перед созданием письма пользователь уточняет место на карте.

## Записи рассказов

Использованы Piper TTS 1.9.1, ONNX Runtime 1.16, NumPy и FFmpeg. Модель [ru_RU-dmitri-medium](https://huggingface.co/rhasspy/piper-voices/tree/main/ru/ru_RU/dmitri/medium) берётся вместе с соседним файлом ru_RU-dmitri-medium.onnx.json. [Карточка голоса и данные обучения](https://huggingface.co/rhasspy/piper-voices/blob/main/ru/ru_RU/dmitri/medium/MODEL_CARD). SHA-256 файла .onnx для этой сборки — `9ed9941bac7373f2ec1be36627e0e71a349a59ca5522d4363fd50701db05193a`.

```powershell
python tools/audio/narrate.py ru_RU-dmitri-medium.onnx "$env:TEMP/city-narration"
```

Скрипт расставляет ударения для текущих текстов и записывает даты словами. Для новых статей нужно обновить словарь произношения. После прослушивания готовые story_*.m4a можно скопировать в app/src/main/res/raw. При замене дорожек с другой длительностью обновите AUDIO_PREFERENCES в PlaybackService.kt, чтобы сохранённая позиция не пропустила часть нового рассказа. Синтез может давать немного разную интонацию при повторном запуске.

В APK входят только записи. Ключей API, модели синтеза и запросов на сервер для озвучивания нет.
