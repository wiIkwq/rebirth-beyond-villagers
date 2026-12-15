# Матрица 0.4.0 → 0.4.1

На b9ef3a2 совпали локальный SHA-256 и повторная сборка с тестовым репортёром. [Имена и результат](baseline.txt), [отрицательные контроли](negative.txt). Вся матрица относится к профилю tools/check. PASS означает конкретную проверку, PARTIAL означает границу контракта, NOT_RUN означает отсутствие прямого измерения, NOT_APPLICABLE означает отсутствие соответствующего режима. FAIL фиксируется в журнале первого отказа. Для 0.4.1-alpha на 762cdba применимы только имена из [JUnit](junit.txt) и [GameTest](integration.txt). Строки T, R и INV намеренно ограничены областью сценариев. NOT_RUN у Q означает отсутствие отдельной приёмки вопроса владельцем. Вопросы Q открыты, владелец, этап и ожидаемое доказательство привязаны к строкам [R-17](../../architecture/FOUNDATION.md#r-17). Для T действуют полные критерии [R-16](../../testing/ACCEPTANCE.md#r-16).

| ID | Статус | Покрытие или граница |
|---|---|---|
| INV-01 | PARTIAL | Residents |
| INV-02 | PARTIAL | BoundaryTests |
| INV-03 | PARTIAL | AwakeTests |
| INV-04 | PARTIAL | LeaseTest |
| INV-05 | PARTIAL | checkBoundaries |
| INV-06 | PARTIAL | QuantityTests |
| INV-07 | PARTIAL | CatalogTests |
| INV-08 | NOT_APPLICABLE | Нет модели старения |
| INV-09 | PARTIAL | JobsTest |
| INV-10 | PARTIAL | GuardTrial отдельно |
| INV-11 | NOT_RUN | Решение автора |
| INV-12 | NOT_APPLICABLE | Нет ускорения |
| R-01 | NOT_RUN | Ревью автора |
| R-02 | PARTIAL | checkBoundaries |
| R-03 | PARTIAL | RcmTest |
| R-04 | PARTIAL | DeltaTest |
| R-05 | PARTIAL | BoundaryTests |
| R-06 | PARTIAL | ResidentTests |
| R-07 | PARTIAL | IndexTests |
| R-08 | PARTIAL | CatalogTests |
| R-09 | PARTIAL | Demand |
| R-10 | PARTIAL | PlanningTest |
| R-11 | PARTIAL | ClockTest |
| R-12 | PARTIAL | WalkingTests |
| R-13 | PARTIAL | LeaseTest |
| R-14 | PARTIAL | JournalTest |
| R-15 | PARTIAL | Профиль Forge |
| R-16 | PARTIAL | Сценарии |
| R-17 | PARTIAL | Реестр |
| T-01 | PARTIAL | Knowledge Boundary |
| T-02 | PARTIAL | Knowledge Boundary |
| T-03 | PARTIAL | Basic Activity |
| T-04 | PARTIAL | Basic Activity |
| T-05 | PARTIAL | Competition |
| T-06 | PARTIAL | Recovery, Competition |
| T-07 | PARTIAL | Environmental Changes |
| T-08 | PARTIAL | Recovery |
| T-09 | PARTIAL | Environmental Changes |
| T-10 | PARTIAL | Knowledge Boundary |
| T-11 | PARTIAL | Continuous Activity |
| T-12 | PARTIAL | Persistence |
| T-13 | PARTIAL | Recovery |
| T-14 | PARTIAL | Learning |
| T-15 | PARTIAL | Basic Activity, Learning |
| T-16 | PARTIAL | Continuous Activity |
| T-17 | PARTIAL | Knowledge Boundary |
| T-18 | PARTIAL | Basic Activity |
| T-19 | PARTIAL | Continuous Activity |
| T-20 | PARTIAL | Environmental Changes |
| T-21 | PARTIAL | Continuous Activity |
| T-22 | PARTIAL | Basic Activity |
| T-23 | PARTIAL | Basic Activity |
| T-24 | PARTIAL | Basic Activity |
| T-25 | PARTIAL | Knowledge Boundary |
| T-26 | PARTIAL | Recovery |
| T-27 | PARTIAL | Persistence, Competition |
| T-28 | PARTIAL | Recovery |
| T-29 | PARTIAL | Persistence |
| T-30 | PARTIAL | Environmental Changes |
| Q-01 | NOT_RUN | Архитектор и RCM: точные типы, грамматика, сериализация, количественный планировщик / Foundation + 03,06 · Phase 00–02 · Схема, совместимость, T-02/T-08/T-24. |
| Q-02 | NOT_RUN | Архитектор и Entity strategy, Forge 47.x build, физические действия, XP/конверсия / 01,07,21 · Phase 00 · Прототипы, выбрать и обосновать подход, T-04/T-12/T-23. |
| Q-03 | NOT_RUN | Архитектор и Gateway, права, фильтрация отказов и side channels / 02,07,16 · Phase 00–01 · T-01/T-17, threat model и тесты. |
| Q-04 | NOT_RUN | Архитектор и Время, активные/удалённые агенты, sleep/time commands, ускорение / 17,14 · Базовый контракт Phase 00; полная политика до 17 · T-11; не обещать 2800 TPS. |
| Q-05 | NOT_RUN | Архитектор и Транзакции, leases, аварийная сверка, модовые адаптеры / 07,18,21 · Phase 00–02 · T-05/T-06/T-12, пределы гарантий. |
| Q-06 | NOT_RUN | Архитектор и Бюджеты, очереди, workers, fairness, LLM-квоты / 01,06,17 · Phase 00 и каждый этап · Baseline + T-16; измеримые лимиты после тестов. |
| Q-07 | NOT_RUN | Архитектор и Сенсоры, свет, слух, покрытие, формы, маски / 02 · Phase 01 · T-01/T-20, метрики точности и нагрузки. |
| Q-08 | NOT_RUN | Архитектор и AVS/Solid/Void/AHF, идентичность, кэш / 02 · Phase 01 и расширение · T-09, графы и частичное сопоставление на эталонах. |
| Q-09 | NOT_RUN | Архитектор и FKB, JSON, импорт, онтология, причинность и reload / 03,21 · Phase 00–02; расширять по фазам · T-18, проверка правил по реальным механикам. |
| Q-10 | NOT_RUN | Архитектор и Belief, доказательства, оценки, индексы и память / 03,04,18 · Phase 01–03 · T-10/T-21, измерения и калибровка. |
| Q-11 | NOT_RUN | Архитектор и Потребности, характер, utility, переходы целей / 01,05,10 · Phase 02–04 · T-19/T-22, длительные сценарии. |
| Q-12 | NOT_RUN | Архитектор и Планирование, прогноз, поиск вариантов, compositional design / 06,12 · Phase 02 и 07 · T-08/T-13/T-15, ограниченные модели и эксперименты. |
| Q-13 | NOT_RUN | Архитектор и LLM провайдер, формат, защита, replay, стоимость / 06,21 · До включения LLM · T-03, замеры и политика данных. |
| Q-14 | NOT_RUN | Архитектор и RAP, навигация, физические контроллеры, транспорт / 07 · Phase 02 и расширение · T-04/T-07, сравнительные бенчмарки. |
| Q-15 | NOT_RUN | Архитектор и Добыча, производственные партии, станки, World Overlay / 07,11,12 · Phase 02–07 · T-04/T-05/T-13/T-15. |
| Q-16 | NOT_RUN | Архитектор и Learning: создание/проверка/оптимизация навыков, наследование опыта / 08 · Обсуждение 08, Phase 03 · T-14/T-15; без новых утверждённых механизмов сейчас. |
| Q-17 | NOT_RUN | Архитектор и Коммуникация, доверие, договоры, Blackboard, конфликты / 09,16 · До Phase 05 · Сценарии доставки/отказа/ложных сведений, T-17. |
| Q-18 | NOT_RUN | Архитектор и Экономика, права, территории, институты / 11–15 · До соответствующей фазы · Проверки добровольности, прав, ресурсов и эмерджентности. |
| Q-19 | NOT_RUN | Архитектор и Рождение, родительство, рост, наследование, дети / 14 · До Phase 08 · Наблюдаемые ограничения, родословная, T-21. |
| Q-20 | NOT_RUN | Архитектор и Хранилище, миграции, архив, backups, согласованность с Minecraft / 18 · Минимум Phase 00; полная схема до расширения · Fault injection, T-12/T-21. |
| Q-21 | NOT_RUN | Архитектор и Observer, логирование, доступ, тестовый стенд / 19,20 · Phase 00 и постоянно · T-17/T-23, воспроизводимый отчёт. |
| Q-22 | NOT_RUN | Архитектор и Лицензии, зависимости, API сторонних модов, конфигурация / 21 · До включения соответствующей зависимости · Зафиксированный источник, версия, лицензия, адаптер и тесты. |
| Q-23 | NOT_RUN | Архитектор и Стратегия абстракции, загрузка чанков и согласование с физическим миром / 17 · До любых абстрактных материальных эффектов · Отдельное решение автора, проверка эквивалентности/ограничений. |
| Q-24 | NOT_RUN | Архитектор и Целевые числовые пороги качества, населения, памяти, скорости / 20,22 · После baseline каждого этапа · Воспроизводимые измерения, явно утверждённые пределы. |
| Q-25 | NOT_RUN | Архитектор и Полнота запросов, отрицательные зависимости, канонизация кэшей / 02,03,04,06 · Phase 00–02 · T-01/T-02/T-25, доказательство границы и совпадения доступных входов. |
| Q-26 | NOT_RUN | Архитектор и Job fencing, отмена, пределы retries, общий бюджет / 01,06,17 · Phase 00–02 · T-08/T-16/T-26, поздние ответы не применяются. |
| Q-27 | NOT_RUN | Архитектор и Lease clock, истечение, pin/квоты, деградация памяти / Foundation,04,17,18 · Phase 00 и расширение · T-21/T-27/T-29, ограниченные очереди и безопасные квоты. |
| Q-28 | NOT_RUN | Архитектор и Актуальность прогнозов, допущения, безопасные эксперименты / 06,07,12 · Phase 02–07 · T-13/T-15/T-28; наблюдение отдельно от виртуального вывода. |
| Q-29 | NOT_RUN | Архитектор и Реентерабельность адаптеров, токены commit, неопределённая операция / 07,18,21 · Phase 00–02 · T-05/T-12/T-27/T-28; доказанные границы гарантий. |
| Q-30 | NOT_RUN | Архитектор и Атомарная публикация каталога, проекции, compaction и recovery / 03,18 · Phase 00–02 и расширение · T-12/T-29/T-30; fault injection и миграции. |
| EL-01 | PARTIAL | ExperienceTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| EL-02 | PARTIAL | ExperienceTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| EL-03 | PARTIAL | ExperienceTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| EL-04 | PARTIAL | ExperienceTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| EL-05 | PARTIAL | ExperienceTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| EL-06 | PARTIAL | ExperienceTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| EL-07 | PARTIAL | ExperienceTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| EL-08 | PARTIAL | ExperienceTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| EL-09 | PARTIAL | ExperienceTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| EL-10 | PARTIAL | ExperienceTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-01 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-02 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-03 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-04 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-05 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-06 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-07 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-08 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-09 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-10 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-11 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| OL-12 | PARTIAL | ObservationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-01 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-02 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-03 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-04 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-05 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-06 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-07 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-08 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-09 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-10 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-11 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-12 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |
| CL-13 | PARTIAL | CommunicationTrial и [условия протокола](../../testing/SCENARIOS.md) · внешние серии и приёмка отдельно |

## Прямые наблюдения 0.4.1-alpha

| Профиль | Статус | Условия |
|---|---|---|
| S0, AUD-071/072 | PASS | [69 + 103](check.txt), [отрицательные контроли](negative.txt) |
| EL, OL, CL · парные испытания текущей цены шага | PASS | [Наблюдения и абляция](learning.txt), [исходные данные](learning.csv) |
| EL, OL, CL · генерализация | PARTIAL | [Четыре компоновки и два порядка](layouts.csv) в чистой модели, без вывода о популяции |
| R-04, R-14 · миграция неизменяемых массивов | PASS | [Копии 0.2.0, 0.2.1, 0.3.0, 0.4.0](external.txt) |
| INV-10 · штатная остановка и четыре разрыва | PASS | [Серверные следы](recovery.txt) в пределах проверенных точек |
| R-08, T-30 · смена таблицы и отказ reload | PASS | [Смена 3 → 2, прежняя ревизия после отказа](integrity.txt) |
| INV-10, T-12 · файл часов и существующий журнал | PASS | [Две копии и два отказа активации](integrity.txt) |
| R-12 · walking A | FAIL | [Ноль выровненных кадров](motion-failure.txt) |
| R-12 · angles A, angles B, walking B | PASS | [Порог три кадра на каждом отрезке](motion.csv) |
| R-11 · стабильность под нагрузкой | PARTIAL | [Совмещённая серия](mixed.csv), [отдельная серия](isolated.csv) |
| R-16 · часовой soak, внешний набор модов, управляемая задержка | NOT_RUN | Нет доказательства |
| R-16 · полная приёмка и независимое ревью | NOT_RUN | Отдельные этапы автора и архитектора |
