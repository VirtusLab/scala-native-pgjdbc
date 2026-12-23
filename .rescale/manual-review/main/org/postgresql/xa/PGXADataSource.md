# org/postgresql/xa/PGXADataSource.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/xa/PGXADataSource.scala
Verdict: OK
Coverage: original 4 methods, port 4; missing: none

## Findings
None.

## Accepted adaptations
- `classOf[PGXADataSourceFactory].getName()` replaces `PGXADataSourceFactory.class.getName()` — idiomatic Scala equivalent.
- `String | Null` replaces `@Nullable String` for user/password parameters — correct Scala Native nullable representation.
- `class` with `with XADataSource` instead of Java `implements` — standard Scala trait mixing.
