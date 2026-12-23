# ssl/DefaultJavaSSLFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/DefaultJavaSSLFactory.scala
Verdict: OK
Coverage: original 1 method (constructor), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Java cast `(SSLSocketFactory) SSLSocketFactory.getDefault()` becomes `.asInstanceOf[SSLSocketFactory]` — standard Scala idiom, identical semantics.
- Java class-body constructor becomes Scala primary constructor with body in class scope — identical behavior.
