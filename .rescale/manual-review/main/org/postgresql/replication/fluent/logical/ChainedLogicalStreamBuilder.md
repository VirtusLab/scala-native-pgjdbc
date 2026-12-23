# replication/fluent/logical/ChainedLogicalStreamBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/logical/ChainedLogicalStreamBuilder.scala
Verdict: OK
Coverage: original 5 methods, port 5; missing: none

## Findings
None.

## Accepted adaptations
- `interface` → `trait`: standard Scala equivalent, no behavioral difference.
- `@throws[SQLException]` annotation on `start()`: Scala idiom for the Java `throws SQLException` clause.
