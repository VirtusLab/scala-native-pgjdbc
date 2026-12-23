# jdbc3/Jdbc3SimpleDataSource.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc3/Jdbc3SimpleDataSource.scala
Verdict: S2
Coverage: original 0 methods (empty deprecated stub), port 0; missing: none

## Findings
- [S2] `@deprecated("Use org.postgresql.ds.PGSimpleDataSource", "")` vs `@Deprecated` (no message): The port adds a deprecation message string derived from the Javadoc `@deprecated` tag. Java's `@Deprecated` carries no message; Scala's `@deprecated` requires one. The addition of the message string is not marked with a comment explaining the adaptation. No observable behavior change, but it is an unmarked divergence. Marked: no

## Accepted adaptations
- Scala `class` replaces Java `public class` with an empty body — idiomatic and equivalent.
- Scaladoc `[[org.postgresql.ds.PGSimpleDataSource]]` replaces Javadoc `{@link PGSimpleDataSource}` — formatting only.
