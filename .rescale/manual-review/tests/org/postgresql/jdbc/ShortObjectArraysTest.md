# test/java/org/postgresql/jdbc/ShortObjectArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/ShortObjectArraysTests.scala
Verdict: OK
Coverage: original 0 test cases (all tests inherited from AbstractArraysTest), port 0; missing: none

## Findings
None.

## Accepted adaptations
- Helper method `s(v: Int): JShort` added in companion object to construct `java.lang.Short` values, because Scala does not auto-box integer literals to `java.lang.Short` as Java does; semantics are identical.
- Companion object used to hold static data (`data` val), replacing Java's `static final` field; idiomatic Scala equivalent.
