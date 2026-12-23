# org/postgresql/util/URLCoder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/URLCoder.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- `public final class URLCoder` with `static` methods → `object URLCoder`: standard Scala idiom for a Java utility class with only static members; external call site (`URLCoder.decode(...)`) is identical.
