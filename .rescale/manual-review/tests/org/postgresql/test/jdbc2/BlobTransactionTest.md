# test/jdbc2/BlobTransactionTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/BlobTransactionTests.scala
Verdict: OK
Coverage: original 1 test case (`concurrentReplace`), port 1; missing: none

## Findings
None.

## Accepted adaptations
- `val`-based variable naming (`updatePstmt`, `pstmt2b`, `rs2b`) replaces Java's mutable reassignment of `pstmt`/`pstmt2`/`rs2`; Scala's `val` immutability requires separate names — functionally identical.
- Privileged-connection setup uses `st` + `st2` as separate `val`s rather than re-assigning a single `st` — identical logic.
- `assertEquals(obtained, expected)` argument order follows munit convention vs JUnit 5's `(expected, actual)` — same assertion.
- `munitTimeout = 60s` added as munit infrastructure default; no equivalent in original JUnit 5 test (benign addition for a network-I/O test).
