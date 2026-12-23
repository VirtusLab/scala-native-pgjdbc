# replication/fluent/CommonOptions.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/CommonOptions.scala
Verdict: OK
Coverage: original 4 methods, port 4; missing: none

## Findings
None.

## Accepted adaptations
- `@Nullable String` (checkerframework annotation) replaced by `String | Null` union type — idiomatic Scala 3 / Scala Native nullability, semantically equivalent.
