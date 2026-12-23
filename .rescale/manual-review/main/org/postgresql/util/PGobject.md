# util/PGobject.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PGobject.scala
Verdict: OK
Coverage: original 9 methods, port 9; missing: none

## Findings
None.

## Accepted adaptations
- `@EnableReflectiveInstantiation` added on the class (Scala Native line 25): replaces `Class.getDeclaredConstructor`/`Class.forName` reflection used by `PgConnection.getObject`; comment explains the reason.
- `protected static boolean equals(Object a, Object b)` becomes `protected def equals(a: AnyRef | Null, b: AnyRef | Null): Boolean` instance method (Scala line 131): Java static members have no equivalent protected-and-subclass-visible Scala companion slot; the comment explains that the overload is callable unqualified from subclasses just as the static was. Behavior is identical.
- Field visibility changed from Java `protected` to `protected[util]` (lines 30-31): `protected[util]` grants the same access as Java `protected` (subclasses at any package + same package), so this is semantically equivalent.
- `toString` returns `getValue().asInstanceOf[String]` (line 116): Java's `@SuppressWarnings("nullness")` suppresses the same concern; at runtime both return null when value is null, matching the original contract.
