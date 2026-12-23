# test/jdbc2/PGObjectSetTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PGObjectSetTests.scala
Verdict: OK
Coverage: original 2 test methods × 20 parameterized instances = 38 effective executions, port 38 generated tests (20 setNullAsPGobject + 18 setNullAsPGobjectSubtype); missing: none

## Findings
None.

## Accepted adaptations
- Reflection-based `type.getConstructor().newInstance()` replaced by explicit `create: () => PGobject` lambdas in `PGObjectTestCase`; Scala Native has no `java.lang.reflect.Constructor`. Marked in source with two comments.
- `setNullAsPGobjectSubtype` for `PGobject.class` changed from early-return inside the test to never generating the test; semantics are identical (zero assertions run for that case). Unmarked but structurally obvious from the `if tc.tpe != classOf[PGobject]` guard.
- An extra assertion `assert(obj.getClass eq tc.tpe, ...)` was added in `setNullAsPGobjectSubtype` to verify the `create()` lambda builds the correct class; this is additive and does not weaken any original assertion.
- `assertNull(rs.getObject(1), msg)` (JUnit) replaced by `assertEquals(rs.getObject(1), null, msg)` (munit); semantically identical.
- `ps` and `rs` are explicitly closed at the end of `testSet`; original did not close them (relying on BaseTest4 connection teardown). Additive improvement.
- `BinaryMode.values()` (exhaustive enum iteration) replaced by `List(BinaryMode.Regular, BinaryMode.Force)`; equivalent because `BinaryMode` has exactly these two cases.
