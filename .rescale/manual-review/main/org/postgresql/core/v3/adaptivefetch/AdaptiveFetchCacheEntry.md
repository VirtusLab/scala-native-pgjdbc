# org/postgresql/core/v3/adaptivefetch/AdaptiveFetchCacheEntry.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/adaptivefetch/AdaptiveFetchCacheEntry.scala
Verdict: OK
Coverage: original 7 methods, port 7; missing: none

## Findings
None.

## Accepted adaptations
- `counter` field initialised explicitly to `0` in Scala (Java relies on JVM default zero-init for int fields): semantically identical, clearer in Scala.
