# org/postgresql/xml/PGXmlFactoryFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/xml/PGXmlFactoryFactory.scala
Verdict: S3
Coverage: original 6 methods, port 6 methods; missing: none

## Findings
- [S3] `@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation` added to trait: Java interfaces support reflective instantiation of implementors automatically; Scala Native does not, so this annotation is required. Marked with an inline comment. Impact: none — necessary to preserve runtime behavior. Marked: yes

## Accepted adaptations
- `@EnableReflectiveInstantiation` annotation on the trait, with comment "Scala Native: lets PgConnection instantiate a configured xmlFactoryFactory class reflectively." — correct marked adaptation for missing JVM reflection semantics in Scala Native.
