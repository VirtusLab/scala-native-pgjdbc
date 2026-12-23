# jdbc3/Jdbc3ConnectionPool.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc3/Jdbc3ConnectionPool.scala
Verdict: OK
Coverage: original 0 methods (empty class body), port 0; missing: none

## Findings
None.

## Accepted adaptations
- Java `@Deprecated` annotation (no message) + Javadoc `@deprecated` tag replaced by Scala `@deprecated("Use org.postgresql.ds.PGConnectionPoolDataSource", "")`, which is the idiomatic Scala equivalent and carries the same semantic intent.
