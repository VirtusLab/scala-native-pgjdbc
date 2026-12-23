# jdbc2/optional/ConnectionPool.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc2/optional/ConnectionPool.scala
Verdict: OK
Coverage: original 1 class (empty body, implicit constructor), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Java `@Deprecated` annotation replaced with Scala `@deprecated("Use org.postgresql.ds.PGConnectionPoolDataSource", "")` — idiomatic Scala equivalent.
- Javadoc `{@link PGConnectionPoolDataSource}` replaced with ScalaDoc `[[org.postgresql.ds.PGConnectionPoolDataSource]]` — idiomatic Scala equivalent.
