# org/postgresql/util/CanEstimateSize.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/CanEstimateSize.scala
Verdict: OK
Coverage: original 1 methods, port 1; missing: none

## Findings
None.

## Accepted adaptations
- `interface` → `trait`, `long` → `Long`: standard JVM-to-Scala idiom equivalence with identical semantics.
