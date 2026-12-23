# fastpath/Fastpath.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/fastpath/Fastpath.scala
Verdict: OK
Coverage: original 12 methods, port 12; missing: none

## Findings
None.

## Accepted adaptations
- `NUM_OIDS` and `createOIDArg` moved to companion object — correct Scala equivalent of Java `static`.
- `for` loop in `fastpath(Int, Array[FastpathArg])` replaced with `while` loop — identical semantics.
- `Int.box`/`Long.box` used in `addFunction`, `addFunctions`, and the deprecated `fastpath(Int, Boolean, ...)` to handle Scala's non-auto-boxing of primitives into `java.util.Map[String, Integer]` and `AnyRef | Null`.
- `createOIDArg` uses local `var o` instead of mutating the parameter — necessary because Scala parameters are `val`.
- `@nowarn("cat=deprecation")` on `fastpath(Int, Array[FastpathArg])` suppresses warning from calling deprecated `executor.createFastpathParameters`/`executor.fastpathCall` — appropriate.
- Return type `@Nullable Object` translated to `AnyRef | Null` — correct Scala 3 union type equivalent.
