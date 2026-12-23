# org/postgresql/jdbc/BooleanTypeUtil.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/BooleanTypeUtil.scala
Verdict: OK
Coverage: original 5 methods, port 5; missing: none

## Findings
None.

## Accepted adaptations
- Logger initialized with a string literal `"org.postgresql.jdbc.BooleanTypeUtil"` instead of `BooleanTypeUtil.class.getName()`: identical runtime value, appropriate for Scala Native where class mirrors may differ.
- `fromCharacter` takes `Char` (primitive) instead of `Character` (boxed); call site unboxes with `.charValue()` and the exception path re-boxes with `java.lang.Character.valueOf(charval)` — semantically identical.
- `"1" == v` / `"0" == v` in `fromString`: Scala `==` on `String` delegates to `.equals()`, equivalent to Java's `"1".equals(val)`.
- `private[jdbc] object` replaces Java package-private class with private constructor: same effective visibility within the `jdbc` package.
