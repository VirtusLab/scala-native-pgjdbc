# ssl/LibPQFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/LibPQFactory.scala
Verdict: S3
Coverage: original 6 methods (constructor, getCallbackHandler, getCertFilePath, initPk8, initP12, initPEM, throwKeyManagerException, ConsoleCallbackHandler.handle), port 8; missing: none

## Findings
- [S3] `ConsoleCallbackHandler.handle` / `consoleAvailable = false`: Console-based password reading is removed; `val consoleAvailable = false` is hardcoded, so the branch that calls `cons.readPassword(...)` is replaced by `throw new UnsupportedCallbackException`. When both console and password are absent the top-of-method guard already throws identically to the original. The else branch inside the loop (which would have read from console) is now also an `UnsupportedCallbackException` throw—unreachable in practice but changes the theoretical behavior if a console were somehow available. Impact: interactive password prompts are impossible in Scala Native. Marked: yes (lines 272-275, 291-293 explain the Scala Native javalib limitation and reference docs/SSL.md and TODO.md).

## Accepted adaptations
- Constructor body placed in a `locally { ... }` block — standard Scala class-body initialization pattern, no behavioral change.
- `instanceof` / cast chains in `throwKeyManagerException` replaced by `km match { case k: T => ... }` pattern-match expressions — idiomatic Scala, semantically identical.
- `ConsoleCallbackHandler` moved from Java inner `static class` to Scala companion-object class — qualified name `LibPQFactory.ConsoleCallbackHandler` is the same from call sites.
- `for (Callback callback : callbacks)` with `continue` replaced by `for (callback <- callbacks)` with `if/else` — equivalent control flow; `continue` semantics preserved by if/else structure.
- `km` field typed `KeyManager | Null` and accessed with `.nn` before array wrapping — Scala Native explicit null-safety, same runtime semantics as Java nullable field.
