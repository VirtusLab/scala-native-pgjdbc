# org/postgresql/jdbc/CallableBatchResultHandler.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/CallableBatchResultHandler.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- `private[jdbc]` replaces Java package-private (no modifier): idiomatic Scala equivalent, no behavior change.
- `Array[ParameterList | Null] | Null` replaces `@Nullable ParameterList[]`: correct Scala Native nullable representation.
- `ResultCursor | Null` replaces `@Nullable ResultCursor`: correct Scala Native nullable representation.
