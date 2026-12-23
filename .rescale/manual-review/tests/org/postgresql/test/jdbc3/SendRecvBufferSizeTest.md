# test/jdbc3/SendRecvBufferSizeTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SendRecvBufferSizeTests.scala
Verdict: OK
Coverage: original 1 test case, port 1; missing: none

## Findings
None.

## Accepted adaptations
- JUnit4 `BaseTest4` subclass with `updateProperties`/`setUp`/`tearDown` overrides replaced by munit `FunSuite` with a `FunFixture[Connection]`; the fixture setup opens the connection with the same custom properties (SEND_BUFFER_SIZE=1024, RECEIVE_BUFFER_SIZE=1024), runs the same DDL/DML, and teardown drops the table and closes the connection — semantically identical.
- `munitTimeout` guard added (30 s); no equivalent in the original but harmless and expected for a network test.
