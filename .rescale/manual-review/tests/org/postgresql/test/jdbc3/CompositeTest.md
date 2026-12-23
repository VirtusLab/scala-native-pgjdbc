# test/jdbc3/CompositeTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CompositeTests.scala
Verdict: OK
Coverage: original 8 test cases, port 8; missing: none

## Findings
None.

## Accepted adaptations
- `@BeforeAll`/`@BeforeEach`/`@AfterEach` → munit `beforeAll`/`FunFixture` setup/teardown: same lifecycle semantics.
- `assumeTrue` (JUnit) → `assume` (munit) for server-version guard in `beforeAll` and query-mode guards in `simpleArgumentSelect`/`complexArgumentSelect`: identical skip semantics.
- `assertTrue(x)` / `assertEquals(expected, actual)` / `assertNull(x)` → `assert(x)` / `assertEquals(obtained, expected)` / `assert(x == null)`: standard JUnit→munit idiom; pass/fail behavior is unchanged (equality is symmetric; null check is equivalent).
- `Array[String]` passed as `Array[AnyRef]` via `.asInstanceOf` to satisfy `createArrayOf` signature: required by Scala's type system without JVM erasure.
- `java.sql.Array` imported as `SqlArray` to avoid collision with Scala's `Array`: naming alias only, no semantic change.
