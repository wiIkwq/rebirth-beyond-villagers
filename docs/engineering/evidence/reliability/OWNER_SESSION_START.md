# RDI 0.1.1 · Ручная проверка SessionStart автором

Источник — отчёт автора в обсуждении RDI 0.1.1. Проверка выполнена с Codex CLI 0.177.4 в отдельном обычном клоне ветки `engineering/rdi-foundation`. В отчёте автора указан ref ветки. SHA локального checkout отдельно не указан. Определение в [hooks.json](../../../../.codex/hooks.json) совпадает с переданными параметрами и строкой контекста.

| Показание Codex | Значение |
|---|---|
| Installed | 1 |
| Active | 1 |
| Trust | Trusted |
| Matcher | `startup\|resume\|compact` |
| Timeout | 3 s |

После перезапуска Codex подтвердил получение следующего дополнительного контекста.

> For an active Rebirth RDI task, load docs/engineering/task.json and verify the Git checkpoint before resuming.

Нативные доверие, активность и доставка контекста при `startup` подтверждены в проверенном клоне. Для `resume` и `compact` зафиксировано наличие в matcher. Нативных наблюдений доставки для этих событий пока нет. Ранее оба входа прошли прямой запуск обработчика, а восстановление задачи без Hook проверено отдельно по [Git checkpoint](../recovery-events.json). [RDI-AB-T12](../../ACCEPTANCE.md) остаётся PARTIAL.
