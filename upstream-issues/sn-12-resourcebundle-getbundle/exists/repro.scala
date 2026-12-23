// Companion check: java.util.MissingResourceException (and ResourceBundle as a class) DO exist in
// javalib 0.5.12 (java/util/Throwables.scala), so only getBundle is missing.
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

class Fixed extends java.util.ResourceBundle:
  def getKeys(): java.util.Enumeration[String] = java.util.Collections.enumeration(java.util.List.of("k"))
  protected def handleGetObject(key: String): Object = if key == "k" then "v" else null

@main def run(): Unit =
  val e = new java.util.MissingResourceException("missing", "Cls", "key")
  println(s"OK: MissingResourceException exists: ${e.getMessage}/${e.getClassName}/${e.getKey}")
  println(s"OK: a hand-made ResourceBundle subclass works: getString(k) = ${new Fixed().getString("k")}")
