# Rebirth Development Infrastructure 0.1.1

RDI-A и RDI-B охватывают DEV01–DEV06, от каталога агентов и Skills до сохранения состояния, контекста и Git worktrees. Основание `ff2e0e206bef2d3cd698dfca12909936bc9c0550`, ветка `engineering/rdi-foundation`. Версия игры 0.6.2-alpha и открытая Foundation A сохраняют отдельный жизненный цикл.

| Этап | Объём |
|---|---|
| A · Agent Foundation | DEV01 multi-agent architecture, DEV02 custom agents, DEV03 Skills |
| B · Development Workflow | DEV04 оркестрация, DEV05 контекст, DEV06 worktrees |
| C · Quality Engineering | DEV07 ревью, DEV08 автоматизация тестов, DEV10 архитектурные проверки |
| D · Performance & Resources | DEV09 автоматизация бенчмарков, DEV11 эффективность ресурсов |
| E · Release Infrastructure | DEV12 релизы |
| F · Knowledge & Analytics | DEV13 знания, DEV14 аналитика |
| G · Autonomous Maintenance | DEV15 сопровождение |
| H · Final Validation | Отдельная сквозная валидация |

Текущие приоритеты и этапы P0–P9 находятся в [состоянии задачи](task.json). Полномочия и доказательства задают [контракты](CONTRACTS.md). Для запуска выбери роль из [реестра](AGENT_REGISTRY.md), подготовь контекст по [оркестрации](ORCHESTRATION.md) и одноразовую среду по [процедуре](EXECUTION.md). [Возможности](CAPABILITIES.md), [безопасность](SECURITY.md), [приёмка и реестр рисков](ACCEPTANCE.md) ведут к первичным данным.

## Статус 0.1.1

[Готовность к интеграции](evidence/reliability/INTEGRATION.md) · [ручная проверка автора](evidence/reliability/OWNER_SESSION_START.md) · [прогоны и SOLO vs TEAM](evidence/reliability/README.md). Нативные resume и compact открыты. Приёмка остаётся PARTIAL.

## Запуск автором

Открой ветку RDI в новой локальной сессии из корня worktree. Проверь `codex --version`. Разреши проектные настройки через интерфейс доверия проекта только после просмотра diff. Для проверки Hooks используй обычный клон ветки RDI. CLI 0.177.4 обнаружил этот же Hook в linked worktree, когда основной checkout этого репозитория уже содержал определение. В основном checkout на игровой базе 0.6.2-alpha определения нет. В обычном клоне отдельно открой `/hooks`, проверь inline-команду и события `SessionStart`, сверь показанный inline Python с `.codex/hooks.json`, затем выбери Trust для этого определения. Запусти новую сессию и отдельно resume из сохранённой, проверь получение ссылки на task.json и совпадение SHA. Для compact проверяй подсказку после штатной компакции. При отсутствии события открой task.json и HEAD вручную. Для пилота открой read-only, проверь разрешения и попроси выполнить read-only разбор FA01–FA03 по ролям. Для записи создай отдельный worktree. Дополнительные API-ключи и облачные настройки локальному сценарию не требуются.

## Следующий этап

Переход к RDI-C требует приёмки ветки и отдельного поручения. Начать с воспроизводимого контура ревью, обязательных CI-проверок и проверяемых архитектурных ограничений. Для FA01–FA03 отдельная игровая задача может опираться на критерии пилота после рассмотрения архитектором и автором.
