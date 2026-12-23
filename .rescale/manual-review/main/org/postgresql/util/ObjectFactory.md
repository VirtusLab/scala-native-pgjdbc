# org/postgresql/util/ObjectFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/ObjectFactory.scala
Verdict: S3
Coverage: original 1 methods, port 1; missing: none

## Findings
None.

## Accepted adaptations
- `java.lang.reflect.Constructor` / `Class.getConstructor` replaced by `scala.scalanative.reflect.Reflect.lookupInstantiatableClass` and `InstantiatableClass.getConstructor` (Scala Native 0.5.8 has no `java.lang.reflect.Constructor`); documented in block comment lines 70-83.
- `ClassUtils.forName(classname, expectedClass, loader)` (= `Class.forName(...).asSubclass(expectedClass)`) replaced by `Reflect.lookupInstantiatableClass` + `ClassUtils.asSubclass(cls.runtimeClass, expectedClass)`; same ClassNotFoundException / ClassCastException semantics preserved.
- `Constructor.newInstance(args)` auto-wraps constructor exceptions in `InvocationTargetException`; port wraps all `Throwable` from `c.newInstance(args*)` explicitly — equivalent because `IllegalAccessException` and `IllegalArgumentException` from the JVM reflection machinery cannot occur with Scala Native's registry model; marked.
- Abstract-class `InstantiationException` is unreproducible (registry only holds instantiatable classes); reported as `ClassNotFoundException` instead; marked.
- `NoSuchMethodException` message for the no-args fallback uses `classname + ".<init>()"` instead of the JVM-generated format; non-public API, no caller dependence on the string.
