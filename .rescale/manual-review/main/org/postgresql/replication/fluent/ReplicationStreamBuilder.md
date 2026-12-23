# org/postgresql/replication/fluent/ReplicationStreamBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/ReplicationStreamBuilder.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- Local `protocol` variable uses Scala type inference instead of explicit `ReplicationProtocol` type annotation; `ReplicationProtocol` import omitted as a result. Behavior is identical.
