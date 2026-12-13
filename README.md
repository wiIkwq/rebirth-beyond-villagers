# Rebirth: Beyond Villagers

Minecraft Java 1.20.1 · Forge 47.4.28 · Java 17 · 0.0.1-alpha

Локальный проект одного мода `rebirth_beyond_villagers`. Рабочее пространство Java
`dev.rebirth.beyondvillagers` временное. Сборка через Gradle Wrapper 8.8.

[Master Plan v10](docs/Rebirth_Master_Plan_v10.md) сохранён без правок.
По решению автора текущий Mod ID заменяет исторический `rebirth` из D-001
и примеров D-075. [Журнал](docs/LOG.md) содержит результаты испытаний.

## Запуск

Требуются JDK 17 и Python 3 для сценариев стенда. Системный Gradle не нужен.
Запускать из корня проекта. Первое разрешение зависимостей загружает MDK и ресурсы игры.

```sh
python3 tools/prepare.py
./gradlew clean build
tools/check
./gradlew runClient
```

`tools/check` выполняет build, JUnit и GameTest и проверяет, что тесты действительно обнаружены.
Отчёты Gradle лежат в `build/reports/tests/test/` и `build/check.log`. Готовый мод находится
в `build/libs/rebirth_beyond_villagers-0.0.1-alpha.jar`. Обычный запуск не заменяет жителей.
Для проверки выделенного сервера использовать `./gradlew runServer`. Локальные серверы
используют собственные каталоги и требуют принятой владельцем Minecraft EULA.
Файлы согласия, миры, ключи и библиотеки Minecraft не входят в Git.
После первого запуска клиента и выполнения первоначальной настройки
`./gradlew -Psmoke smokeClasses runServer runClient` проверяет старт с автоматическим выходом.
В логе должны появиться запуск и остановка логического сервера и REBIRTH_MENU_READY.

## Слои

| Каталог | Содержимое |
|---|---|
| src/domain | Чистая Java. Компиляция только с JDK, без игрового API |
| src/main | Вход Forge, часы сохранения, конфигурация, загрузка каталога, граница наблюдений |
| src/test | JUnit 5 |
| src/gametest | Игровые проверки, пробная сущность, исполнитель и лабораторный сервер |
| src/smoke | Одноразовые проверки запуска |
| tools | Локальные сценарии проверки и измерений |

Только domain и main входят в распространяемый JAR. Модульная граница обеспечена classpath.
Нормативный план хранится в docs. Журнал и отчёты фиксируют наблюдения, версии и ограничения.

## Воспроизведение экспериментов

1. Подготовить пустые каталоги через `tools/prepare.py`. Сценарий оставляет существующие каталоги без изменений.
2. Использовать одноразовый выделенный сервер в `run/lab`. Проверить наличие разрешённого локального eula.txt. Команда `python3 tools/lab.py unload before after saved` запускает выгрузку, затем три контролируемые аварии и три повторных старта. **Только тестовый процесс** с маркерами .disposable и .inject-* завершает работу с кодом 73. Сценарий ожидает этот код, проверяет восстановление и сохраняет предыдущие миры стенда в run/lab/archive. Обычный JAR не включает этот код.
3. `python3 tools/lab.py load` запускает серию популяций. Не соединять режимы lab и smoke.
4. Для независимого контроля нужны локальный server.jar 1.20.1 в run/vanilla и установки Forge 47.4.28 с unix_args.txt в run/control и run/forge. Только в последнем каталоге в mods помещается JAR проекта. Не открывать рабочие миры в тестовом режиме. Следующие команды собирают локальный счётчик JMX без открытого порта, запускают серверы и сохраняют CSV.

```sh
javac -d run tools/Sample.java
echo 'Premain-Class: Sample' > run/manifest
jar cfm run/sample.jar run/manifest -C run Sample.class
for trial in 1 2 3; do
  for version in vanilla control forge; do
    python3 tools/server.py "$version" "b$trial" || exit 1
  done
done
python3 tools/results.py
```

[Протоколы и результаты](docs/REPORT.md) · [Открытые вопросы](docs/OPEN.md)

Для дополнительной проверки одиночной игры в режиме smoke можно подготовить в
`run/client/saves/rebirth_smoke` отдельную копию тестового мира с пустым файлом
`.disposable`. Этот режим открывает только отмеченную копию и выходит после 20 клиентских
тиков с загруженным игроком. В журнале появляется `REBIRTH_INTEGRATED_JOINED`.
Без файла-маркера проверка ограничивается главным меню.
