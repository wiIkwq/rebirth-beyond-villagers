# Ручная приёмка Rebirth 0.4.1-alpha

Minecraft Java 1.20.1, Forge 47.4.28, Java 17, только JAR Rebirth. Для каждой пробы ниже создайте отдельный одноразовый плоский мир, стандартная высота ног −60, открытое поле без деревни и других существ, команды включены. Не устанавливайте тестовый драйвер. На сервере нужен тот же JAR с Observer 4. Проще проверять в одиночной игре.

| Проба | Что записать |
|---|---|
| 1 · поворот | Первый прямой и следующий косой отрезки |
| 2 · запас | 1 → 4 → 8 → CLEAN_MATCH → 9 |
| 3 · EL | Два подбора, SUPPORTED и проверка §6 после перезапуска |
| 4 · OL | Стена, открытый обзор, OBSERVED и §6 |
| 5 · CL | Отдельно два мира с ответом и без него. До тренировки пропустите три последние команды подготовки |

## Подготовка каждой пробы

Вводите команды по одной. Не стойте на пути и не подбирайте предметы. После вызова жителя выберите его сразу. Если он ушёл, верните его на старт до выдачи цели. Для каждого нового сеанса EL, OL и CL исходно OFF.

```mcfunction
/gamemode creative
/difficulty peaceful
/gamerule doMobSpawning false
/time set day
/gamerule doDaylightCycle false
/tp @s 0.5 -60 0.5 0 0
/summon villager 0.5 -60 4.5 {Tags:["student"]}
/rebirth on @e[type=villager,tag=student,limit=1]
/tp @e[type=villager,tag=student,limit=1] 0.5 -60 4.5
```

**Observer 4.** Нажмите O (Щ), включите блоки, фокус и память. Сравните HUD и `/rebirth status`. Запишите UUID из Agent. Проверьте `/rebirth hide`, затем `/rebirth show`. Работа продолжается при скрытом HUD, после показа виден текущий житель. `/rebirth off` завершает сеанс. Дефект — старые метки другого жителя, остановка задачи при hide или выдача скрытого объекта за текущее наблюдение.

**Общее правило.** После каждой цели дождитесь COMPLETED и сравните сумку через `/rebirth status`. Число в goal — итоговый запас. Запишите первую остановку, число сбоев и остаток на земле. При OUTCOME_UNCERTAIN, NEEDS_RECONCILIATION или несовпадении контрольной записи остановитесь, сохраните копию мира с журналами, не повторяйте действие и не удаляйте .pending. [Сверка](../results/041/checkpoints.md).

## 1. Движение и поворот

```mcfunction
/tp @s 5.5 -58 -0.5 42 13
/tp @e[tag=student,limit=1] 0.5 -60 4.5 0 40
/setblock 0 -60 1 oak_log
/rebirth area 6
/rebirth goal minecraft:oak_log 1
```

После 1/1 выполните второй отрезок.

```mcfunction
/execute at @e[tag=student,limit=1] run summon item ~3 ~0.05 ~2 {Item:{id:"minecraft:oak_log",Count:1b},Motion:[0d,0d,0d]}
/rebirth area 6
/rebirth goal minecraft:oak_log 2
```

Ожидаются разворот на первом прямом участке, затем косой подход, 2/2. Корпус следует смещению. Наклон к блоку после остановки допустим. Если житель скользит боком или спиной весь прямой участок, запишите видео с начала движения и FPS. Прохождение сквозь препятствия или скачок позиции также требуют фиксации.

## 2. Запас и штатный перезапуск

```mcfunction
/fill -1 -60 6 -1 -57 6 oak_log
/fill 1 -60 6 1 -57 6 oak_log
/rebirth area 6
/rebirth goal minecraft:oak_log 1
```

После 1/1 дайте `/rebirth goal minecraft:oak_log 4`, после 4/4 — `/rebirth goal minecraft:oak_log 8`. Для одновременного сравнения с внешним стендом можно включить `/rebirth learning on` перед первой целью. В отдельной проверке запаса оставьте OFF.

**Перезапуск с материальными операциями.** На 8/8 запишите UUID и сумку, выполните `/rebirth off`, оставайтесь рядом, штатно сохраните мир, выйдите и перезапустите клиент или сервер. Войдите в этот же мир без повторного summon.

```mcfunction
/rebirth on @e[type=villager,tag=student,limit=1]
/rebirth status
/rebirth reconcile
```

Дождитесь CLEAN_MATCH, того же UUID и восьми брёвен. Старая цель сама не запускается. Только после сверки поставьте девятое бревно на свободной клетке.

```mcfunction
/execute at @e[tag=student,limit=1] run setblock ~ ~ ~2 oak_log
/rebirth area 6
/rebirth goal minecraft:oak_log 9
```

Ожидается 9/9. Потеря или удвоение запаса, самопроизвольный повтор, остановка на 7/8 при доступном остатке — повод сохранить состояние до вмешательства.

## 3. EL · собственный опыт

После общей подготовки включите только EL. Перед второй парой команд дождитесь 1/1.

```mcfunction
/rebirth learning on
/rebirth area 6
/summon item 3.5 -59.97 4.5 {Item:{id:"minecraft:dirt",Count:1b},Motion:[0d,0d,0d]}
/rebirth goal minecraft:dirt 1
```

```mcfunction
/summon item 0.5 -59.97 4.5 {Item:{id:"minecraft:dirt",Count:1b},Motion:[0d,0d,0d]}
/rebirth goal minecraft:dirt 2
```

На ровном пути с пустой рукой ожидаются 2/2, EL ON, примерно шесть принятых обычных шагов, SUPPORTED 8t. При SPARSE сохраните статус и проверьте центр, опору и прерывания. Повторите процедуру перезапуска из §2 с двумя единицами земли. После CLEAN_MATCH выполните `/rebirth learning frozen`, затем §6 с целью 3.

## 4. OL · наблюдение через стену и без неё

После общей подготовки используйте отдельный неподвижный манекен Vanilla. Только манекен demo перемещается командами стенда. Ученик получает обычные оптические кадры. Нужны разрешённые командные блоки.

```mcfunction
/rebirth observation on
/gamerule commandBlockOutput false
/fill -3 -60 6 3 -57 6 stone
/summon villager -0.5 -60 7.5 {NoAI:1b,Tags:["demo"]}
```

Через секунду выполните проход туда и обратно по командам ниже. После **каждой** установки блока подождите 2–3 секунды перед его удалением. Проверить движение можно командой `/data get entity @e[tag=demo,limit=1] Pos`. X меняется примерно от −0,5 до 2,44 и обратно.

```mcfunction
/setblock 6 -60 0 repeating_command_block{auto:1b,Command:"execute positioned 2.5 -60 7.5 as @e[type=villager,tag=demo,distance=0.1..5,limit=1] at @s run tp @s ~0.14 ~ ~"}
/setblock 6 -60 0 air
/setblock 6 -60 0 repeating_command_block{auto:1b,Command:"execute positioned -0.5 -60 7.5 as @e[type=villager,tag=demo,distance=0.1..5,limit=1] at @s run tp @s ~-0.14 ~ ~"}
/setblock 6 -60 0 air
```

Сделайте две пары за стеной. В `/rebirth status` должно остаться OL ON n=0/0. Выполните `/fill -3 -60 6 3 -57 6 air`. Через секунду повторите три пары на виду. Ожидаются до шести записей и OBSERVED 8t после минимум трёх согласованных эпизодов двух направлений. Дефект — рост счётчика за стеной. Если счётчик не растёт на виду, проверьте движение манекена, паузы, освещение, опору и отсутствие второго силуэта.

Запишите n, выполните `/rebirth off`, сохраните и перезапустите этот мир. Выберите того же student через `/rebirth on @e[type=villager,tag=student,limit=1]`, проверьте UUID и `/rebirth reconcile`. Здесь до первой материальной операции ожидается NO_JOURNAL. Включите `/rebirth observation frozen`, повторите одну пару. Число записей сохранено и не растёт. Перейдите к §6 с целью 1.

## 5. CL · сообщение и тишина

Два новых мира с одинаковыми условиями. В каждом выполните общую подготовку **только до призыва student**, чтобы ученик не видел тренировку. Подготовьте отправителя. Между двумя целями дождитесь 1/1.

```mcfunction
/summon villager 0.5 -60 7.5 {Tags:["speaker"]}
/rebirth on @e[tag=speaker,limit=1]
/tp @e[tag=speaker,limit=1] 0.5 -60 7.5
/rebirth learning on
/rebirth area 6
/summon item 3.5 -59.97 7.5 {Item:{id:"minecraft:dirt",Count:1b},Motion:[0d,0d,0d]}
/rebirth goal minecraft:dirt 1
```

```mcfunction
/summon item 0.5 -59.97 7.5 {Item:{id:"minecraft:dirt",Count:1b},Motion:[0d,0d,0d]}
/rebirth goal minecraft:dirt 2
```

После 2/2 и SUPPORTED выберите нового ученика и подключите видимого собеседника. Peer автоматически получает EL FROZEN и CL ON.

```mcfunction
/summon villager 0.5 -60 4.5 {Tags:["student"]}
/rebirth on @e[tag=student,limit=1]
/rebirth peer @e[tag=speaker,limit=1]
/tp @e[tag=speaker,limit=1] 0.5 -60 7.5
/rebirth communication on
```

- **Открытый проход.** Выполните §6 с целью 1. Ждите CL ON n=1, REPORTED 8t, Q=1 R=1 X=0. Запишите статус, уберите оставшийся блок командой `/setblock 0 -60 3 air`. После перезапуска по §2 и CLEAN_MATCH не подключайте peer. Введите `/rebirth communication frozen`, повторите §6 с целью 2. Ожидаются n=1 и Q=0 R=0.
- **Стена.** Во втором мире после peer и до §6 выполните `/fill -3 -60 6 3 -57 6 stone`. Выполните §6 с целью 1. Ожидаются Q=1 R=0, n=0, добыча блока. Вопрос сам по себе не означает доставку. Дефект — новое сообщение или REPORTED за стеной.

## 6. Одинаковая проверка выбора для EL, OL и CL

До начала верните выбранного ученика в центр. Подождите секунду до постановки цели. Оба источника должны быть видны. Введите только одну команду goal из таблицы.

```mcfunction
/tp @e[tag=student,limit=1] 0.5 -60 4.5
/rebirth area 6
/summon item 2.5 -59.97 4.5 {Item:{id:"minecraft:dirt",Count:1b},Motion:[0d,0d,0d]}
/setblock 0 -60 3 dirt
```

| Проба | Цель |
|---|---|
| OL или первый CL | `/rebirth goal minecraft:dirt 1` |
| CL после перезапуска | `/rebirth goal minecraft:dirt 2` |
| EL после перезапуска | `/rebirth goal minecraft:dirt 3` |

При применимой цене 8t ожидаются подбор готовой земли, целый соседний блок и «смена источника». Исключение — закрытый CL без ответа. Проверьте `/rebirth status`. FROZEN должен читать прежний опыт без роста общего числа записей. Сохраните скриншоты до и после перезапуска. Если изменились UUID, итоговый запас или число записей в FROZEN, зафиксируйте расхождение. После завершения используйте `/rebirth off`.

Для каждой пробы запишите версию, UUID, условия, ожидаемый и фактический результат, первую ошибку и решение «принято / замечание / не проверено». [Что проверено автоматически](../results/041/final/review.md).
