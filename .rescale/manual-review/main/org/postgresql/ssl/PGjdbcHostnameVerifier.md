# ssl/PGjdbcHostnameVerifier.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/PGjdbcHostnameVerifier.scala
Verdict: S3
Coverage: original 4 methods (verify, verifyHostName, countChars inner, compare inner), port 4; missing: none

## Findings

- [S3] `countChars` (Scala companion, line 253–263) vs Java inner anonymous class: Java uses `while(true)/break`; Scala uses a `continue: Boolean` flag. Logic is identical. No comment marks the adaptation. Expected boundary/break adaptation. Marked: no

## Accepted adaptations

- `String | Null` parameter types on `verifyHostName` instead of `@Nullable String` — standard Scala Native nullability annotation replacement.
- Static fields (`LOGGER`, `INSTANCE`, `TYPE_DNS_NAME`, `TYPE_IP_ADDRESS`, `HOSTNAME_PATTERN_COMPARATOR`) moved to companion object — idiomatic Scala equivalent of Java `static`.
- `for-each` loops replaced with explicit `iterator()` / `while (it.hasNext())` — standard Scala idiom when iterating Java collections.
- `value.indexOf(ch.toInt, pos + 1)` instead of `value.indexOf(ch, pos + 1)` — Scala `Char` to `Int` widening is explicit; semantics identical for all BMP characters used here (`.`, `*`).
- SAN loop uses nested `if` guards instead of `continue` — equivalent inversion of the Java `continue`-on-negative-condition pattern; logic preserved exactly.
