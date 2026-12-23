# util/PGPropertyUtilTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PGPropertyUtilTests.scala
Verdict: OK
Coverage: original 3 test cases, port 3; missing: none

## Findings
None.

## Accepted adaptations
- `assertFalse`/`assertTrue` replaced by `assert(!...)` / `assert(...)`: semantically identical.
- `assertEquals(expected, actual)` (JUnit 5) flipped to `assertEquals(obtained, expected)` (munit convention): correct adaptation, same values checked.
- `static final String[][] TRANSLATION_TABLE` -> `private val TRANSLATION_TABLE: Array[Array[String]]`: idiomatic Scala, identical data.
