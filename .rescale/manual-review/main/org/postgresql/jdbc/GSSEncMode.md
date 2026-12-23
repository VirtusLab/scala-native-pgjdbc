# org/postgresql/jdbc/GSSEncMode.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/GSSEncMode.scala
Verdict: OK
Coverage: original 2 methods (`requireEncryption`, `of`), port 2; missing: none

## Findings
None.

## Accepted adaptations
- `boundary { ... }` with `break(value)` replaces `return` statements in `of()` — Scala/Native idiom, marked with comment.
- Index-based `while` loop replaces Java `for (GSSEncMode mode : VALUES)` to avoid a `break` inside a lambda closure causing the system unwinder on Scala Native — marked with inline comment referencing docs/benchmark-results/2026-11-21-cpu.md.
- Enum declared as `enum GSSEncMode(...) extends java.lang.Enum[GSSEncMode]` with explicit `case` members; companion object holds `VALUES` and `of` — standard Scala 3 / Java-interop pattern, semantically equivalent.
