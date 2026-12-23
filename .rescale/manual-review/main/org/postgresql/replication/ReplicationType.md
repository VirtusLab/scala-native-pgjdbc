# org/postgresql/replication/ReplicationType.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/ReplicationType.scala
Verdict: S2
Coverage: original 2 enum constants, port 2; missing: none

## Findings
- [S2] `enum ReplicationType(name: String, ordinal: Int) extends java.lang.Enum[ReplicationType]` vs implicit Java `enum`: The port explicitly extends `java.lang.Enum[ReplicationType]` and passes explicit `name`/`ordinal` constructor arguments to each case. This is the standard Scala 3 pattern for Java-compatible enums and is behaviorally equivalent (LOGICAL=0, PHYSICAL=1). However, no comment in the port explains this structural adaptation. Impact: none — semantics are identical. Marked: no

## Accepted adaptations
None.
