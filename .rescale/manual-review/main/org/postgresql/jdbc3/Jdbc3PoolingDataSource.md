# jdbc3/Jdbc3PoolingDataSource.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc3/Jdbc3PoolingDataSource.scala
Verdict: OK
Coverage: original 0 methods, port 0; missing: none

## Findings
None.

## Accepted adaptations
- `@deprecated("Use org.postgresql.ds.PGPoolingDataSource", "")` in place of Java's bare `@Deprecated` annotation — Scala's `@deprecated` requires message and version arguments; the empty version string is equivalent to Java's default (no `since` set), and both mark the class as deprecated for compilers/tooling.
