// Title: @EnableReflectiveInstantiation registration lost on incremental compile (only when the annotated
// Status (2026-12-20): closed as a known limitation (scala-native#5342): put @EnableReflectiveInstantiation on a trait with a non-JDK name. Still reproduces on 0.5.13.
//        root shares its fully-qualified name with a JDK class)
// Upstream: Scala Native 0.5.12 (nscplugin, reflective instantiation) + Scala 3.10.1 / sbt 1.13.1
// Expected: example.Sub (subclass of an @EnableReflectiveInstantiation class) stays registered, i.e.
//           Reflect.lookupInstantiatableClass("example.Sub") is Some(...) after any rebuild.
// Actual:   variant `plain` (root example.Base) keeps the registration after an incremental compile of Sub.scala.
//           Variant `shadow` (root is the project's own javax.net.SocketFactory) loses it: the recompiled Sub.nir
//           has no registerInstantiatableClass call. In a separate compile run scalac resolves
//           javax.net.SocketFactory from the JDK (no annotation) instead of the project's class.
//           A clean build registers it again.
// Run: ./repro.sh (uses sbtn; shuts the server down at the end)
ThisBuild / scalaVersion := "3.10.1"

// plain: annotated root is a fresh class name (example.Base)
lazy val plain = project.enablePlugins(ScalaNativePlugin)
// shadow: annotated root is our own javax.net.SocketFactory, i.e. it shares its name with a JDK class
lazy val shadow = project.enablePlugins(ScalaNativePlugin)
