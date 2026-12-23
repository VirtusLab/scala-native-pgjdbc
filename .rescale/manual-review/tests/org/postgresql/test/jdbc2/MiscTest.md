# test/jdbc2/MiscTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/MiscTests.scala
Verdict: S3
Coverage: original 5 test cases (4 active + 1 @Disabled), port 5 (4 active + 1 ignored); missing: none

## Findings
- [S3] `error` / `warning` serialization checks: `ObjectOutputStream.writeObject` skipped on Scala Native via `assume(!TestUtil.isScalaNative, TestUtil.NoJavaSerialization)`. In `error`, the main assertion (exception thrown by `select 1/0`) still runs on Native; only the serialization verification is skipped. In `warning`, the same assume inside the while loop skips the body on the first warning encountered. Both divergences are marked with comments. Impact: serialization of SQLException/SQLWarning is not verified on Native. Marked: yes

## Accepted adaptations
- `assertNotNull(rs)` → `assert(rs != null)`: idiom change, functionally identical
- `try { stmt.execute(...); fail(...) } catch (SQLException ex)` → `val ex = intercept[SQLException] { ... }`: standard MUnit idiom, semantically equivalent (fails if no exception thrown)
- `con.close()` explicit call in `error` and `xtestLocking` → connection lifecycle managed by `BaseTest` / `conn.test {}` fixture
- `@Disabled` on `xtestLocking` → `.ignore` in MUnit; comment notes it was disabled in the original
- `con.commit()` position in `error`: original has it after the catch block; port has it at the end of the test lambda. On Native the test is assumed before reaching it, but the connection is managed by `BaseTest` and the PostgreSQL transaction was already aborted by the error
