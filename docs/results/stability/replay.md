# Повтор измерений 0.6.1

Запускать в корне репозитория, Java 17, Forge 47.4.28. Серверные сценарии используют отдельную JVM, локальные каталоги со знаком .disposable, принятые владельцем условия EULA и loopback. Не открывать два процесса на одном мире. Для каждого нового набора измерений нужен отдельный пустой каталог результатов.

```sh
mkdir -p .work/replay061
tools/check --offline launcherTestJar
python3 tools/check_docs.py
python3 tools/audit_jar.py
python3 tools/lab.py loan veto vetoMoved guardBefore guardAfter guardSaved guardPublished guardSplitOwner unload integrity
python3 tools/lab.py resourceFaults maintenance optics
python3 tools/lab.py conceptReview
python3 tools/lab.py conceptTrain >.work/replay061/concept
python3 tools/concept_report.py .work/replay061/concept
python3 tools/check_concept_report.py .work/replay061/concept
python3 tools/lab.py routeStudy >.work/replay061/route
python3 tools/route_report.py .work/replay061/route
python3 tools/lab.py routeNegative
python3 tools/lab.py fair64 hybrid64 need64 >.work/replay061/windows
python3 tools/orientation_report.py docs/results/stability/after.csv --stride
python3 tools/benchmark.py routes --sizes 500 --out .work/replay061/routes
python3 tools/benchmark.py concept --out .work/replay061/short
for n in 100 250 500
do
    python3 tools/benchmark.py sustain --sizes "$n" --out ".work/replay061/long$n"
done
```

Внешний клиент требует подготовленного профиля Modrinth. Использованный LauncherTest — отдельный стенд. Устанавливать его только в одноразовом экземпляре с локальной авторизацией тестовой среды. В основной JAR он не входит. Сценарии передаются через -Drebirth.test=true и -Drebirth.scenario с именем режима. Клиент для миграций загружает только сохранение RebirthA с .driver-world. Для проверки ориентации использовать walking при 30 и 90 FPS с -Drebirth.delayMs=0 и 100, angles при 30/100 и 90/0, crowd при 90/100. В CSV перед каждой строкой WALK_ ставить режим, FPS и задержку через запятую. Разные сценарии запускать в разных профилях. Никаких личных миров.

Длительный профиль выдаёт задания получения двух единиц на разных участках следующим группам примерно через каждые 1200 секунд. Предыдущая группа заканчивает свою работу, физические остатки остаются на месте. Цель ограничена 64, поэтому запас не изымается для искусственного продолжения опыта. Остальные жители размещаются плотнее для выделения независимых участков, каждая десятая позиция получает повторные обычные задания. Геометрия длительной серии отличается от короткой. В счётчик acquired попадает поддержанное определение, когда-либо подтверждённое в этом прогоне, supported означает доступность в момент выборки. peakCohortStudies измеряет максимум внутри одной группы. В PROGRESS simultaneous относится ко всем группам в момент замера. Контрольные срезы раз в 1200 тиков не доказывают непрерывную занятость между выборками.

[Внешние запуски](external.txt) и [сверка семи поколений](migrations.txt). Входы 0.2.0, 0.2.1, 0.3.0, 0.4.0, 0.4.1, 0.5.0 и 0.6.0. Проверены соответствующие сохранённые массивы каналов из ForgeData до и после штатной остановки с чтением файлов сущностей. Для 0.6.0 режим upgrade60 ожидает SUPPORTED r4 и оба FROZEN. Для остальных режимы upgrade, upgrade, upgrade30, upgrade40, upgrade, upgrade50 соответственно. Повтор сверки через python3 tools/verify_migrations.py docs/results/stability/external.txt. Байты сравниваются через длину и SHA-256. Сверка охватывает указанные экземпляры. Чистый запуск concept формирует и применяет знание в новой игре.
