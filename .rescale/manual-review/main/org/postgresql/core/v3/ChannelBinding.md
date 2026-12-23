# org/postgresql/core/v3/ChannelBinding.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/ChannelBinding.scala
Verdict: OK
Coverage: original 1 method (`of`), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Java `enum` with a `static of(Properties)` method translated to a Scala 3 `enum` + companion `object` — the standard Scala equivalent, behavior is identical.
