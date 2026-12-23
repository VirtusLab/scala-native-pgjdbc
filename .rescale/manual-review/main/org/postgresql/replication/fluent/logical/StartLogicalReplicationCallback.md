# replication/fluent/logical/StartLogicalReplicationCallback.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/logical/StartLogicalReplicationCallback.scala
Verdict: OK
Coverage: original 1 method, port 1; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` mapped to Scala `trait` — standard Scala idiom, semantically equivalent.
- `throws SQLException` declared via `@throws[SQLException]` annotation — preserves the checked exception contract for Java interop.
