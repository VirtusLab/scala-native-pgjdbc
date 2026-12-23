# replication/fluent/logical/LogicalReplicationOptions.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/logical/LogicalReplicationOptions.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- `interface` → `trait`: idiomatic Scala equivalent.
- `@Nullable String` → `String | Null`: Scala 3 union-type encoding of nullability; semantically identical.
