# Foundation A.2 · Final Stabilization checkpoint

Дата контрольной точки — 2026-12-21 UTC. Ветка `foundation/admission-recovery`. Исходный baseline `150b43629d87ff53afcc9ba37f26f4cd58861b59`. Игровой HEAD до этого checkpoint был `1cb763e3a0fcdbc211d15aa6b8cb3608cddb5933`. Итоговая локальная ревизия этого отчёта — `00d048c859ba7408dd4f372f3fe66f34ee7722b4`.

## Вердикт

**PARTIAL / REVIEW_REQUIRED.** Работа подготовила воспроизводимый benchmark и локально проверила текущую ревизию. Она не закрывает Foundation A.2. FS02 остаётся INCONCLUSIVE, FS03 не получил требуемой продолжительной серии, а FS04 не имеет независимого полного отчёта на итоговой ревизии. Авторская и архитектурная приёмка не выполнялись.

## Изменения

Производственный код не изменён. Добавлен только `tools/admission/controlled.py`, который запускает отдельное 60-секундное active-окно на чистом checkout, получает managed lease, сохраняет host load и связывает evidence receipt с revision и артефактами. Обновлены task/protocol и этот отчёт. `Rebirth-0.1.0-alpha-Audit.zip` оставлен нетронутым и не включён.

## FS01 · controlled benchmark

Методика из `protocol.md` выполнена полностью. Проведено 18 последовательных окон, по три baseline и три candidate для каждого размера. Каждое окно имело 60 секунд измерения после сохранения на тике 120, плоский seed 23456, peaceful, Java 17, Forge 47.4.28, отдельный disposable world и host-load snapshot. Порядок был `A/B/B/A/A/B` для 100, `B/A/A/B/B/A` для 250 и `A/B/B/A/A/B` для 500.

| Жители | baseline median p95 | candidate median p95 | Δ | baseline p99 | candidate p99 | вывод |
|---:|---:|---:|---:|---:|---:|---|
| 100 | 6.8125 ms | 7.2117 ms | +5.86% | 10.24–10.81 | 10.33–14.17 | INCONCLUSIVE |
| 250 | 4.2059 ms | 5.7832 ms | +37.50% | 8.69–10.71 | 9.67–13.48 | INCONCLUSIVE |
| 500 | 10.8524 ms | 10.0415 ms | −7.47% | 15.69–16.12 | 13.09–16.85 | INCONCLUSIVE |

Все 18 окон имели TPS 20.0–20.024, `completed == goals`, нулевой `balance`, а физические записи сохранили парные INTENT/terminal counters. Разброс и разнонаправленный результат не позволяют присвоить `NO_MATERIAL_REGRESSION` или `REGRESSED`. Это исследование не измеряет долгосрочное starvation и не отделяет все фоновые нагрузки Apple M4. Первичные строки находятся в `benchmark.csv`, полные JSON и receipts сохранены локально в `.work/fs/*-*-*/`.

Проверка причины не завершена. Кодовые направления для следующего ревью остаются `Residents.cycle`, `OperationGuard.recoveryBudget`, reservation/admission, worker completion, file sync и temporary objects. Цена instrumentation не была вычтена.

## FS02 · exactsupply

Исторические четыре отрицательных CI-результата и восемь `PICKUP_ITEM ... NO_EVIDENCE` сохранены в `docs/results/admission/ci.txt`, `review.md` и `trials.txt`. Новая независимая серия на baseline, failed CI revision и candidate не завершена. Причина расхождения между наблюдением и физической досягаемостью не установлена, исправление не вносилось, assertions и лимиты не ослаблялись. Статус `INCONCLUSIVE`.

## FS03 · sustained admission and recovery

Существующие 27 изолированных аварийных сценариев и контрольные группы 64/65 из P9 остаются доказательствами предыдущей передачи. Они не заменяют новую 10–15-минутную серию с измерением обслуживания каждого владельца, возраста очередей, утечек ресурсов и освобождения reservations. Требуемая новая серия на 600 секунд не запускалась на этой checkpoint. Статус `PARTIAL`.

## FS04 · independent review

Полного независимого read-only cumulative review диапазона `150b436..00d048c` с отдельным reviewer handoff нет. Предыдущие ревью отдельных приращений сохранены в `docs/results/admission/review.md`, но не считаются итоговым FS04. Статус `BLOCKED`. Никакие выводы о полном отсутствии дефектов не сделаны.

## FS05 · local verification

На чистом detached worktree `.work/fs/verify` для `00d048c` выполнено `python3 tools/prepare.py` и `tools/check clean --no-daemon` под managed RDI lease. Результат — 98 JUnit, 109 обязательных Forge GameTest, production JAR audit и digest:

`14acc838b965b9528449804c7f63caa943d6b951ae1dea09c3e5b99885b407c6`

`python3 tools/check_docs.py` прошёл. `python3 tools/engineering/verify.py` прошёл 11/11 RDI probes. Локальный Forge check на `00d048c` прошёл. Первичная Actions попытка `50901717518` на `18f8d0e` упала на одном `revoke` GameTest, а rerun `50902799001` на `cba2779` завершился успешно. Это расхождение сохранено как flaky CI observation и не является доказательством исправления причины. Публичная ветка и PR не объявляются закрытыми и не сливаются этим checkpoint.

## FS-T01–FS-T20

| ID | Статус | Фактическое основание |
|---|---|---|
| FS-T01 | PASS | baseline, branch, PR head, dirty state и authority проверены |
| FS-T02 | PASS | 18 controlled paired windows |
| FS-T03 | INCONCLUSIVE | разброс p95 и разнонаправленные tails |
| FS-T04 | INCONCLUSIVE | причина performance/exactsupply не установлена |
| FS-T05 | INCONCLUSIVE | exactsupply сохранён, новая causal reproduction отсутствует |
| FS-T06 | PASS | исторические отрицательные результаты сохранены |
| FS-T07 | PARTIAL | прошлые 64/65 контроли, без новой sustained серии |
| FS-T08 | PASS | существующие recovery/release сценарии и local Forge controls |
| FS-T09 | PASS | managed leases, receipts и RDI 11/11 |
| FS-T10 | PASS | 18/18 balance=0, локальные физические тесты |
| FS-T11 | PASS | uncertain publication controls сохранены и прошли текущую проверку |
| FS-T12 | BLOCKED | отсутствует независимый итоговый review handoff |
| FS-T13 | UNKNOWN | новые блокирующие замечания не исправлялись |
| FS-T14 | PASS | 98 JUnit и 109 Forge на 00d048c |
| FS-T15 | PARTIAL | предыдущие 27 сценариев сохранены, новые не добавлены |
| FS-T16 | PASS | remapped production JAR audited, digest выше |
| FS-T17 | PARTIAL | benchmark receipts и Forge receipt связаны, complete FS evidence chain отсутствует |
| FS-T18 | PARTIAL | benchmark telemetry сохранена, полная стоимость RDI не измерена |
| FS-T19 | PASS | local CI PASS; initial Actions failure preserved, rerun 50902799001 succeeded |
| FS-T20 | PARTIAL | этот handoff подготовлен, авторское решение открыто |

## Следующий шаг

Не менять игровые контракты и не оптимизировать production code по одному шумному benchmark. Сначала провести отдельный read-only FS04 на закреплённом `00d048c`, затем получить авторское решение о продолжении FS02/FS03. Foundation A остаётся открытой. Merge, release и публикация JAR не выполнялись.
