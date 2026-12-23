# org/postgresql/core/ResultCursor.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/ResultCursor.scala
Verdict: OK
Coverage: original 1 method, port 1; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` translated to Scala `trait`; `void close()` to `def close(): Unit` — standard JVM-to-Scala idiom.
