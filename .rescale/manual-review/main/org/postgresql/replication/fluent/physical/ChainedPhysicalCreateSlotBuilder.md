# replication/fluent/physical/ChainedPhysicalCreateSlotBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/physical/ChainedPhysicalCreateSlotBuilder.scala
Verdict: OK
Coverage: original 0 methods, port 0; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` translated to Scala `trait` — standard JVM-to-Scala-Native idiom mapping.
- Generic syntax `<ChainedPhysicalCreateSlotBuilder>` translated to `[ChainedPhysicalCreateSlotBuilder]` — syntax-only change.
