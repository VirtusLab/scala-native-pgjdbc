# replication/fluent/physical/StartPhysicalReplicationCallback.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/physical/StartPhysicalReplicationCallback.scala
Verdict: OK
Coverage: original 1 methods, port 1; missing: none

## Findings
None.

## Accepted adaptations
- `interface` → `trait`: idiomatic Scala equivalent; `@throws[SQLException]` preserves the checked-exception contract for Java callers.
