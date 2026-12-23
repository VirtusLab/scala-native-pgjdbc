# fastpath/FastpathArg.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/fastpath/FastpathArg.scala
Verdict: S2
Coverage: original 5 constructors + 1 package-private method + 1 static factory + 1 inner class, port same; missing: none

## Findings
- [S2] `ByteStreamWriterFastpathArg` visibility: Java defines it as a package-private static nested class (accessible to all classes in `org.postgresql.fastpath`), while the Scala port declares it `private` inside the companion object (accessible only within the companion object itself). This tightens access beyond what Java allows without explanation. Impact: any other class in the `fastpath` package that might reference `ByteStreamWriterFastpathArg` directly could no longer do so; in practice the only use is through the `of()` factory, so there is no observable behavior change. Marked: no

## Accepted adaptations
- Primary constructor corresponds to the Java `FastpathArg(byte @Nullable [], int, int)` overload; Scala uses `Array[Byte] | Null` for the nullable byte array — idiomatic Scala Native nullable handling.
- `ByteStreamWriterFastpathArg` moved from Java static inner class to a nested class inside the Scala companion object — standard Scala idiom for static inner classes.
- `populateParameter` declared `private[fastpath]` matching Java package-private semantics exactly.
