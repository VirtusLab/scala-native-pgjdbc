# jdbc2/optional/PoolingDataSource.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc2/optional/PoolingDataSource.scala
Verdict: OK
Coverage: original 0 methods (body-less deprecated stub), port 0; missing: none

## Findings
None.

## Accepted adaptations
- Java `@Deprecated` (no-arg annotation) translated to Scala `@deprecated("Use org.postgresql.ds.PGPoolingDataSource", "")` with an empty `since` string — idiomatic Scala equivalent; the deprecation message is slightly rephrased but conveys identical intent.
