# test/jdbc42/AdaptiveFetchSizeTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/AdaptiveFetchSizeTests.scala
Verdict: OK
Coverage: original 4 test cases, port 4; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `@Test` methods with class-level `connection`/`statement`/`resultSet` fields and `@AfterEach tearDown` replaced by munit `FunFixture` via `locally` blocks; the fixture teardown calls `closeDB` which cascade-closes any open statements/result sets, so resource cleanup on failure is equivalent.
- `assumeTrue` (JUnit) replaced by munit `assume`; skip semantics are identical.
- `adaptiveFetchingWithMoreData` expected-size arithmetic reordered from Java `(int)(long)(0.90 * max) / 10` to Scala `(0.90 * max).toLong / 10).toInt`; both truncate the double product to long before integer division, so results are identical.
- `Properties` objects initialised eagerly in `locally` blocks at class-init rather than inside each test body; since properties are write-once before connection open, the behaviour is unchanged.
- Instance fields removed; `statement` and `resultSet` are now local to each test body and explicitly closed at the end of the success path; the teardown covers the failure path via `closeDB`.
