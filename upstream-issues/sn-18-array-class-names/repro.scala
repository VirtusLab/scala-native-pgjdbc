// Title: Array classes: reference arrays have no component type; array getName is not JVM-style
// Status (2026-12-20): tracked by scala-native#4845 (open, not filed by us); still reproduces on 0.5.13.
// Upstream: Scala Native 0.5.12 (nativelib scala/scalanative/runtime/Class.scala)
// JDK: classOf[Array[String]].getComponentType == classOf[String]; getName is "[B", "[I", "[Ljava.lang.String;".
// Actual: getComponentType is java.lang.Object for every reference array (all share ObjectArray), and
//         getName gives "scala.scalanative.runtime.ByteArray" / "...ObjectArray".
// Run: ./repro.sh   (or: scala-cli run repro.scala; scala-cli run --platform jvm repro.scala)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

@main def main(): Unit =
  def check(what: String, actual: Any, expected: Any): Unit =
    if actual == expected then println(s"OK: $what = $actual")
    else println(s"BUG: $what = $actual (JVM: $expected)")

  check("Array[String] componentType", Array("a").getClass.getComponentType, classOf[String])
  check("Array[Integer] componentType", Array[Integer](1).getClass.getComponentType, classOf[Integer])
  check("Array[Byte] componentType", Array[Byte](1).getClass.getComponentType, java.lang.Byte.TYPE)
  check("Array[Byte] getName", Array[Byte](1).getClass.getName, "[B")
  check("Array[Int] getName", Array(1).getClass.getName, "[I")
  check("Array[String] getName", Array("a").getClass.getName, "[Ljava.lang.String;")
  check("Array[String] eq Array[Object] class", Array("a").getClass eq Array[Object]().getClass, false)
