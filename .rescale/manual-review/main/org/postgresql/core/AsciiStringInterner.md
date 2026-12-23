# org/postgresql/core/AsciiStringInterner.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/AsciiStringInterner.scala
Verdict: OK
Coverage: original 7 methods (putString, getString, getStringIfPresent, cleanQueue, hashKey, arrayEquals, toString), port 7; missing: none

## Findings
None.

## Accepted adaptations
- Static inner classes (BaseKey, TempKey, Key) moved to companion object — required by Scala (no static members in classes); visibility widened to `private[core]` to stay consistent with the `private[core]` cache field that exposes `BaseKey` in its type signature.
- `boundary { break(...) }` used in getString, getStringIfPresent, hashKey, and arrayEquals for early returns — universal Scala Native idiom replacing Java's `return` and `break`.
- `cleanQueue` while-with-assignment idiom (`while ((ref = poll()) != null)`) split into an explicit pre-loop poll + poll at end of loop body — exact semantics preserved.
- `castNonNull` import and usage retained as-is from pgjdbc's nullness checker annotation.
