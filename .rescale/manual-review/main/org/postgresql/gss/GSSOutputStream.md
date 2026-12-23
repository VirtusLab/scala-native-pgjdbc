# org/postgresql/gss/GSSOutputStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/gss/GSSOutputStream.scala
Verdict: OK
Coverage: original 5 methods (constructor, getBufferSize, flushBuffer, writeWrapped, write), port 5; missing: none

## Findings
None.

## Accepted adaptations
- `getBufferSize` moved from Java static method to Scala companion object — standard Scala idiom, no behavioral change.
- `write` method parameters `off`/`len` made `var` (renamed `off0`/`len0` → `off`/`len`) — required because Scala method params are immutable; logic is identical.
- Early-return `if (len == 0) { return; }` replaced with `if (len != 0) { ... }` guard — logically equivalent; Scala discourages early returns.
