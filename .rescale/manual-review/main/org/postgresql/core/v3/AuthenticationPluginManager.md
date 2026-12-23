# org/postgresql/core/v3/AuthenticationPluginManager.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/AuthenticationPluginManager.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings

None.

## Accepted adaptations

- Package-private class with static methods → Scala `object` with a companion `private class`; logger obtained via `classOf[AuthenticationPluginManager].getName` which resolves to the same FQCN as the Java side.
- `@FunctionalInterface PasswordAction` → Scala `trait PasswordAction`; SAM/lambda calling convention not needed in Scala, anonymous class used at the call site in `withEncodedPassword`.
- `authPlugin.getPassword(type)` → `authPlugin.nn.getPassword(\`type\`)`: `.nn` is the Scala Native non-null assertion used because `ObjectFactory.instantiate` returns a nullable type; semantically identical (NPE on null just like Java).
- `(char) 0` / `(byte) 0` casts → `0.toChar` / `0.toByte`: identical runtime values, standard Scala idiom.
- Inner lambda in `withEncodedPassword` expanded to an explicit anonymous `PasswordAction` instance; logic is byte-for-byte identical.
