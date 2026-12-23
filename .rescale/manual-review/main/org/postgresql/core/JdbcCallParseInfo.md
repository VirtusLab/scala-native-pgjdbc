# org/postgresql/core/JdbcCallParseInfo.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/JdbcCallParseInfo.scala
Verdict: S2
Coverage: original 2 methods (`getSql`, `isFunction`), port 2; missing: none

## Findings
- [S2] `_isFunction` (Scala field) vs `isFunction` (Java field): The private field was renamed from `isFunction` to `_isFunction` to avoid a Scala name-clash (a primary-constructor `val isFunction` would collide with the `def isFunction()` method, since Scala unifies field and method namespaces). The rename is correct and the public API is unchanged, but no comment in the port source explains the divergence. Impact: none observable; purely internal rename forced by language semantics. Marked: no

## Accepted adaptations
None.
