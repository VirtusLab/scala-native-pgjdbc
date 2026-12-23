# org/postgresql/util/LruCache.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/LruCache.scala
Verdict: OK
Coverage: original 5 methods (get, borrow, put, putAll, evictValue), port 5; missing: none

## Findings
None.

## Accepted adaptations
- `boundary { break(false) }` replaces `return false` in `removeEldestEntry` — standard Scala Native idiom for non-local returns inside overridden methods; semantically identical.
- `EvictAction` and `CreateAction` moved from inner `interface` to `trait` in companion `object LruCache` — idiomatic Scala, no behavioral difference.
- `prev ne value` replaces Java `prev != value` for reference inequality — correct: Java `!=` on objects is reference comparison, Scala `ne` is the direct equivalent.
- `@targetName("gettableGet")` on `get` override — Scala 3 name-disambiguation for the `Gettable` mixin; no runtime effect.
- Explicit `Iterator` loop in `putAll` instead of for-each — functionally identical; for-each is unavailable in this Scala style.
- Nullable constructor parameters expressed as `T | Null` — standard Scala 3 explicit-null encoding of `@Nullable`.
