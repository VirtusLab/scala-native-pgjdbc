# util/NumberParserTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/NumberParserTests.scala
Verdict: OK
Coverage: original 3 test methods, port 3; missing: none

## Findings
None.

## Accepted adaptations
- `assertEquals(expected, actual, msg)` (JUnit5) reordered to `assertEquals(obtained, expected, clue)` (munit) — standard framework convention change, semantics preserved.
- `Long.MAX_VALUE`/`Long.MIN_VALUE` → `Long.MaxValue`/`Long.MinValue`: Scala stdlib naming, equivalent.
- `java.util.ArrayList` → `List.newBuilder[Long]`: idiomatic Scala collection builder, equivalent accumulation.
- JUnit `@Test` → munit `test(...)`: expected test framework adaptation.
- `java.lang.Long.toString(...)` used explicitly in Scala to disambiguate from Scala's `Long.toString` — correct and equivalent.
