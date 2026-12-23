# replication/fluent/physical/PhysicalCreateSlotBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/physical/PhysicalCreateSlotBuilder.scala
Verdict: OK
Coverage: original 2 methods (self, make), port 2; missing: none

## Findings
None.

## Accepted adaptations
- `var result: java.sql.ResultSet | Null` / `result.nn.next()` / `result.nn.close()`: standard Scala Native Nullable idiom replacing Java's unchecked nullable reference — equivalent to the Java original's `result != null` guard pattern.
- `rs.getString("slot_name").nn` / `rs.getString("consistent_point").nn`: equivalent to `castNonNull(result.getString(...))` from the Java original; same runtime semantics.
- `slotInfo.nn` as the return expression: safe because the `else` branch always throws, so `slotInfo` is always assigned before the `finally` completes on a non-exceptional path.
- `if (temporaryOption) "TEMPORARY" else ""` in place of Java ternary: identical semantics.
