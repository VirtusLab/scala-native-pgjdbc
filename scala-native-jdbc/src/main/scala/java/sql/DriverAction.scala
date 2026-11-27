package java.sql

// Mirrors java.sql.DriverAction of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait DriverAction {
  def deregister(): Unit
}
