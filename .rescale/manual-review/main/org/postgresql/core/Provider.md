# org/postgresql/core/Provider.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/Provider.scala
Verdict: OK
Coverage: original 1 method, port 1; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface Provider<T>` → Scala `trait Provider[T]`: idiomatic and correct JVM-to-Scala adaptation for a single-abstract-method type.
