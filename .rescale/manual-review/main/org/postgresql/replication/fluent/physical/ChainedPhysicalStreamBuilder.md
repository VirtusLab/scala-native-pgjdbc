# replication/fluent/physical/ChainedPhysicalStreamBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/physical/ChainedPhysicalStreamBuilder.scala
Verdict: OK
Coverage: original 1 methods, port 1; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` translated to Scala `trait` — standard JVM-to-Scala-Native idiom, semantically equivalent for a single-method contract.
- `@throws[SQLException]` annotation used instead of Java `throws` clause — equivalent declaration in Scala.
