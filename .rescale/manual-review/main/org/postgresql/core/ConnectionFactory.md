# org/postgresql/core/ConnectionFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/ConnectionFactory.scala
Verdict: OK
Coverage: original 3 methods, port 3; missing: none

## Findings
None.

## Accepted adaptations
- `static` factory method `openConnection` and `private static final Logger` moved to the Scala companion object — standard Scala idiom, semantically equivalent.
- Early `return queryExecutor` replaced with `boundary { ... break(queryExecutor) }` — standard Scala Native adaptation for early returns, logic is identical.
- `@Nullable PGStream` parameter expressed as `PGStream | Null` union type — idiomatic Scala 3 nullability, behavior unchanged.
