# org/postgresql/util/MD5Digest.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/MD5Digest.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- `class MD5Digest` with private constructor -> `object MD5Digest`: standard Scala idiom for a static-only utility; semantics are identical.
- `for` loop with `pos++` increments -> `while` loop with explicit `pos += 1`: idiomatic Scala Native (avoids boxing); logic is equivalent.
- Hex literal case: `0xFF`/`0xF` (Java) vs `0xff`/`0xf` (Scala): no semantic difference.
