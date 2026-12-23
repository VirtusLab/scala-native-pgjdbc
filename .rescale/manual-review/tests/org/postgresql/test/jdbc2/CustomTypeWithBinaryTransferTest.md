# org/postgresql/test/jdbc2/CustomTypeWithBinaryTransferTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CustomTypeWithBinaryTransferTests.scala
Verdict: S2
Coverage: original 1 test method (parameterized across BinaryMode values), port 1 test per BinaryMode value via munit FunFixture; missing: none

## Findings

- [S2] `getPreferQueryMode` helper (port line 69-72) vs `preferQueryMode` field from `BaseTest4`: The original accesses a field on the shared `BaseTest4` superclass that is set during connection setup. The port introduces an unmarked helper that calls `con.unwrap(classOf[org.postgresql.PGConnection]).getPreferQueryMode()` and falls back to `PreferQueryMode.EXTENDED` when `pg != null` is false. The null guard is misleading: `Connection.unwrap` per the JDBC spec throws `SQLException` on mismatch rather than returning null, so `pg` can never be null here, making the fallback dead code. The end result is semantically equivalent assuming `PGConnection` exposes `getPreferQueryMode()`, but the divergence (new helper, dead-code null branch, different access path) is not commented. Marked: no

## Accepted adaptations

- JUnit 5 `@ParameterizedClass`/`@MethodSource` → munit `FunFixture` per-param test: structurally equivalent, every BinaryMode value covered.
- `@BeforeAll`/`@AfterAll` static methods → munit `beforeAll`/`afterAll` instance overrides with explicit `try/finally` close: equivalent lifecycle.
- `setUp()` override on `BaseTest4` (which held `con`) → `FunFixture.setup` opening a fresh connection per test with `params.binaryMode.connProps`: equivalent per-test setup/teardown contract.
- `binaryMode == BinaryMode.FORCE` (Java enum) → `params.binaryMode == BinaryMode.Force` (Scala enum naming convention): equivalent.
- `assertEquals(expected, actual, message)` (JUnit 5 argument order) → `assertEquals(obtained, expected, hint)` (munit argument order): correctly swapped, semantics identical.
- `TestCustomType` promoted from static inner class to top-level class: no behavioral difference.
- `toBytes` condition `(bytes.length - offset) <= byteValue.length` faithfully reproduces the same (pre-existing, inverted) condition from the original; this is a bug in both, not introduced by the port.
