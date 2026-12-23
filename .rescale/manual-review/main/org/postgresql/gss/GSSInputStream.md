# org/postgresql/gss/GSSInputStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/gss/GSSInputStream.scala
Verdict: OK
Coverage: original 4 methods, port 4; missing: none

## Findings
None.

## Accepted adaptations
- `read(buffer, pos, len)`: `while(true)` with `return` replaced by `boundary { ... break(...) }` — standard Scala Native idiom for non-local returns from loops.
- `readLength()`: `while(true)` + `break` replaced by a flag-based loop (`reading`/`result` vars). Comment on line 104 explains the reason: nested `boundary.Break` exceptions trigger the Scala Native system unwinder on every read of a GSS-encrypted connection, causing measurable overhead (references `docs/benchmark-results/2026-11-21-cpu.md`). Logic is semantically identical.
- `readEncryptedBytesAndUnwrap()`: same flag-based loop refactoring as `readLength()`, with matching comment on line 145.
