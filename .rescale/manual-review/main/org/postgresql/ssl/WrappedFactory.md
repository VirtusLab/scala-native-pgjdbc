# ssl/WrappedFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/WrappedFactory.scala
Verdict: OK
Coverage: original 7 methods, port 7; missing: none

## Findings
None.

## Accepted adaptations
- `@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation` added to the class (Scala port lines 23-24): marked with a comment explaining that pgjdbc instantiates SSL factory subclasses by name and that Scala Native's compiler plugin may not propagate the annotation from `javax.net.SocketFactory` far enough down the hierarchy; repeating it here preserves reflective registration for subclasses.
