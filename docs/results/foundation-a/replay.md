# Воспроизведение 0.6.2-alpha

Достаточны Java 17, настроенный Forge 47.4.28 / Minecraft 1.20.1 и одноразовые тестовые каталоги из [GUIDE](../../../GUIDE.md). Перед каждой серией сохраните прежние результаты отдельно. Не используйте рабочий мир и не запускайте две сборки Gradle одновременно в этом каталоге. Offline требует заранее заполненного кэша.

## Автоматические проверки

```sh
python3 tools/check_docs.py
./gradlew --offline test --tests '*JournalTest' --tests '*LeaseTest' --tests '*SegmentTest'
tools/check --offline launcherTestJar
python3 tools/audit_jar.py
python3 tools/check_layers.py
python3 tools/lab.py guardNormal dependencyCheck integrity unload
python3 tools/lab.py guardEmpty guardBefore guardAfter guardSaved guardPublished
python3 tools/lab.py guardClosed guardClosedSaved guardUncertain guardSplitBlock guardSplitDrop guardSplitOwner
python3 tools/lab.py loan veto vetoMoved release
python3 tools/journal_faults.py
tools/journal_profile .work/replay062/disk 6400
python3 tools/benchmark.py integrity --sizes 10 100 --out .work/replay062/live
python3 tools/verify_migrations.py docs/results/foundation-a/external.txt --include61
```

Для A0 в отдельном чистом checkout d7309d8 запустить только JournalTest.intentAloneDoesNotFitLifecycle. Ожидается один отрицательный тест. В кандидате те же входные данные приводят к отказу до записи. Границу отдельной пары, тесты конкуренции и переполнения проверяют SegmentTest и LeaseTest. Метрики роста в times.csv и recovery.txt. Для сравнения с прежним профилем отфильтровать bare и joint у 10/100 в [0.6.1](../stability/live/short/measurements.json).

Для lab.py нужен ранее подготовленный run/lab с .disposable, loopback и принятыми условиями EULA. Самостоятельный exit 73 внутри этих режимов ожидается только в процессе с маркером инъекции. Родительский сценарий обязан завершиться успешно после проверки следующей JVM. Режим release создаёт исходный мир vetoMoved и запускает отдельные его копии для штатного возврата, исключения в слушателе после первого стека, смерти и аварийной остановки. Повторный запуск при частичной выдаче не должен создавать стек. Изменение количества предметов в посторонних слотах, повтор добычи или исчезновение UNCERTAIN считаются дефектом.

## Внешняя проверка и переносы

Профиль Modrinth с Forge 47.4.28 и отдельной JVM Java 17. Проверить контрольную сумму итогового JAR. Для основного клиента использовать только JAR из build/libs. Только для автоматизированных одноразовых экземпляров установить также локальный драйвер из build/driver. Не публиковать драйвер и не устанавливать его в пользовательские миры. Для каждого входа нужна собственная копия исходной тестовой папки saves/RebirthA с маркером .driver-world, пустой профиль с .disposable и настройки запуска `-Drebirth.test=true -Drebirth.delayMs=0 -Drebirth.scenario=MODE`. Входы с заранее созданными агентами, инвентарём и памятью, не произвольные миры. После DRIVER_OK сверить сохранённые сущности до и после и выполнить проверку экспорта командой выше.

| Источник | MODE | Контроль |
|---|---|---|
| 0.2.0, 0.2.1, 0.4.1 | upgrade | 9 → 10 дубовых брёвен |
| 0.3.0 | upgrade30 | 1 → 2 земли, crossings |
| 0.4.0 | upgrade40 | 2 → 3 земли, reports |
| 0.5.0 | upgrade50 | Пустая сумка, routes |
| 0.6.0, 0.6.1 | upgrade60 | 5 → 5 земли, concepts и supply, SUPPORTED r4 в FROZEN |

В репозитории только результаты и [валидатор](../../../tools/verify_migrations.py). Старые игровые профили, файлы миров, пути к библиотекам лаунчера и ключи не входят в поставку.

## Игровая приёмка автора

1. В одноразовом плоском мире днём выбрать взрослого жителя без груза и эффектов, дождаться остановки. Рядом оставить видимый блок земли на поверхности в пределах шести клеток и безопасный проход. Включить команды и, глядя на него, выполнить `/rebirth on`, затем `/rebirth area 6` и `/rebirth goal minecraft:dirt 1`.
2. Проверить в `/rebirth status` реальную работу и 1/1. Убедиться, что добытый блок исчез, а предмет учтён один раз. Пока житель загружен, штатно закрыть мир. После перезапуска вновь выбрать того же жителя, выполнить `/rebirth on` и `/rebirth reconcile`. Ожидается CLEAN_MATCH без автоматического продолжения.
3. Оставить второй доступный блок, снова разрешить `/rebirth area 6` и задать `/rebirth goal minecraft:dirt 2`. Ожидается 2/2. После остановки сервер должен сохранить прежний журнал в .pending.seg.0 и новое связанное поколение .pending.
4. Для отрицательного контроля использовать только копию этого выключенного мира. Перенести сегмент .seg.0 из копии в отдельную папку, оставив исходник нетронутым. Повторная сверка копии не должна показать CLEAN_MATCH. Новая цель на 3 не должна потреблять блок или увеличивать запас. Сохранить полную копию для разбора при любом расхождении. Не переносить файлы между разными сохранениями для снятия изоляции.
