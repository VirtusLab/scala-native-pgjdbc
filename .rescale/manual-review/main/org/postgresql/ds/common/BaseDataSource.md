# org/postgresql/ds/common/BaseDataSource.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ds/common/BaseDataSource.scala
Verdict: S3
Coverage: original 224 methods, port 224 (plus a private `ensureInitialized` helper); missing: none

## Findings
- [S3] `initializeFrom` vs Java `initializeFrom`: the serialize/deserialize round trip is replaced by a direct field copy (cloned arrays, fresh `Properties` with the same entries, shared Strings), and all source fields are read before any is written, so `source eq this` still works. Impact: same result, because the `properties` field never has `defaults` set. Marked: yes
- [S3] Static initializer (`Class.forName("org.postgresql.Driver")`) vs companion `Driver.ensureInitialized()`, with `BaseDataSource.ensureInitialized()` called in the constructor. Impact: the driver is registered at the same point as in pgjdbc. The ClassNotFoundException -> IllegalStateException branch cannot happen. LOGGER is still initialized before the driver load, as in Java. Marked: yes
- [S3] `writeBaseObject`/`readBaseObject` are ported 1:1. On Native the ObjectStream stubs throw, so these methods (and subclass serialization that uses them) fail at runtime. This follows from the initializeFrom comment. Impact: no Java serialization on Native, which is expected. Marked: yes (indirectly, via the initializeFrom comment)
- [S3] Idioms: `setProperty(PGProperty, ...)` uses if/else instead of an early `return`, a `match` instead of a `switch`, and `while` loops instead of `for`. `getReferenceProperty` moved to the companion. `@SuppressWarnings` annotations dropped. The Java logic, including the `portNumbers.length >= i` off-by-one check in `getUrl` and the null-ignoring TODO in `setProperty`, is kept verbatim. Marked: n/a (idiom)

## Accepted adaptations
- Driver load done by referencing the companion object directly instead of `Class.forName` (Native has no reflective class loading).
- Companion-object initialization is forced from the constructor so it runs as early as Java's `<clinit>`.
- `initializeFrom` copies fields directly instead of using Java object serialization, which Native javalib lacks. It keeps the same copy semantics.
