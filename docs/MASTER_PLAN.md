# Rebirth: Beyond Villagers · Master Plan v11

[D-127](decisions/HISTORY.md#d-127) и [D-128](decisions/HISTORY.md#d-128) уточняют R-12–14 и D-113 в пределах Foundation A. [Спецификация и статус 0.6.2](results/foundation-a/README.md). Удаление истории заблокировано. Phase 03, полный 8.4, полный 8.5 и T-14/T-15 открыты. F05–F20 и 8.6 не начаты.

[D-126](decisions/HISTORY.md#d-126) уточняет проверку действующих контрактов в 0.6.1. [Статусы S1–19](results/stability/audit.md) отражают техническую стабилизацию Phase 03. Статусы согласования 8.4 и 8.5 неизменны. Новых игровых разрешений нет.

[D-123](decisions/HISTORY.md#d-123) утверждает [дополнение к RCM и контрактам знаний](architecture/KNOWLEDGE_MEMORY.md#cognitive) для §01, 03, 04, 06 и 08. [D-124](decisions/HISTORY.md#d-124) разрешает первый [маршрутный MVP](architecture/EXPERIMENTAL.md). [Спецификация проверки времени](results/cognitive/time.md) уточняет INV-12, R-11, Q-04 и §17.

**Действующая редакция.** Автор утвердил структуру v11 после независимого ревью архитектора. [Master Plan v10](Rebirth_Master_Plan_v10.md) сохранён как историческая база.

Rebirth — проект автономных самообучающихся жителей. Каждый агент воспринимает мир, формирует цели, принимает решения, приобретает опыт и взаимодействует с другими агентами. Поселение, специализация, экономика и будущая цивилизация должны возникать из деятельности агентов, а не из заранее заданного сценария развития.

## Статусы проектирования

- 🟢 **Согласовано** — концепция утверждена. Инженерные полномочия определены в [R-01](architecture/FOUNDATION.md#r-01).
- 🟡 **Обсуждено** — идея рассмотрена, но требует дополнительной проработки и согласования реализации.
- 🔴 **Необходимо обсудить** — механика ещё не спроектирована.

Статус относится к **проектированию**, а не к наличию готового кода. Зелёная концепция не означает утверждённый алгоритм, полный набор технических параметров, реализованный код или пройденные тесты. Зелёный статус родительского пункта не делает зелёными его жёлтые или красные подпункты. Для сторонних технологий зелёный означает только рассмотренную кандидатуру, а не разрешение на интеграцию.

**Независимые измерения готовности:** Concept (🟢/🟡/🔴), Technical Design (OPEN / SPECIFIED / VALIDATED), Implementation (NOT_STARTED / PROTOTYPE / IMPLEMENTED), Verification (NOT_RUN / PASS / FAIL / BLOCKED).

Концептуально согласованы 75 компонентов §01–07 и отдельно 11.11 (D-008) и [8.1](architecture/LEARNING.md#v10-08) ([D-117](decisions/HISTORY.md#d-117)), [8.2](architecture/LEARNING.md#ol) ([D-120](decisions/HISTORY.md#d-120)) и [8.3](architecture/LEARNING.md#cl) ([D-121](decisions/HISTORY.md#d-121)). Для 🟢 [8.4](architecture/LEARNING.md#experimental) согласованы 8.4.1–10. Для 🟢 [8.5.1–7](architecture/CONCEPT.md) действует [D-125](decisions/HISTORY.md#d-125). Для INV-03/06 действует [D-118](decisions/HISTORY.md#d-118). Актуальные Implementation и Verification ведутся в [PROJECT_STATE](PROJECT_STATE.md). [Открытые вопросы Q-01–Q-30](architecture/FOUNDATION.md#r-17) и вопросы записей решений сохраняются.

Утверждённые автором концепции уточняют соответствующие контракты v11. [D-111](decisions/HISTORY.md#d-111) закрепляет независимость пространственных квот, [D-112](decisions/HISTORY.md#d-112) — условность планирования, [D-113](decisions/HISTORY.md#d-113) — доказательность восстановления, [D-114](decisions/HISTORY.md#d-114) — совместную оценку затрат и качества, [D-115](decisions/HISTORY.md#d-115) — разделение потребности и обязательства. [Разделение статусов](PROJECT_STATE.md#readiness) обязательно и для этих решений.

## Карта спецификаций v11

Каждая строка указывает владельцев разделов проекта v11. Начните с R-01, затем откройте контракт и концепцию затронутого изменения.

| Спецификация | Контракты и концепции |
| --- | --- |
| [Foundation, Core и интеграция](architecture/FOUNDATION.md) | [R-01](architecture/FOUNDATION.md#r-01), [R-02](architecture/FOUNDATION.md#r-02), [R-06](architecture/FOUNDATION.md#r-06), [R-11](architecture/FOUNDATION.md#r-11), [R-17](architecture/FOUNDATION.md#r-17), [01](architecture/FOUNDATION.md#v10-01), [17](architecture/FOUNDATION.md#v10-17), [21](architecture/FOUNDATION.md#v10-21) |
| [Perception](architecture/PERCEPTION.md) | [R-05](architecture/PERCEPTION.md#r-05), [R-07](architecture/PERCEPTION.md#r-07), [02](architecture/PERCEPTION.md#v10-02) |
| [Knowledge и Memory](architecture/KNOWLEDGE_MEMORY.md) | [R-03](architecture/KNOWLEDGE_MEMORY.md#r-03), [R-04](architecture/KNOWLEDGE_MEMORY.md#r-04), [R-08](architecture/KNOWLEDGE_MEMORY.md#r-08), [03](architecture/KNOWLEDGE_MEMORY.md#v10-03), [04](architecture/KNOWLEDGE_MEMORY.md#v10-04) |
| [Motivation и Brain](architecture/MOTIVATION_BRAIN.md) | [R-09](architecture/MOTIVATION_BRAIN.md#r-09), [R-10](architecture/MOTIVATION_BRAIN.md#r-10), [05](architecture/MOTIVATION_BRAIN.md#v10-05), [06](architecture/MOTIVATION_BRAIN.md#v10-06) |
| [Execution, Persistence и Observer](architecture/EXECUTION.md) | [R-12](architecture/EXECUTION.md#r-12), [R-13](architecture/EXECUTION.md#r-13), [R-14](architecture/EXECUTION.md#r-14), [07](architecture/EXECUTION.md#v10-07), [18](architecture/EXECUTION.md#v10-18), [19](architecture/EXECUTION.md#v10-19) |
| [Learning](architecture/LEARNING.md) | [08](architecture/LEARNING.md#v10-08) |
| [Будущие концепции](architecture/FUTURE_CONCEPTS.md) | [09](architecture/FUTURE_CONCEPTS.md#v10-09), [10](architecture/FUTURE_CONCEPTS.md#v10-10), [11](architecture/FUTURE_CONCEPTS.md#v10-11), [12](architecture/FUTURE_CONCEPTS.md#v10-12), [13](architecture/FUTURE_CONCEPTS.md#v10-13), [14](architecture/FUTURE_CONCEPTS.md#v10-14), [15](architecture/FUTURE_CONCEPTS.md#v10-15), [16](architecture/FUTURE_CONCEPTS.md#v10-16) |
| [Критерии приёмки и испытаний](testing/ACCEPTANCE.md) | [R-15](testing/ACCEPTANCE.md#r-15), [R-16](testing/ACCEPTANCE.md#r-16), [20](testing/ACCEPTANCE.md#v10-20) |

## Связанные документы

- [Решения и карта уточнений §26](decisions/HISTORY.md).
- [Карта переноса v10 → v11](testing/MIGRATION.md).
- [Карта фактической архитектуры](architecture/IMPLEMENTATION.md) и [реестр ограничений](OPEN.md).
- [Поведенческие сценарии и запуск проверок](testing/SCENARIOS.md).
- [Текущая задача](CURRENT_TASK.md) и [передача на ревью](HANDOFF.md).

<a id="v10-22"></a>

## 22. Roadmap — этапы разработки

🟢 Phase 00–10 (D-100). [Критерии выхода R-15/R-16](testing/ACCEPTANCE.md) · [Фактическое состояние](PROJECT_STATE.md).

| Этап | Название | Основная цель |
|--------|--------|--------|
| Phase 00 | **Foundation & Feasibility** | Минимальные общие контракты, Forge-прототип, безопасность и baseline |
| Phase 01 | **Perception** | Восприятие и пространственное понимание |
| Phase 02 | **Awakening** | Первый автономный агент |
| Phase 03 | **Learning** | Самостоятельное приобретение навыков |
| Phase 04 | **Survival** | Автономное выживание |
| Phase 05 | **Society** | Социальный и коллективный интеллект |
| Phase 06 | **Economy** | Самостоятельная экономика |
| Phase 07 | **Expansion** | Строительство и освоение территории |
| Phase 08 | **Generations** | Развитие населения и поколений |
| Phase 09 | **Civilization** | Самостоятельная эволюция общества |
| Phase 10 | **Evolution** | Масштабирование, оптимизация и расширение |
