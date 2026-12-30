// Link check: SimpleDateFormat.format(Date) with patterns G, Y, w.
// In scala-java-locales the G/Y/w cases (and W D F E u a k K h z Z X) are `???`
// (SimpleDateFormat.scala:46-67), and format(Date) itself calls Date.getYear/getMonth/... and Date.UTC,
// which the Scala Native javalib 0.5.12 lacks, so no program calling SimpleDateFormat.format links
// (the `???` branches cannot even be reached).
// JVM prints: AD 2026 27
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
//> using dep io.github.cquiroz::scala-java-locales::1.6.0

import java.text.*
import java.util.Date

@main def linkSimpleDateFormat(): Unit =
  val sdf = new SimpleDateFormat("G Y w")
  val d = new Date(1783000000000L)
  println(sdf.format(d))
