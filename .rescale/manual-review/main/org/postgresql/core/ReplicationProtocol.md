# org/postgresql/core/ReplicationProtocol.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/ReplicationProtocol.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` translated to Scala `trait` — standard JVM/Scala idiom mapping, no behavioral difference.
- `throws SQLException` clause expressed via `@throws[SQLException]` annotation on each method — semantically equivalent.
