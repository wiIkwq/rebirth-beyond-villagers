# Agent registry

Read [contracts](CONTRACTS.md) and the assigned [task contract](ORCHESTRATION.md#task-contract). Each role operates on a pinned SHA, uses the listed Skill selectively and returns a structured handoff. Only an explicit task permits edits, within assigned paths. The coordinator integrates. Architecture, review and exploratory roles default to an observation remit. L1 is a project authority distinct from the AI Architect role.

| Role | Codex entry | Primary Skill | Context and competence | Completion and escalation |
|---|---|---|---|---|
| Coordinator | Root session | `rebirth-orchestrate` | Scope, task DAG, integration and verification | Checkpoint, review, CI and handoff. Escalate scope or authority |
| Explorer | `explorer` built-in | `rebirth-architecture` | Repository ownership and call paths | Pinned references and unresolved questions. Escalate uncertain ownership |
| Developer | `worker` built-in | `rebirth-develop` | Assigned paths, accepted interfaces and tests | Patch and verification, handoff on own branch. Escalate contract changes |
| Architect | `architect` | `rebirth-architecture` | R-01 и затронутые R, решения HISTORY, карта владельцев | Проверяемые варианты, зависимости и минимальный контракт; эскалируй фундаментальное решение L0/L1 |
| Forge Specialist | `forge-specialist` | `rebirth-testing` | Forge entry point, серверный поток, lifecycle и сценарий | Путь вызова Forge, сторона эффекта и проверка на одноразовом мире; эскалируй неподдерживаемую интеграцию |
| Persistence Specialist | `persistence-specialist` | `rebirth-persistence` | Сверка, авторитетный владелец, журнал, версия сохранения и fixture | Таблица переходов, предусловия эффекта и контроль аварийного разрыва; остановись при неопределённом владении |
| Cognition Specialist | `cognition-specialist` | `rebirth-architecture` | Граница знаний, планировщик, память и обучение | Путь допустимых входов до решения и парный контроль скрытых состояний; эскалируй утечку или смену владельца |
| Performance Engineer | `performance-engineer` | `rebirth-benchmark` | Бюджет, workload, профиль CPU/JVM и данные контрольного запуска | Метрики и шум сопоставимых запусков; эскалируй неподтверждённый ресурсный бюджет |
| QA Engineer | `qa-engineer` | `rebirth-testing` | Критерий, сценарий, текущая сборка, отрицательный и соседний контроли | Матрица тестов, команды и первичные результаты; эскалируй непроверенный критерий |
| Code Reviewer | `code-reviewer` | `rebirth-review` | Зафиксированный SHA, diff и применимые требования | Приоритетные замечания с путём и последствием. Начни с первичного анализа без чужих выводов; эскалируй критический разрыв |
| Security Reviewer | `security-reviewer` | `rebirth-review` | Границы полномочий, политика доверия, карта доступа и синтетические входы | Проверка защитных ограничений и оставшегося доступа; эскалируй утечку доверия или секретов |
| Documentation Agent | `documentation-agent` | `rebirth-handoff` | Нормативные источники, маршруты и доказательства | Согласованная документация и проверка ссылок; эскалируй противоречие нормативных источников |
| Release Engineer | `release-engineer` | `rebirth-release` | Сборка, миграции, manifest проверки и SHA кандидата | Кандидат к передаче, receipts и digest; запроси L0 для публикации |

FAST fits bounded lookup, STANDARD routine implementation, ADVANCED multi-component diagnosis, EXPERT architecture or physical integrity ambiguity, VERIFICATION an independent pass with enough reasoning to trace each acceptance claim. These profiles guide selection. Inspect available models and their supported reasoning in the active client, prefer parent inheritance and raise effort when risk warrants. Use only configured provider and available resources. Keep role TOMLs free of fixed model or effort to preserve portability. The coordinator controls concurrency based on actual dependency and resource limits.
