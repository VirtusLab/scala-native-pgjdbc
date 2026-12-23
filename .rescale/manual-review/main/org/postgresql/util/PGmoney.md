# org/postgresql/util/PGmoney.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PGmoney.scala
Verdict: S3
Coverage: original 8 methods, port 8; missing: none

## Findings
- [S3] `_isNull` / `override def isNull()` vs public field `isNull`: The Java original exposes `isNull` as a directly writable public field; the port renames storage to `_isNull` and overrides `isNull()` from `PGobject` to return it, making it read-only from outside. The divergence is explained in a source comment ("it would clash with PGobject.isNull which is a zero-arg method"). All internal reads/writes are consistent. Impact: code that previously wrote `pgmoney.isNull = true` directly cannot do so; in practice `setValue` is the only correct entry point. Marked: yes.

## Accepted adaptations
- `isNull` public field → private `_isNull` + `override def isNull(): Boolean` to avoid clash with `PGobject.isNull()` method in Scala; explained by an in-source comment.
- `Serializable` not re-declared on `PGmoney`; inherited from `PGobject` which explicitly extends `Serializable` in the port — no behavioral difference.
- `@Nullable String` parameter / return types expressed as `String | Null` union type — standard Scala Native nullability idiom.
