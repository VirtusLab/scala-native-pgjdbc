# org/postgresql/util/HostSpec.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/HostSpec.scala
Verdict: OK
Coverage: original 10 methods (getHost, getPort, toString, equals, hashCode, getLocalSocketAddress, shouldResolve, matchesNonProxyHosts, toPattern, disjunctToRegex), port 10; missing: none

## Findings
None.

## Accepted adaptations
- `DEFAULT_NON_PROXY_HOSTS` moved from `public static final` class field to companion object `val` — standard Scala idiom, semantically equivalent.
- `Objects.hash(localSocketAddress, host, port)` becomes `Objects.hash(localSocketAddress, host, Integer.valueOf(port))` — explicit boxing replaces Java's implicit autoboxing; produces identical hash values.
- Private static methods `toPattern` and `disjunctToRegex` moved to companion object — standard Scala idiom for static-equivalent helpers.
- `var regex: String = null` initialization in `disjunctToRegex`: Java uses an uninitialized local (`String regex;`); Scala requires initialization. All branches assign before the return, so behavior is identical. No explicit-nulls flag is active in the build, so `String = null` is valid.
- `shouldResolve` and `matchesNonProxyHosts` restructured from early-return imperative style to if-else expressions — control flow is equivalent, all paths preserved.
