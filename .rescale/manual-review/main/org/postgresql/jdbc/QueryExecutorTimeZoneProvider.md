# jdbc/QueryExecutorTimeZoneProvider.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/QueryExecutorTimeZoneProvider.scala
Verdict: S2
Coverage: original 1 methods, port 1; missing: none

## Findings
- [S2] `class QueryExecutorTimeZoneProvider` (Scala, public) vs `class QueryExecutorTimeZoneProvider` (Java, package-private): The Java class has no `public` modifier, making it package-private. The Scala port uses a plain `class`, which is public by default. The correct Scala equivalent of Java package-private would be `private[jdbc]`. No comment marks this widening. Impact: exposes an internal implementation class as part of the public API surface; harmless at runtime but could be accessed from outside the package. Marked: no

## Accepted adaptations
- None.
