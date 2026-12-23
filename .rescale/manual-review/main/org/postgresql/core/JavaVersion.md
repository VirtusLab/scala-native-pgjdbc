# org/postgresql/core/JavaVersion.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/JavaVersion.scala
Verdict: OK
Coverage: original 2 methods (getRuntimeVersion, from), port 2; missing: none

## Findings
None.

## Accepted adaptations
- Static members (`RUNTIME_VERSION`, `getRuntimeVersion`, `from`) moved to a Scala companion object — idiomatic Scala 3 pattern, functionally equivalent to Java static enum members.
- `enum JavaVersion extends java.lang.Enum[JavaVersion]` used to maintain Java-enum compatibility with Scala Native; enum case order (v1_8, other) preserved, so ordinals are unchanged.
