# replication/fluent/ReplicationCreateSlotBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/ReplicationCreateSlotBuilder.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- Java explicit constructor + `private final` field replaced by Scala primary constructor with `private val` — idiomatic and semantically equivalent.
