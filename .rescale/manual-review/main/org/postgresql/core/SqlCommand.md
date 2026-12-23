# org/postgresql/core/SqlCommand.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/SqlCommand.scala
Verdict: OK
Coverage: original 5 methods + 3 factory methods + 1 constant, port 5 methods + 3 factory methods + 1 constant; missing: none

## Findings
None.

## Accepted adaptations
- The private 6-arg Java constructor's `batchedReWriteCompatible` computation is inlined into the 6-arg companion factory method; the Scala constructor takes only the 4 already-resolved fields. All three Java constructor call sites produce identical field values, so this is a faithful refactor with no behavior change.
- Static imports of `INSERT`, `SELECT`, `WITH` replaced with fully-qualified `SqlCommandType.*` references in `returnsRows()` — identical semantics.
- Java static members moved to Scala companion object — idiomatic Scala, no behavior change.
