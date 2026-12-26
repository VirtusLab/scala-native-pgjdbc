// Title: java.util.Date has none of the deprecated JDK API
// Upstream: Scala Native javalib 0.5.12 (Scala 3.10.1)
// JDK: all members below exist (deprecated since 1.1, never removed), so this compiles.
// Actual: nativeLink fails ("Unknown constructor/method java.util.Date...") for each of them.
// Exactly ONE reference per `ref(...)` line: ../repro.sh maps linker errors back to line numbers.
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14
//> using options -deprecation:false

def ref(label: String)(v: Any): Unit = ()
def d = new java.util.Date(0L)

@main def run(args: String*): Unit =
  if args.nonEmpty then // never true: the references only have to link
    ref("Date(int,int,int)")(new java.util.Date(70, 0, 1))
    ref("Date(int,int,int,int,int)")(new java.util.Date(70, 0, 1, 0, 0))
    ref("Date(int,int,int,int,int,int)")(new java.util.Date(70, 0, 1, 0, 0, 0))
    ref("Date(String)")(new java.util.Date("Sat, 12 Aug 1995 13:30:00 GMT"))
    ref("getYear")(d.getYear())
    ref("getMonth")(d.getMonth())
    ref("getDate")(d.getDate())
    ref("getDay")(d.getDay())
    ref("getHours")(d.getHours())
    ref("getMinutes")(d.getMinutes())
    ref("getSeconds")(d.getSeconds())
    ref("getTimezoneOffset")(d.getTimezoneOffset())
    ref("setYear")(d.setYear(70))
    ref("setMonth")(d.setMonth(0))
    ref("setDate")(d.setDate(1))
    ref("setHours")(d.setHours(0))
    ref("setMinutes")(d.setMinutes(0))
    ref("setSeconds")(d.setSeconds(0))
    ref("UTC")(java.util.Date.UTC(70, 0, 1, 0, 0, 0))
    ref("parse")(java.util.Date.parse("Sat, 12 Aug 1995 13:30:00 GMT"))
    ref("toGMTString")(d.toGMTString())
    ref("toLocaleString")(d.toLocaleString())
  println("OK: linked")
