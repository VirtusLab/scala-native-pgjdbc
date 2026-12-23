# org/postgresql/core/PGBindException.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/PGBindException.scala
Verdict: OK
Coverage: original 2 methods (constructor + getIOException), port 2; missing: none

## Findings
None.

## Accepted adaptations
- Java explicit constructor body `this.ioe = ioe` replaced by Scala constructor parameter `private val ioe: IOException` — standard Scala idiom, fully equivalent.
