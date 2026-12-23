# jdbc2/optional/SimpleDataSource.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc2/optional/SimpleDataSource.scala
Verdict: S2
Coverage: original 0 methods (empty class body), port 0; missing: none

## Findings
- [S2] `@deprecated("Use org.postgresql.ds.PGSimpleDataSource", "")` vs Javadoc `@deprecated Please use {@link PGSimpleDataSource}`: The deprecation message wording differs ("Please use" dropped; fully-qualified name used). No behavioral impact on the class itself, but the compiler hint shown to callers is slightly different. No comment explaining the change. Impact: negligible — cosmetic only. Marked: no

## Accepted adaptations
- Java `@Deprecated` annotation (no message field in Java 8) translated to Scala `@deprecated(msg, since)` — standard idiom for Scala deprecation, requires a message string.
