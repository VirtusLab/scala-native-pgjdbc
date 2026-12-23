# org/postgresql/util/ClassUtils.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/ClassUtils.scala
Verdict: S3
Coverage: original 1 methods, port 2; missing: none (extra `asSubclass` is a required helper, not a missing original member)

## Findings
None.

## Accepted adaptations
- `forName`: `Class.forName(className, false, classLoader)` replaced by `Reflect.lookupInstantiatableClass(className)` — Scala Native has no `Class.forName`; the registry covers the classes this driver actually loads (`PGobject`, `AuthenticationPlugin`, `SocketFactory`, etc.). Marked with comment at port line 39-42.
- `forName`: `classLoader` parameter accepted but unused — Scala Native class loading has no loader concept. Marked in same comment ("The class loader has no meaning here").
- `asSubclass` helper added — Scala Native's javalib lacks `Class.asSubclass`; the helper replicates the JDK contract. Marked with comment at port line 49. Exception message is `klass.toString()` rather than the more verbose JDK message, but the semantics (throws `ClassCastException` when not assignable) are identical.
