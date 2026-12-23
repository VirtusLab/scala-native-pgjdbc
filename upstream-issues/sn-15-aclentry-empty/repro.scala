// Title: java.nio.file.attribute.AclEntry is an empty class; AclEntryType/Permission/Flag are missing
// Status (2026-12-20): fixed on Scala Native main by #5410 (scala-native#5340), merged after 0.5.13; still reproduces on 0.5.13.
// Upstream: Scala Native javalib 0.5.12 (Scala 3.10.1)
// JDK: AclEntry has newBuilder()/type()/principal()/permissions()/flags(); AclEntryType,
//   AclEntryPermission and AclEntryFlag are enums. This compiles because scalac sees the JDK.
// Actual: java/nio/file/attribute/AclEntry.scala is just `final class AclEntry`, and the three enums do
//   not exist, although javalib ships AclFileAttributeView (whose getAcl/setAcl use List[AclEntry]).
// Note: instance methods such as AclEntry.permissions() are missing too, but the linker does not always report
//   a missing virtual method (see sn-13/sn-16: it links and throws UndefinedBehaviorError), and no AclEntry instance
//   can be created on Native to call one, so they are not checked here.
// Run: ./repro.sh  (JVM: `scala-cli run --platform jvm repro.scala -- run`)
// Exactly ONE reference per `ref(...)` line: repro.sh maps linker errors back to line numbers.
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
import java.nio.file.attribute.*

def ref(label: String)(v: Any): Unit = println(s"OK: $label -> $v")

@main def run(args: String*): Unit =
  if args.nonEmpty then
    ref("AclEntry.newBuilder()")(AclEntry.newBuilder())
    ref("AclEntryType")(AclEntryType.ALLOW)
    ref("AclEntryPermission")(AclEntryPermission.READ_DATA)
    ref("AclEntryFlag")(AclEntryFlag.FILE_INHERIT)
    ref("AclFileAttributeView (exists)")(classOf[AclFileAttributeView])
  println("OK: linked")
