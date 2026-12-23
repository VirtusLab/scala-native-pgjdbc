# org/postgresql/core/QueryExecutor.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/QueryExecutor.scala
Verdict: S3
Coverage: original 68 methods + 13 constants, port 68 methods + 13 constants; missing: none

## Findings
- [S3] Constants moved from interface body to companion object: Java interface constants (`QUERY_ONESHOT`, `QUERY_NO_METADATA`, … `QUERY_READ_ONLY_HINT`, `MAX_SAVE_POINTS`) are `public static final int` fields on the interface, inheritable by implementing classes. The Scala port places them in the `QueryExecutor` companion object. External callers reach them identically via `QueryExecutor.CONSTANT_NAME`, but implementing classes cannot reference the constants unqualified without an `import QueryExecutor._`. Marked: no (standard Scala idiom, no comment required).

## Accepted adaptations
- Java `interface QueryExecutor` → Scala `trait QueryExecutor`: standard JVM-to-Scala-Native trait mapping.
- `@Nullable ParameterList` / `byte @Nullable []` / `@Nullable SQLWarning` / `@Nullable TimeZone` / `@Nullable String` → `ParameterList | Null` / `Array[Byte] | Null` / `SQLWarning | Null` / `TimeZone | Null` / `String | Null`: explicit-null union types, idiomatic Scala Native.
- `String @Nullable ... columnNames` (nullable elements in vararg) → `columnNames: String*`: Scala's type system cannot annotate individual vararg elements as nullable; behaviorally equivalent at runtime.
- `Object` → `AnyRef` for `createQueryKey` and `createQueryByKey`/`borrowQueryByKey` parameter/return types: standard Scala equivalent.
- `Map<String,String>` / `List<NativeQuery>` / `Set<? extends Integer>` / `Set<Integer>` → `JMap`, `JList`, `JSet` aliases: necessary Scala-Java interop aliases, semantically identical.
- `@Deprecated` annotation on `createFastpathParameters`, `fastpathCall`, `getBinaryReceiveOids`, `getBinarySendOids`, `QUERY_DISALLOW_BATCHING` → Scala `@deprecated(...)`: idiomatic translation of Java deprecation markers.
