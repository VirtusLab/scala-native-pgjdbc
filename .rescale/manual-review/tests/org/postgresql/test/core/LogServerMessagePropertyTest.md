# test/core/LogServerMessagePropertyTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/LogServerMessagePropertyTests.scala
Verdict: OK
Coverage: original 6 test cases, port 6; missing: none

## Findings
None.

## Accepted adaptations
- Two-overload `testViolatePrimaryKey(props, batch)` / `testViolatePrimaryKey(props)` collapsed into one method with a default parameter `batch: Boolean = false` — semantically identical.
- JUnit `assumeTrue(...)` replaced by munit `assume(...)` — correct munit idiom.
- Static helper methods and static final constants become instance `private def` / `private val` — no behavioral difference in a single-instance test class.
- `munitTimeout` set to 30 s — standard munit guard for network tests; no JUnit equivalent in original.
- Commented-out assertion `// TODO: Detail is locale-specific assertMessageDoesNotContain(message, "Detail:")` inside `batchWithLogServerErrorDetailDisabled` is faithfully absent from the port (it was already commented out in the original Java).
