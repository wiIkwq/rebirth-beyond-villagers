# Проверки Pre-Learning Readiness · 0.1.2-alpha

Java 17, Minecraft 1.20.1. Испытания проводятся на копии проекта или в одноразовых каталогах. Файлы содержат только отобранные строки стендов. Сводка и различия с ручными наблюдениями — в [отчёте](../../REPORT.md).

| Файл | Назначение |
|---|---|
| [before.csv](before.csv) | Перенос сценариев QuantityTests на прежнее поведение 0.1.1, включая зафиксированные отказы |
| [quantity.csv](quantity.csv) | Промежуточный прогон после правок добычи и ожидания, до обработки инерции |
| [impulse.csv](impulse.csv) | Сначала отказ до исправления, затем три прогона импульса +0,45 по X. Строка IMPULSE содержит число сбоев и конечную горизонтальную скорость |
| [final.csv](final.csv) | QuantityTests в итоговом чистом прогоне. A-step фиксирует изменение счётчика действий, включая смену цели. B проверяет запас 3 и одно верхнее бревно. C-react снимается через 160 тиков после размещения ресурсов |
| [check.txt](check.txt) | Вывод tools/check clean launcherTestJar, SHA-256 локального JAR |
| [boundary.csv](boundary.csv) | BOUNDARY, EDGE и POINT из того же build/check.log. Проверка пар через tools/boundary.py, функция extract. EDGE и POINT проверяются самими GameTest |
| [recovery.txt](recovery.txt) | Пары процессов Forge. LAB_FAULT_READY предшествует halt(73), LAB_REVIEW относится к снимку до попытки нового допуска, LAB_RESULT содержит физический контроль стенда |
| [production.txt](production.txt) | Клиент вне ForgeGradle, отдельный LauncherTest. Проверено равенство UUID внутри пары запусков до замены на AGENT. STOCK_CONFIRMED содержит сценарий, возраст сеанса в тиках клиента и итог по HUD. Эти тики нельзя напрямую сравнивать со временем GameTest |

QUANTITY содержит имя пробы, тик GameTest, фазу, причину, запас, попытки, сбои, пробуждения, раскрытые узлы GOAP, шаги поиска маршрута, число видимых допустимых источников и последний результат. AIM содержит тик, тип, пробную высоту луча от основания, тип попадания, смещение попадания по Y и совпадение блока. Это независимые контрольные лучи. CELL_CROSSING содержит состояние и фактическое приращение.

Команды из корня проекта после подготовки одноразового локального стенда по инструкции проекта

```sh
tools/check clean launcherTestJar
PYTHONPATH=tools python3 -B -c 'from boundary import extract; extract("build/check.log",False)'
python3 tools/lab.py guardNormal guardEmpty guardBefore guardAfter guardSaved guardPublished guardClosed guardClosedSaved guardUncertain guardSplitBlock guardSplitDrop guardSplitOwner
```

Ждать окончания каждого запуска Gradle перед следующим в том же дереве сборки. Серверный стенд требует отдельного run/lab с маркером .disposable, локальным loopback и подготовленным сервером. Три случая Split моделируют уже разошедшиеся данные. Они не отключают питание устройства.

## Нагрузочный контроль

[load.csv](load.csv) содержит строки CASE и WINDOW из отдельного запуска `python3 tools/lab.py reliability` в одноразовой копии проекта. [summary.csv](summary.csv) получен функцией summarize из tools/reliability.py. CASE содержит радиус, размер группы, длину окна, индекс жителя, фазу, причину, состояние исходного дропа, его удаление от блока, запас, попытки, сбои, устаревшие планы, действия, тик завершения, число осмотренных и исключённых позиций. WINDOW хранит радиус, размер группы, длину окна, завершения, пик очереди, максимальный возраст и TPS за окно. Признаки исходного дропа в сводке относятся к незавершённым целям. Удаление предмета не устанавливает его получателя. Геометрия описана в [ReliabilityTrial](../../../src/gametest/java/dev/rebirth/beyondvillagers/ReliabilityTrial.java).

## Дополнительная проверка перед передачей

[under-log-before.csv](under-log-before.csv) содержит случай пяти отказов в последовательности A и изолированную пробу при смещении на 1,24 блока. EDGE_CONTACT хранит видимость оптической точки, контакт габаритов и прямую ванильную видимость. RELEVANT хранит тик, попытку, причину отклонения и число действий. [recheck.txt](recheck.txt) соединяет повторный контроль штатного выхода, UNCERTAIN и целевые строки GameTest на 6e01775. К этому же коммиту относятся check.txt, final.csv, boundary.csv и production.txt. Полная аварийная серия recovery.txt, load.csv и summary.csv относятся к 6fc5702 до изменения выбора стороны подбора.
