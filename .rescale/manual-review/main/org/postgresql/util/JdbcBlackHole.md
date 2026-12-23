# util/JdbcBlackHole.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/JdbcBlackHole.scala
Verdict: OK
Coverage: original 3 methods, port 3; missing: none

## Findings
None.

## Accepted adaptations
- `static class JdbcBlackHole` → `object JdbcBlackHole`: standard Scala idiom for a Java utility class with only static methods; call sites are identical.
- `@Nullable Connection/Statement/ResultSet` → `Connection | Null / Statement | Null / ResultSet | Null`: Scala 3 union-type nullability replacing the Checker Framework annotation; semantics and the null-check guard are identical.
