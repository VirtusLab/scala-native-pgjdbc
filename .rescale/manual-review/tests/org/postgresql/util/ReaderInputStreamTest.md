# test/java/org/postgresql/util/ReaderInputStreamTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/util/ReaderInputStreamTests.scala
Verdict: OK
Coverage: original 18 test cases, port 18; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `assertThrows(X.class, () -> ...)` replaced by munit `intercept[X] { ... }` throughout — semantically identical.
- `assertEquals(expected, actual, msg)` (JUnit 5 argument order) replaced by `assertEquals(obtained, expected, msg)` (munit argument order) in the `read` helper and inline assertions — same equality check, different framework convention; error messages will correctly label obtained vs expected.
- `private static` inner class `SingleCharPerReadReader` moved to companion object `ReaderInputStreamTests` — no behavior change, Scala idiom for static-equivalent members.
- Constants `LEADING_SURROGATE` / `TRAILING_SURROGATE` moved from instance class body to companion object — no semantic change.
- Package retained as `org.postgresql.util` (not remapped to `tests.*`); comment in the port explains this is required because the two-argument `ReaderInputStream(Reader, int)` constructor is package-private.
