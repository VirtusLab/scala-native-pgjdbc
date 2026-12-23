# org/postgresql/core/NativeQuery.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/NativeQuery.scala
Verdict: OK
Coverage: original 7 methods, port 7; missing: none

## Findings
None.

## Accepted adaptations
- `java.lang.StringBuilder` used instead of `scala.collection.mutable.StringBuilder` to preserve the 3-argument `append(CharSequence, start, end)` call; marked with a comment in the port source.
- `calculateBindLength` takes `bindCount0` parameter and assigns to `var bindCount` to work around Scala's immutable parameters; equivalent to the Java original which mutates the parameter directly.
- Static fields `BIND_NAMES` / `NO_BINDS` and static methods moved to the companion object; `static {}` initializer replaced with a `locally {}` block — standard Scala idiom, semantically identical.
