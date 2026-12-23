# jdbc/PgCallableStatement.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgCallableStatement.scala
Verdict: S2
Coverage: original 72 methods, port 72; missing: none

## Findings

- [S2] `callResult` field and `createBatchHandler` method: Java declares both as `protected`; Scala port declares both as `protected[jdbc]`. No comment explains the visibility narrowing. Because `PgCallableStatement`'s constructor is `private[jdbc]`, no subclass can exist outside the `jdbc` package, so the runtime behavior is identical. Marked: no

## Accepted adaptations

- try-with-resources (`try (ResourceLock ignore = lock.obtain())`) → manual try/finally with `ignore.close()` (Scala Native lacks AutoCloseable syntactic sugar)
- Java package-private class → Scala public class with `private[jdbc]` constructor; a `// Java: the class and its constructor are package-private.` comment marks the divergence
- Nullable fields and return types expressed via Scala 3 union types (`Array[Object | Null] | Null`, `Object | Null`, etc.) instead of `@Nullable` checker annotations
- `locally { ... }` block used for constructor body initialization (standard Scala idiom)
- Double-to-Float conversion: `((Double) result).floatValue()` → `java.lang.Float.valueOf(result.asInstanceOf[java.lang.Double].floatValue())` — explicit boxing for Scala's type system; semantically identical
- `callResult.nn(lastIndex - 1)` — `.nn` asserts non-null after a null guard; equivalent to Java's direct array access after the same guard
