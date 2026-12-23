# org/postgresql/replication/ReplicationSlotInfo.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/ReplicationSlotInfo.scala
Verdict: OK
Coverage: original 5 methods, port 5; missing: none

## Findings
None.

## Accepted adaptations
- `@Nullable String` fields replaced with `String | Null` union types (`snapshotName`, `outputPlugin`) — standard Scala Native nullability encoding.
- `public final class` becomes `final class` with no explicit modifier, which is public by default in Scala.
- `private final` Java fields become `private val` constructor parameters — equivalent access semantics, getters unchanged.
