# replication/fluent/logical/ChainedLogicalCreateSlotBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/logical/ChainedLogicalCreateSlotBuilder.scala
Verdict: OK
Coverage: original 1 method, port 1; missing: none

## Findings
None.

## Accepted adaptations
- `interface` → `trait`: idiomatic Scala equivalent, no behavioral difference.
- Generic syntax `<ChainedLogicalCreateSlotBuilder>` → `[ChainedLogicalCreateSlotBuilder]`: standard Scala syntax.
