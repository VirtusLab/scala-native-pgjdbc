# org/postgresql/jdbc/EscapedFunctions.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/EscapedFunctions.scala
Verdict: S3
Coverage: original 32 methods (27 public sql* translators + 2 private helpers + createFunctionMap + getFunction + 1 private constantToInterval + 1 private constantToDatePart), port 32; missing: none

## Findings
None.

## Accepted adaptations
- `functionMap` / `createFunctionMap` removed and `getFunction` made to always return `null`: Scala Native has no runtime reflection so `Class.getDeclaredMethods()` cannot be used to populate the method map. The comment at lines 119-123 of the port explains this clearly and correctly notes that `EscapedFunctions` is deprecated; the active implementation is `EscapedFunctions2`. The import of `java.lang.reflect.Method` is retained solely for the return-type annotation on `getFunction`. Marked.
- `for`-loop in `sqlconcat` translated to a `while`-loop: semantically equivalent; standard Scala Native idiom.
- Java `static` class converted to a Scala `object`: idiomatic and structurally equivalent; all constants and methods remain accessible via the same fully-qualified path.
