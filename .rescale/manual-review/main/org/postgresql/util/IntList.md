# org/postgresql/util/IntList.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/IntList.scala
Verdict: OK
Coverage: original 7 methods, port 7; missing: none

## Findings
None.

## Accepted adaptations
- `EMPTY_INT_ARRAY` moved from static class field to companion object (standard Scala pattern for Java statics).
- Instance field `size` renamed to `_size` to avoid collision with the `size()` method (Scala fields and methods share the same namespace).
- `toString` uses a `while` loop instead of a `for` loop; output is identical.
- Exception message in `get` uses string interpolation (`s"Index: $i, Size: ${_size}"`); produces the same string as the Java concatenation.
