# org/postgresql/util/PSQLWarning.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PSQLWarning.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- `@Nullable String` return type on `getMessage()` rendered as `String | Null` — standard Scala Native nullable annotation replacement.
