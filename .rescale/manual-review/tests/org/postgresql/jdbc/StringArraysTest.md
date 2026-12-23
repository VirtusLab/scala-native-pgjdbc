# test/java/org/postgresql/jdbc/StringArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/StringArraysTests.scala
Verdict: OK
Coverage: original 1 class (delegating constructor), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Test data moved to a companion object (`StringArraysTests.data`) — standard Scala idiom for class-level static state; semantically identical.
- Unicode escape `\u03C0` replaced with the literal `π` character — same code-point, no semantic change.
