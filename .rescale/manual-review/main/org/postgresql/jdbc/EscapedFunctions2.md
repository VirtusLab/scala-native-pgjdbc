# org/postgresql/jdbc/EscapedFunctions2.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/EscapedFunctions2.scala
Verdict: S3
Coverage: original 37 methods, port 37; missing: none

## Findings
None.

## Accepted adaptations
- [S3] `FUNCTION_MAP: ConcurrentMap<String, Method>` → `ConcurrentMap[String, FunctionHandler]` where `FunctionHandler = (StringBuilder, JList[? <: CharSequence]) => Unit`: Scala Native has no method reflection, so `java.lang.reflect.Method` objects are replaced with function values of the same signature. Marked with a block comment at the top of the object explaining the substitution. All 37 `sqlXXX` handlers are enumerated by hand in `METHODS` and registered in `createFunctionMap`. The `getFunction` return type changes accordingly from `@Nullable Method` to `FunctionHandler | Null`; callers must invoke the handler directly instead of via `Method.invoke`.
- [S3] `appendCall`: Java `for` loops replaced by `while` loops — identical semantics, standard Scala Native idiom.
- [S3] `constantToDatePart`: Java explicit `return` statements replaced by Scala `if-else` expression returning the string value — identical semantics.
