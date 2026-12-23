# ssl/DbKeyStoreSocketFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/DbKeyStoreSocketFactory.scala
Verdict: S2
Coverage: original 3 methods (constructor, getKeyStorePassword, getKeyStoreStream), port 3; missing: none

## Findings
- [S2] `object DbKeyStoreSocketFactory { class DbKeyStoreSocketException }` vs `public static class DbKeyStoreSocketException`: Java static nested class moved to companion object without an explanatory comment. Behavior is identical (accessed as `DbKeyStoreSocketFactory.DbKeyStoreSocketException` in both cases) but the move is unmarked. Impact: none observable. Marked: no.

## Accepted adaptations
- `@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation` on the class — marked with a comment explaining that subclasses need reflective instantiation for the sslfactory mechanism on Scala Native.
- `locally { ... }` block wrapping the two try-catch sequences — standard Scala idiom for constructor initialization code; functionally equivalent to a Java constructor body.
- `@throws[DbKeyStoreSocketFactory.DbKeyStoreSocketException]` annotation on the constructor — Scala equivalent of `throws DbKeyStoreSocketException` in Java.
- Two `var`s initialized to `null` before the first try block — mirrors the Java local variables declared before the try block; scoping and initialization order are identical.
