# org/postgresql/core/ServerVersion.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/ServerVersion.scala
Verdict: S1
Coverage: original 3 methods + 22 enum cases, port 3 methods + 22 enum cases; missing: none

## Findings

- [S1] `parseServerVersionStr` Scala line 97 vs Java line 158: The Java condition for the pre-parsed
  (>= 10000) verbatim-return branch is `parsepos.getIndex() == serverVersion.length() && versionParts == 1`,
  which requires that the entire string was consumed. The Scala port checks only `versionParts == 1`,
  dropping the full-consumption guard. As a result, strings like `"90401abc"` (trailing non-numeric
  garbage) or `"90401."` (trailing lone dot) that Java rejects with `NumberFormatException` are silently
  accepted by the Scala port, returning `90401`. Java's own comment on that branch says "return it
  verbatim, but only if there's nothing else in the version. If there is, treat it as a parse error."
  Impact: malformed server-version strings that should raise an error are silently accepted, potentially
  masking corrupted wire data or invalid configuration values. Marked: no.

## Accepted adaptations

- `NumberFormat` / `ParsePosition` replaced by manual digit-scanning loop — necessary because
  `java.text.NumberFormat` with locale-aware integer parsing is not available in Scala Native's javalib;
  the custom loop is semantically equivalent for all well-formed inputs.
- Scala `enum` with companion `object` replaces Java's `enum` with static methods — idiomatic Scala 3,
  no behavioral change.
- `@Nullable String` becomes `String | Null` — standard Scala 3 / Scala Native nullable annotation
  equivalent.
- `private[core]` visibility on `parseServerVersionStr` preserves the original package-private access
  level within the `core` package.
