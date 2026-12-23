# org/postgresql/jdbc/SslNegotiation.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/SslNegotiation.scala
Verdict: S2
Coverage: original 2 methods (`of`, `value`) + 2 enum cases, port 2 methods + 2 enum cases; missing: none

## Findings
- [S2] `private val _value` (Scala) vs `private final String value` (Java): The backing field is renamed from `value` to `_value`. In Scala, fields and methods share the same namespace, so naming the constructor parameter `value` would conflict with the `value()` method defined in the same enum body; the rename is a necessary language-level adaptation. The field is `private`, so it is invisible to callers and there is no observable behavior change. No comment marks this divergence. Impact: none.

## Accepted adaptations
- `of()` uses `boundary`/`break` with an explicit index-based `while` loop instead of a for-each with early return. Marked with a comment explaining that breaking inside a `for` closure on Scala Native would throw `boundary.Break` through the system unwinder, incurring an unacceptable cost; the while loop sidesteps this.
