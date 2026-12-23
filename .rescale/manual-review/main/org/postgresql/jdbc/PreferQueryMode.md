# org/postgresql/jdbc/PreferQueryMode.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PreferQueryMode.scala
Verdict: OK
Coverage: original 4 enum constants + 2 methods (of, value), port 4 + 2; missing: none

## Findings
None.

## Accepted adaptations
- `of()`: for-each over `values()` with early `return` replaced by an index-based `while` loop with `boundary`/`break`; marked with a comment citing Scala Native's system-unwinder cost for `throw` on the `boundary.Break` path.
