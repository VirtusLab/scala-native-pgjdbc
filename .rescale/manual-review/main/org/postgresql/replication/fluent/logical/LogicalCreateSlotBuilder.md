# replication/fluent/logical/LogicalCreateSlotBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/logical/LogicalCreateSlotBuilder.scala
Verdict: OK
Coverage: original 3 methods, port 3; missing: none

## Findings
None.

## Accepted adaptations
- `@Nullable String outputPlugin` → `String | Null`: idiomatic Scala Native nullable union type.
- `castNonNull(result.getString(...))` → `result.nn.getString(...).nn`: standard `.nn` non-null assertion replaces Checker Framework `castNonNull`; semantics identical (NPE on null).
- `slotName.isEmpty()` → `slotName.nn.isEmpty()`: `.nn` added before the call because `slotName` is `String | Null`; the guard `slotName == null` already precedes it, so the `.nn` is safe and behaviour is unchanged.
