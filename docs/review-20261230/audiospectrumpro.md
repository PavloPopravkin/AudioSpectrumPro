# Проверка Audio Spectrum Pro на 30.12.2026
Приложение для iPhone и iPad измеряет спектр, громкость и реверберацию, помогает настраивать инструменты и воспроизводит тестовые сигналы.

| Важность | Наблюдение | Место |
|---|---|---|
| Высокая | Шум до перерыва искажает калибровку микрофона | AudioSpectrumPro/Features/Levels/LevelsModel.swift:60 |
| Высокая | После двойного нажатия сайт не выключает микрофон полностью | AppStore/site-src/js/site.js:74 |
| Средняя | В режиме файла остаётся включён микрофон | AudioSpectrumPro/App/RootView.swift:13 |
| Средняя | Удалённая комната остаётся в сравнении и на картинке | AudioSpectrumPro/Features/Room/RoomScreen.swift:32 |
| Средняя | Тюнер оставляет старую ноту при выборе другой струны | AudioSpectrumPro/Features/Tuner/TunerModel.swift:208 |
| Средняя | В новый замер громкости попадает звук до сброса | AudioSpectrumPro/Features/Levels/Measuring/MeterFeed.swift:63 |
| Средняя | График громкости теряет громкий конец файла | AudioSpectrumPro/Features/Levels/Measuring/LoudnessHistogram.swift:83 |
| Средняя | Калибровка одного телефона применяется к другому той же модели | AudioSpectrumPro/Features/Levels/Calibration.swift:64 |
| Средняя | Шкала частот ошибается при подключении проводной колонки | AudioSpectrumPro/Features/Room/LevelStrip.swift:20 |
| Средняя | VoiceOver пропускает вторую комнату при сравнении | AudioSpectrumPro/Features/Room/RoomCharts.swift:39 |
| Средняя | Генератор игнорирует частоту с арабским десятичным разделителем | AudioSpectrumPro/Features/Generator/GeneratorModel.swift:147 |
| Средняя | На сайте шум продолжает играть после выбора тона | AppStore/site-src/js/site.js:653 |
| Средняя | Сравнение спектров запоминает тишину до первого замера | AudioSpectrumPro/Features/Spectrum/SpectrumModel.swift:128 |
| Средняя | Повторный сбой чтения грозит потерей истории замеров | AudioSpectrumPro/Features/Room/RoomStore.swift:27 |
| Средняя | Проверки переводов пропускают исчезновение целого языка | tools/l10n.py:81 |
| Средняя | Конфигурация сайта не обслуживает скрипт статистики | AppStore/deploy/nginx-audiospectrum.croscor.com.conf:25 |
| Средняя | Тесты интерфейса не проверяют переходы между экранами | AudioSpectrumProUITests/AudioSpectrumProUITests.swift:25 |
| Низкая | Ошибка выбора файла остаётся без сообщения | AudioSpectrumPro/Features/Levels/Views/FileView.swift:28 |
| Низкая | VoiceOver называет другую ноту при изменённом строе | AudioSpectrumPro/Features/Generator/FrequencyWheel.swift:147 |
| Низкая | В демонстрации эхо двух комнат звучит одновременно | AppStore/site-src/js/site.js:441 |
| Низкая | При ошибке удаления замера карточка закрывается без объяснения | AudioSpectrumPro/Features/Room/RoomModel.swift:206 |
| Низкая | При ошибке записи из экспорта пропадает таблица | AudioSpectrumPro/Features/Room/RoomScreen.swift:84 |
| Низкая | После удаления приложение предлагает занятое имя комнаты | AudioSpectrumPro/Features/Room/RoomResultView.swift:118 |
| Низкая | Справка о затухании обещает прочерк вместо примерной оценки | AudioSpectrumPro/Resources/ru.lproj/Room.strings:86 |

## Три улучшения перед выпуском

1. Проверять переходы между экранами на демонстрационном звуке. Сейчас AudioSpectrumProUITests/AudioSpectrumProUITests.swift:25 проверяет запуск. Начать со смены струны, режима файла и удаления комнаты. Затраты средние, около двух дней.
2. Зафиксировать перечни выпущенных языков приложения и сайта. Без русского перевода tools/l10n.py:81 и AppStore/site-src/build.py:539 пропустили 45 языков вместо 46. Затраты небольшие, около половины дня.
3. Проверять доставку скрипта статистики при подготовке сайта. Все 418 страниц запрашивают его, а AppStore/deploy/nginx-audiospectrum.croscor.com.conf:25 ищет файл, которого нет в сборке. Затраты небольшие, около половины дня.

## Границы проверки

Проверена ветка `feat/strict-site`. В ней нет MANIFEST.md, NEXT.md, JOURNAL.md и файлов GitHub Actions. Внешнюю очередь TestFlight и действующую конфигурацию сервера не проверяли.
Проверки сайта выполнены локально. Для кнопок в Node.js имитировали браузер и звук. Расчёты приложения проверяли на примерах в Python. Штатная проверка переводов прошла для 46 языков.
Не читали целиком все переводы, тексты магазина, сгенерированные страницы, стили и файлы оформления. Ссылки проверяли только внутри сборки.
В контейнере нет Swift и Xcode. Приложение и тесты XCTest не запускали. Звук на устройстве, поведение VoiceOver и работу с физическими микрофонами оценивали по исходникам.
