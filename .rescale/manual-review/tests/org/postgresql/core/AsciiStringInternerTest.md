# test/java/org/postgresql/core/AsciiStringInternerTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/core/AsciiStringInternerTests.scala
Verdict: OK
Coverage: original 5 test cases, port 5; missing: none

## Findings
None.

## Accepted adaptations
- `assertEquals(expected, actual)` (JUnit 5 order) → `assertEquals(obtained, expected)` (munit order): all three call sites in `canonicalValue`, `nonAsciiValue`, and `testToString` are flipped consistently to match munit's convention; semantics are identical.
- `assertSame` / `assertNotSame` → `assert(a eq b)` / `assert(!(a eq b))`: idiomatic Scala reference-equality; identical semantics.
- `assertTrue(cond)` → `assert(cond)`: direct equivalent in munit.
- `length.add(str.length())` → `length.add(str.length().toLong)`: `LongAdder.add` requires a `Long`; Scala `Int` does not widen automatically, so `.toLong` is correct and required.
- Lambda `Callable[Void]` with explicit `return null` → Scala SAM lambda with trailing `null` expression: equivalent.
