# replication/fluent/physical/PhysicalStreamBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/physical/PhysicalStreamBuilder.scala
Verdict: OK
Coverage: original 6 methods, port 6; missing: none

## Findings
None.

## Accepted adaptations
- `getSlotName()` return type changed from `@Nullable String` to `String | Null` — standard Scala 3 / Scala Native nullable representation.
