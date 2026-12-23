# test/jdbc4/DatabaseMetaDataHideUnprivilegedObjectsTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/DatabaseMetaDataHideUnprivilegedObjectsTests.scala
Verdict: S2
Coverage: original 6 test methods, port 6; missing: none

## Findings

- [S2] `getUDTs` (Scala lines 357–374) vs Java `getUDTs`: Java uses `assertThat(list, not(hasItems(a, b)))` (Hamcrest), which passes when the list does NOT contain BOTH a and b simultaneously (i.e., it passes if even one item is absent). The Scala port uses `assert(!list.contains(a))` and `assert(!list.contains(b))` separately, which requires BOTH to be absent. The Scala assertion is semantically stricter and correctly captures the intended invariant, but the divergence is unmarked. Applies to all three schema checks (high_privileges_schema, low_privileges_schema, no_privileges_schema). Impact: Scala test can expose a partial-hiding bug the Java test would miss; no weakening of coverage. Marked: no

## Accepted adaptations

- JUnit 5 `@BeforeAll`/`@AfterAll` static methods → munit `beforeAll()`/`afterAll()` instance methods (standard munit suite lifecycle).
- JUnit 5 `@Test` → munit `test("name")` blocks.
- Hamcrest `hasItem`/`hasItems` + `assertThat` → `assert(list.contains(...))` / `assert(!list.contains(...))` for single-item checks; semantically equivalent for all usages except the `not(hasItems(...))` case noted above.
- `java.util.ArrayList` + Java-style iterator → `scala.collection.mutable.ListBuffer` converted to `List`.
- Java `static` class fields → Scala instance `var` fields (munit creates one instance per suite, so lifecycle is preserved).
