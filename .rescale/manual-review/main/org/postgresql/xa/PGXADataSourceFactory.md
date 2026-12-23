# org/postgresql/xa/PGXADataSourceFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/xa/PGXADataSourceFactory.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- Return type `AnyRef | Null` is the Scala 3 nullable equivalent of `@Nullable Object`.
- `"org.postgresql.xa.PGXADataSource" == className` uses Scala's `==` which delegates to `.equals()` on reference types — semantically identical to the Java original.
