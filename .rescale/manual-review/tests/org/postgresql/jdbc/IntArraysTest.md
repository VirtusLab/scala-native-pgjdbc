# test/java/org/postgresql/jdbc/IntArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/IntArraysTests.scala
Verdict: OK
Coverage: original 1 test class (delegates all tests to AbstractArraysTest via constructor), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Static field `ints` moved to companion object `IntArraysTests.data` — standard Scala idiom, same values and shape.
- Primary constructor call replaces `super(ints, true, Oid.INT4_ARRAY)` body — identical arguments.
