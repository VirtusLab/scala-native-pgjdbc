@main def main(): Unit =
  def report(what: String, s: String): Unit =
    val ok = s.startsWith("declaredFields=[A,B]")
    println(s"${if ok then "OK" else "BUG"}: $what: $s")
  report("lib.Consts (from TASTy, other project)", Fields.of("lib.Consts"))
  report("app.LocalConsts (from source, same run)", Fields.of("app.LocalConsts"))
  report("lib.Consts2 (from TASTy, `declarations` called first)", Fields.ofDeclarationsFirst("lib.Consts2"))
