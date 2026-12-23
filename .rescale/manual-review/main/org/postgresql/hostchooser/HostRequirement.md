# org/postgresql/hostchooser/HostRequirement.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/hostchooser/HostRequirement.scala
Verdict: OK
Coverage: original 6 enum constants + 2 methods (allowConnectingTo, getTargetServerType), port 6 + 2; missing: none

## Findings
None.

## Accepted adaptations
- Scala 3 enum cases cannot have per-constant method bodies; each case passes its `allowConnectingTo` logic as a constructor lambda. Comment at the top of the enum documents this. All six constant bodies match the Java originals exactly.
- `getTargetServerType` uses `values.find(_.name() == allowSlave)` instead of `Enum.valueOf` because Scala 3's built-in `valueOf` words its `IllegalArgumentException` message differently. The port manually constructs the identical message (`"No enum constant org.postgresql.hostchooser.HostRequirement." + name`), preserving observable behavior. Marked by an inline comment.
- `@Nullable HostStatus` parameter represented as `HostStatus | Null` union type — standard Scala Native nullability idiom.
- `@Deprecated` Java annotation replaced by Scala `@deprecated("…")` annotation with the original deprecation text.
