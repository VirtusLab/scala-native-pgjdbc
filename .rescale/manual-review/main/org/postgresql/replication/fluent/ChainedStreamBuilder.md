# replication/fluent/ChainedStreamBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/ChainedStreamBuilder.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` translated to Scala `trait` — the standard and correct mapping for a pure abstract interface with no default methods.
