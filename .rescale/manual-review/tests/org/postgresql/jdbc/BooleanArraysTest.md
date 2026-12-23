# org/postgresql/jdbc/BooleanArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/BooleanArraysTests.scala
Verdict: OK
Coverage: original 1 class (delegating constructor only), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Static field `booleans` moved to companion object `val data` — idiomatic Scala, semantically identical to `static final`.
- `boolean[]` becomes `Array[Boolean]`; type parameter `boolean[]` becomes `Array[Boolean]` — standard primitive-to-boxed mapping in Scala/Scala Native.
- Constructor data is passed via companion reference rather than a local field — equivalent at runtime.
