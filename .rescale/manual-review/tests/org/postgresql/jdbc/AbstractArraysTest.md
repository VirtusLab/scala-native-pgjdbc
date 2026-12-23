# test/java/org/postgresql/jdbc/AbstractArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/AbstractArraysTest.scala
Verdict: OK
Coverage: original 9 test cases, port 9; missing: none

## Findings
None.

## Accepted adaptations
- `assertEquals(expected, actual, msg)` (JUnit 5) → `assertEquals(actual, expected, msg)` (munit) throughout; argument order swap is a standard JUnit→munit convention difference, semantics unchanged.
- Per-element equality in `assertArraysEquals` uses `java.util.Objects.equals` + `assert` instead of JUnit's `assertEquals(Object, Object)`: marked by comment explaining that Scala's `==` treats `Integer` and `Long` of the same value as equal, so `Objects.equals` preserves the stricter identity JUnit provides.
- `EncodingConnection` promoted from private inner class to a separate file in the same package (`org.postgresql.jdbc`) — standard Scala structural refactor; class is fully accessible and unchanged in purpose.
- `@Arrays` JUnit tag absent (no equivalent munit tag mechanism); tests are still compiled and executed, so coverage is unaffected.
- `A <: AnyRef` upper bound added to the generic parameter — required for `java.lang.reflect.Array` operations on Scala Native where generic array operations need a reference type bound.
