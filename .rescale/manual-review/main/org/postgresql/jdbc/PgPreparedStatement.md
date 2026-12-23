# org/postgresql/jdbc/PgPreparedStatement.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgPreparedStatement.scala
Verdict: S2
Coverage: original ~104 methods (constructors and overloads included), port ~104; missing: none

## Findings
- [S2] `setObject(i, in, Types.SQLXML, scale)` non-SQLXML branch (Scala l.580-583) vs `setSQLXML(parameterIndex, new PgSQLXML(connection, in.toString()))` (Java l.591): the port throws `Driver.notImplemented(PgSQLXML, ...)` (SQLFeatureNotSupportedException) where pgjdbc wraps the value in a PgSQLXML and binds it as XML. Impact: `setObject(i, "<a/>", Types.SQLXML)` works on pgjdbc and fails here. Marked: yes (`TODO(slice: PgSQLXML)`). It is rated S2 rather than S3 because the reason is temporary: PgSQLXML.scala is still an `abstract` skeleton. This is an open functional gap, not a permanent Native exception.
- [S2] `castToInt/Short/Long/Float/Double` (Scala l.1690-1797) vs the Java `instanceof` chains (l.804-942): rewritten as `match` returning `Option`, with the "cannot cast" throw moved outside the `try` through `getOrElse`. Equivalent: the same branches, the same exceptions and causes, and the no-match exception is still not wrapped. Impact: none observable. Marked: no.

## Accepted adaptations
- The class is public in Scala but its constructors are `private[jdbc]`. A comment notes that Java's class is package-private. No behavioural effect.
- `defaultTimeZone` is `private[jdbc]` instead of `private`, so TimezoneCachingTests can read it without reflection (commented, behaviour unchanged).
- `getArrayType` walks `ArrayEncoding.componentTypeOf` instead of `Class.getComponentType` (no array reflection on Native). The leaf class matches pgjdbc on the JVM (commented, docs/ARRAYS.md 6.4).
- `setObjectArray` NoInfo path: on Native, an array with no non-null leaf is bound as an untyped `{}` or text literal with Oid.UNSPECIFIED. pgjdbc's `getJavaArrayType` lookup cannot work there because types are erased (commented in detail, docs/ARRAYS.md 6.5).
- DATE/TIME/TIMESTAMP branches of `setObject(..., int, int)`: Java `break`-out-of-switch is restructured into if/else that calls the setter in each branch (commented, equivalent).
- `setCharacterStreamPost71`: `while(true)`/`break` is replaced with a loop flag (commented, equivalent).
- `createBlob` and `setBlob(int, Blob)`: try-with-resources is expanded by hand. Close order, suppressed exceptions, the null-resource skip and IOException wrapping all match Java (commented).
- Nullable `T | Null` with `.nn`, `protected` -> `protected[jdbc]`, and `Integer.valueOf` boxing for GT.tr args are idiom-level changes.
