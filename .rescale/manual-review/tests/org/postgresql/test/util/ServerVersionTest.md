# test/util/ServerVersionTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/UtilTests.scala (`ServerVersionTests` class)
Verdict: S3
Coverage: original 2 test cases, port 2; missing: none

## Findings
- [S3] `versions` — `assertEquals` argument order is swapped throughout (munit convention: `(obtained, expected)` vs JUnit 5: `(expected, actual)`). Test pass/fail behaviour is identical; only error-message labeling differs. This is an expected JUnit→munit idiom change applied consistently across the whole file. Marked: no (convention, not a code comment, but no semantic change).

## Accepted adaptations
- `assertTrue(a < b, msg)` → `assert(a < b, msg)`: standard munit equivalent.
- `assertEquals(expected, actual)` → `assertEquals(obtained, expected)`: universal munit argument-order convention; no behavioral difference.
