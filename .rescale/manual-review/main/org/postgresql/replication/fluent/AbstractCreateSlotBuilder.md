# replication/fluent/AbstractCreateSlotBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/AbstractCreateSlotBuilder.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- `protected BaseConnection connection` field + constructor assignment replaced by constructor parameter `protected val connection: BaseConnection` — idiomatic Scala, semantically identical.
- `@Nullable String slotName` replaced by `String | Null` union type — Scala Native nullability idiom, same runtime semantics.
- `throws SQLFeatureNotSupportedException` checked-exception clause replaced by `@throws[SQLFeatureNotSupportedException]` annotation — no runtime difference in Scala Native.
