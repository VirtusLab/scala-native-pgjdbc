# test/jdbc2/DatabaseEncodingTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/DatabaseEncodingTests.scala
Verdict: OK
Coverage: original 3 test cases, port 3; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `@BeforeEach`/`@AfterEach` lifecycle replaced with munit `FunFixture[Connection]` (`conn`); setup and teardown logic is identical.
- `encoding` test uses `conn.test(...)` (fixture-bound) while `uTF8Decode` and `truncatedUTF8Decode` use plain `test(...)` — correct, as only `encoding` needs a live DB connection.
- JUnit `assertEquals(expected, actual, message)` argument order swapped to munit `assertEquals(obtained, expected, clue)` throughout; semantically equivalent (same equality check, only error-message labeling differs).
- Java `for` loops with `continue` for the surrogate range skip in `uTF8Decode` translated to `while` loop with `if ch < 0xd800 || ch >= 0xe000 then` guard — De Morgan equivalent of the original `if (ch >= 0xd800 && ch < 0xe000) continue`.
- `testHighUnicode` local variable (always `true`) preserved as a `val`; high-Unicode path is exercised identically.
- `dumpString` ported from static Java method to private Scala method; logic is character-by-character identical.
