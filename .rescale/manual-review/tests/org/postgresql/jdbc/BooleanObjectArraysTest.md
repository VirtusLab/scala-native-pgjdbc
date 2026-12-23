# test/java/org/postgresql/jdbc/BooleanObjectArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/BooleanObjectArraysTests.scala
Verdict: OK
Coverage: original 1 test class (0 test methods, delegates all to AbstractArraysTest), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Companion object used to hold `data` instead of a Java `static` field — standard Scala idiom, semantically identical.
- `java.lang.Boolean` aliased as `JBoolean` to disambiguate from Scala's `Boolean` — no behavioral change.
- Data passed to superclass constructor via companion object reference rather than a field reference in the class body — equivalent.
